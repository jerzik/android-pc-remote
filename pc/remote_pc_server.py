#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
PC přijímač pro aplikaci „PC Ovladač“ (Android).

Poslouchá na WebSocketu (výchozí port 8765) a vykonává příkazy z telefonu:
pohyb myši, kliknutí, rolování, psaní textu (včetně české diakritiky) a klávesy.

Spuštění:
    py -m pip install -r requirements.txt
    py remote_pc_server.py                 # port 8765, bez PINu
    py remote_pc_server.py --pin 1234      # telefon musí zadat stejný PIN
    py remote_pc_server.py --port 9000 --verbose
    py remote_pc_server.py --dry-run       # nic neovládá, jen vypisuje příkazy (test)

Protokol (JSON, jedna zpráva = jeden WebSocket textový rámec):
    {"t":"hello","token":"1234"}            -> {"t":"hello_ok"} / {"t":"error","msg":"…"}
    {"t":"move","dx":12,"dy":-3}            relativní pohyb kurzoru v px
    {"t":"click","b":"left|right|middle","n":1}
    {"t":"down","b":"left"} / {"t":"up","b":"left"}   držení tlačítka (tažení)
    {"t":"scroll","dx":0,"dy":-1}           kroky kolečka (dy>0 nahoru, dx>0 doprava)
    {"t":"text","s":"Příliš žluťoučký kůň"} napsání textu (Unicode)
    {"t":"key","k":"enter","n":1}           jedna klávesa n-krát
    {"t":"combo","keys":["ctrl","c"]}       klávesová zkratka
    {"t":"ping"}                            -> {"t":"pong"}
"""

from __future__ import annotations

import argparse
import asyncio
import ctypes
import hmac
import json
import logging
import socket
import sys
from typing import Any

IS_WINDOWS = sys.platform == "win32"

# Bez DPI awareness by Windows při škálování (125 %, 150 %…) přepočítávaly souřadnice kurzoru.
if IS_WINDOWS:
    try:
        ctypes.windll.shcore.SetProcessDpiAwareness(2)  # PER_MONITOR_DPI_AWARE
    except Exception:  # starší Windows nebo už nastaveno
        try:
            ctypes.windll.user32.SetProcessDPIAware()
        except Exception:
            pass

try:
    from websockets.asyncio.server import serve
    from websockets.exceptions import ConnectionClosed
except ImportError:  # pragma: no cover
    print("Chybí knihovna 'websockets' (verze 13+). Nainstaluj: py -m pip install -r requirements.txt")
    sys.exit(1)

log = logging.getLogger("remote_pc")

MAX_MOVE = 2000          # ochrana proti nesmyslným hodnotám
MAX_SCROLL = 50
MAX_REPEAT = 200
MAX_TEXT = 5000


# ============================================================================
#  Psaní Unicode textu ve Windows (diakritika nezávisle na rozložení klávesnice)
# ============================================================================

if IS_WINDOWS:
    from ctypes import wintypes

    INPUT_KEYBOARD = 1
    KEYEVENTF_KEYUP = 0x0002
    KEYEVENTF_UNICODE = 0x0004
    ULONG_PTR = ctypes.c_size_t

    class MOUSEINPUT(ctypes.Structure):
        _fields_ = [("dx", wintypes.LONG), ("dy", wintypes.LONG), ("mouseData", wintypes.DWORD),
                    ("dwFlags", wintypes.DWORD), ("time", wintypes.DWORD), ("dwExtraInfo", ULONG_PTR)]

    class KEYBDINPUT(ctypes.Structure):
        _fields_ = [("wVk", wintypes.WORD), ("wScan", wintypes.WORD), ("dwFlags", wintypes.DWORD),
                    ("time", wintypes.DWORD), ("dwExtraInfo", ULONG_PTR)]

    class HARDWAREINPUT(ctypes.Structure):
        _fields_ = [("uMsg", wintypes.DWORD), ("wParamL", wintypes.WORD), ("wParamH", wintypes.WORD)]

    class _INPUTUNION(ctypes.Union):
        _fields_ = [("mi", MOUSEINPUT), ("ki", KEYBDINPUT), ("hi", HARDWAREINPUT)]

    class INPUT(ctypes.Structure):
        _fields_ = [("type", wintypes.DWORD), ("u", _INPUTUNION)]

    _SendInput = ctypes.windll.user32.SendInput
    _SendInput.argtypes = (wintypes.UINT, ctypes.POINTER(INPUT), ctypes.c_int)
    _SendInput.restype = wintypes.UINT

    def win_type_unicode(text: str) -> None:
        """Pošle text jako Unicode události (KEYEVENTF_UNICODE) – funguje pro ěščřžýáíéůú i emoji."""
        data = text.encode("utf-16-le")
        units = [int.from_bytes(data[i:i + 2], "little") for i in range(0, len(data), 2)]
        events = []
        for unit in units:
            for flags in (KEYEVENTF_UNICODE, KEYEVENTF_UNICODE | KEYEVENTF_KEYUP):
                ev = INPUT(type=INPUT_KEYBOARD)
                ev.u.ki = KEYBDINPUT(wVk=0, wScan=unit, dwFlags=flags, time=0, dwExtraInfo=0)
                events.append(ev)
        # Posíláme po blocích, aby se dlouhé texty neztrácely.
        chunk = 64
        for i in range(0, len(events), chunk):
            part = events[i:i + chunk]
            arr = (INPUT * len(part))(*part)
            _SendInput(len(part), arr, ctypes.sizeof(INPUT))


# ============================================================================
#  Ovládání vstupu
# ============================================================================

class DryRunController:
    """Nic neovládá, jen vypisuje – pro test spojení bez pohybu myši."""

    def handle(self, msg: dict[str, Any]) -> None:
        log.info("DRY-RUN %s", msg)


class InputController:
    def __init__(self) -> None:
        from pynput.keyboard import Controller as KController, Key
        from pynput.mouse import Button, Controller as MController

        self.mouse = MController()
        self.kb = KController()
        self.Key = Key
        self.buttons = {"left": Button.left, "right": Button.right, "middle": Button.middle}

        k = Key
        self.keys: dict[str, Any] = {
            "enter": k.enter, "backspace": k.backspace, "esc": k.esc, "escape": k.esc,
            "tab": k.tab, "space": k.space, "delete": k.delete, "insert": k.insert,
            "up": k.up, "down": k.down, "left": k.left, "right": k.right,
            "home": k.home, "end": k.end, "page_up": k.page_up, "page_down": k.page_down,
            "ctrl": k.ctrl, "alt": k.alt, "shift": k.shift, "cmd": k.cmd, "win": k.cmd,
            "caps_lock": k.caps_lock, "print_screen": k.print_screen, "menu": k.menu,
            "volume_up": k.media_volume_up, "volume_down": k.media_volume_down,
            "volume_mute": k.media_volume_mute, "play_pause": k.media_play_pause,
            "next_track": k.media_next, "prev_track": k.media_previous,
        }
        for i in range(1, 13):
            self.keys[f"f{i}"] = getattr(k, f"f{i}")

    # --- pomocné ---

    def _key(self, name: str) -> Any:
        name = str(name).lower()
        if name in self.keys:
            return self.keys[name]
        if len(name) == 1:
            # Písmena a číslice ve zkratkách (Ctrl+C, Win+E…) posíláme jako virtuální kód klávesy,
            # aby nezáleželo na rozložení klávesnice PC (např. číslice na české QWERTZ jsou se Shiftem).
            if IS_WINDOWS and name.isascii() and name.isalnum():
                from pynput.keyboard import KeyCode
                return KeyCode.from_vk(ord(name.upper()))
            return name  # ostatní znaky pro zkratky typu Ctrl++
        raise ValueError(f"Neznámá klávesa: {name}")

    def _button(self, name: Any) -> Any:
        b = self.buttons.get(str(name or "left").lower())
        if b is None:
            raise ValueError(f"Neznámé tlačítko: {name}")
        return b

    def _type(self, text: str) -> None:
        # \n a \t posíláme jako skutečné klávesy, ostatní jako Unicode text.
        buf = []

        def flush() -> None:
            if buf:
                s = "".join(buf)
                if IS_WINDOWS:
                    win_type_unicode(s)
                else:
                    self.kb.type(s)
                buf.clear()

        for ch in text.replace("\r\n", "\n"):
            if ch == "\n":
                flush()
                self.kb.tap(self.Key.enter)
            elif ch == "\t":
                flush()
                self.kb.tap(self.Key.tab)
            else:
                buf.append(ch)
        flush()

    # --- zpracování zprávy ---

    def handle(self, msg: dict[str, Any]) -> None:
        t = msg.get("t")
        if t == "move":
            dx = clamp(int(msg.get("dx", 0)), MAX_MOVE)
            dy = clamp(int(msg.get("dy", 0)), MAX_MOVE)
            if dx or dy:
                self.mouse.move(dx, dy)
        elif t == "click":
            n = max(1, min(int(msg.get("n", 1)), 3))
            self.mouse.click(self._button(msg.get("b")), n)
        elif t == "down":
            self.mouse.press(self._button(msg.get("b")))
        elif t == "up":
            self.mouse.release(self._button(msg.get("b")))
        elif t == "scroll":
            dx = clamp(int(msg.get("dx", 0)), MAX_SCROLL)
            dy = clamp(int(msg.get("dy", 0)), MAX_SCROLL)
            if dx or dy:
                self.mouse.scroll(dx, dy)
        elif t == "text":
            text = str(msg.get("s", ""))[:MAX_TEXT]
            if text:
                self._type(text)
        elif t == "key":
            key = self._key(msg.get("k", ""))
            for _ in range(max(1, min(int(msg.get("n", 1)), MAX_REPEAT))):
                self.kb.tap(key)
        elif t == "combo":
            keys = [self._key(k) for k in msg.get("keys", [])][:5]
            pressed = []
            try:
                for k in keys:
                    self.kb.press(k)
                    pressed.append(k)
            finally:
                for k in reversed(pressed):
                    self.kb.release(k)
        else:
            raise ValueError(f"Neznámý typ zprávy: {t}")

    def release_all(self) -> None:
        """Po odpojení pustí tlačítka myši, aby nezůstalo „viset“ tažení."""
        for b in self.buttons.values():
            try:
                self.mouse.release(b)
            except Exception:
                pass


def clamp(v: int, limit: int) -> int:
    return max(-limit, min(limit, v))


# ============================================================================
#  WebSocket server
# ============================================================================

class Server:
    def __init__(self, controller: Any, pin: str) -> None:
        self.controller = controller
        self.pin = pin

    async def handler(self, ws) -> None:
        peer = ws.remote_address[0] if ws.remote_address else "?"
        log.info("Telefon se připojuje: %s", peer)
        authed = False
        try:
            async for raw in ws:
                if not isinstance(raw, str):
                    continue
                try:
                    msg = json.loads(raw)
                    if not isinstance(msg, dict):
                        raise ValueError("Zpráva není JSON objekt")
                except ValueError as e:
                    log.warning("Neplatná zpráva od %s: %s", peer, e)
                    continue

                t = msg.get("t")
                if t == "hello":
                    if self.pin and not hmac.compare_digest(str(msg.get("token", "")), self.pin):
                        log.warning("Špatný PIN od %s – odpojuji", peer)
                        await ws.send(json.dumps({"t": "error", "msg": "Špatný PIN"}))
                        await ws.close(4001, "Spatny PIN")
                        return
                    authed = True
                    log.info("Připojeno: %s", peer)
                    await ws.send(json.dumps({"t": "hello_ok", "host": socket.gethostname()}))
                    continue
                if t == "ping":
                    await ws.send(json.dumps({"t": "pong"}))
                    continue
                if not authed:
                    await ws.send(json.dumps({"t": "error", "msg": "Nejdřív pošli hello"}))
                    continue

                log.debug("%s", msg)
                try:
                    self.controller.handle(msg)
                except Exception as e:  # chybná zpráva nesmí shodit spojení
                    log.warning("Chyba při zpracování %s: %s", msg, e)
        except ConnectionClosed:
            pass
        finally:
            if hasattr(self.controller, "release_all"):
                self.controller.release_all()
            log.info("Odpojeno: %s", peer)


def local_ips() -> list[str]:
    ips: list[str] = []
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("10.255.255.255", 1))  # nic se neposílá, jen zjistí výchozí rozhraní
        ips.append(s.getsockname()[0])
        s.close()
    except OSError:
        pass
    try:
        for ip in socket.gethostbyname_ex(socket.gethostname())[2]:
            if ip not in ips and not ip.startswith("127."):
                ips.append(ip)
    except OSError:
        pass
    return ips or ["127.0.0.1"]


async def main_async(args: argparse.Namespace) -> None:
    controller = DryRunController() if args.dry_run else InputController()
    server = Server(controller, args.pin or "")
    async with serve(server.handler, args.host, args.port, max_size=64 * 1024,
                     ping_interval=20, ping_timeout=20) as srv:
        print("=" * 60)
        print(" PC Ovladač – přijímač běží")
        print(f" Port: {args.port}" + ("   (PIN zapnut)" if args.pin else "   (bez PINu)"))
        print(" Do aplikace v telefonu zadej jednu z těchto IP adres:")
        for ip in local_ips():
            print(f"     {ip}")
        if args.dry_run:
            print(" REŽIM DRY-RUN: myš ani klávesnice se neovládají.")
        print(" Ukončení: Ctrl+C")
        print("=" * 60)
        await srv.serve_forever()


def main() -> None:
    p = argparse.ArgumentParser(description="PC přijímač pro Android ovladač myši a klávesnice")
    p.add_argument("--host", default="0.0.0.0", help="adresa pro naslouchání (výchozí 0.0.0.0 = všechna rozhraní)")
    p.add_argument("--port", type=int, default=8765, help="port (výchozí 8765)")
    p.add_argument("--pin", default="", help="volitelný PIN, který musí zadat telefon")
    p.add_argument("--dry-run", action="store_true", help="jen vypisovat příkazy, nic neovládat")
    p.add_argument("--verbose", "-v", action="store_true", help="podrobný výpis všech zpráv")
    args = p.parse_args()

    logging.basicConfig(level=logging.DEBUG if args.verbose or args.dry_run else logging.INFO,
                        format="%(asctime)s %(levelname)s %(message)s", datefmt="%H:%M:%S")
    logging.getLogger("websockets").setLevel(logging.WARNING)
    try:
        asyncio.run(main_async(args))
    except KeyboardInterrupt:
        print("\nUkončeno.")
    except OSError as e:
        print(f"Nelze otevřít port {args.port}: {e}")
        sys.exit(1)


if __name__ == "__main__":
    main()
