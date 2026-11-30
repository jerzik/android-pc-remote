# PC Ovladač – Android jako myš a klávesnice pro PC

Telefon s Androidem (vysílač) ovládá myš a klávesnici počítače s Windows 11 (přijímač) přes domácí Wi-Fi / LAN.

```
[Android – PC Ovladač]  --WebSocket ws://IP:8765, JSON-->  [Windows 11 – remote_pc_server.py]
```

## Obsah repozitáře

| Složka / soubor | Co to je |
|---|---|
| `android/` | Kompletní Gradle projekt aplikace (Kotlin + Jetpack Compose, minSdk 26, targetSdk 35) |
| `pc/remote_pc_server.py` | PC přijímač v Pythonu (websockets + pynput) |
| `pc/requirements.txt` | Python závislosti |
| `pc/spustit_prijimac.bat` | Nainstaluje knihovny a spustí přijímač (dvojklik) |
| `pc/povolit_firewall.bat` | Povolí port 8765 ve Windows firewallu (spustit jako správce) |
| `.github/workflows/build-apk.yml` | GitHub Actions: automatické sestavení APK + Release |
| `web/` | Prezentační stránka projektu pro jerzik.cz/vyvoj/pc-ovladac/ |

## Funkce aplikace

- **Připojení:** IP adresa PC, port (výchozí 8765), volitelný PIN. Poslední hodnoty se ukládají (DataStore). Stav: Odpojeno / Připojuji se / Připojeno / Chyba s popisem.
- **Touchpad:**
  - tažení 1 prstem = pohyb kurzoru (relativní, s mírnou akcelerací)
  - ťuknutí 1 prstem = levé kliknutí, 2 prsty = pravé, 3 prsty = prostřední
  - tažení 2 prsty = rolování svisle i vodorovně (přirozený směr jako touchpad ve Windows)
  - tlačítka Levé / Střed / Pravé, „Držet levé“ pro tažení oken a souborů
  - posuvník citlivosti 0,3× až 5×
- **Klávesnice:**
  - **klávesnice na obrazovce** (výchozí) vykreslená přímo v aplikaci: česká QWERTZ s řadou ěščřžýáíéúů, Shift (2× = Caps Lock), stránky 123 a #+= se symboly, Fn stránka s F1–F12, Ins/Del/Home/End/PgUp/PgDn, Start, PrtSc; stále viditelné Esc, Tab, šipky a modifikátory **Ctrl / Alt / Win** (1× ťuknout = pro příští klávesu, 2× = zamknout, 3× = vypnout). Backspace, mezera a šipky se při podržení opakují. Systémová klávesnice Androidu se nevyvolá.
  - přepínačem „Systémová klávesnice“ lze volitelně použít i původní režim:
  - textové pole se systémovou klávesnicí Androidu, režim „Odeslat“ nebo **živé psaní** (každý znak hned, zvládá i mazání a autokorekci)
  - rychlá tlačítka: Esc, Tab, Enter, Backspace, Del, mezera, šipky, Home/End, PgUp/PgDn
  - zkratky: Ctrl+C/V/X/Z/A/S, Alt+Tab, Alt+F4, Win, Win+D, F5, F11
  - média: hlasitost −/+, ztlumit, přehrát/pauza, předchozí/další
- Displej telefonu nezhasíná, dokud je aplikace připojená.

## 1. PC přijímač (Windows 11 Home)

1. Nainstaluj **Python 3.10+** z <https://www.python.org/downloads/> a v instalátoru zaškrtni **„Add python.exe to PATH“**.
2. Zkopíruj složku `pc` kamkoli (např. `C:\PCOvladac`).
3. **Firewall:** pravým tlačítkem na `povolit_firewall.bat` → **Spustit jako správce**. Nebo ručně v PowerShellu (jako správce):
   ```powershell
   netsh advfirewall firewall add rule name="PC Ovladac 8765" dir=in action=allow protocol=TCP localport=8765 profile=private
   ```
   Wi-Fi musí mít profil **Soukromá** (Nastavení → Síť a internet → Wi-Fi → tvoje síť → Typ profilu sítě). Pokud se při prvním spuštění objeví okno „Brána firewall blokovala…“, povol přístup pro soukromé sítě.
4. Dvojklik na `spustit_prijimac.bat`. Poprvé nainstaluje knihovny, pak vypíše IP adresu, kterou zadáš do telefonu:
   ```
   ============================================================
    PC Ovladač – přijímač běží
    Port: 8765   (bez PINu)
    Do aplikace v telefonu zadej jednu z těchto IP adres:
        192.168.1.50
   ============================================================
   ```

Ruční spuštění a volby:

```powershell
py -m pip install -r requirements.txt
py remote_pc_server.py                 # port 8765, bez PINu
py remote_pc_server.py --pin 1234      # telefon musí zadat PIN 1234
py remote_pc_server.py --port 9000     # jiný port (pak uprav i pravidlo firewallu)
py remote_pc_server.py --dry-run       # test spojení: nic neovládá, jen vypisuje příkazy
py remote_pc_server.py -v              # podrobný výpis všech zpráv
```

PIN přes .bat: `spustit_prijimac.bat --pin 1234`.

**Diakritika:** text se ve Windows píše přes `SendInput` s příznakem `KEYEVENTF_UNICODE`, takže „ěščřžýáíéůú“ (i emoji) funguje bez ohledu na to, jestli máš nastavenou českou nebo anglickou klávesnici. Zkratky jako Ctrl+C posílají skutečné klávesy.

**Okna správce:** Windows nedovolí běžnému programu ovládat okna spuštěná jako správce (Správce úloh, instalátory, UAC dialog). Pokud je potřebuješ ovládat, spusť přijímač také jako správce.

## 2. Android aplikace

Nejjednodušší je nechat APK sestavit GitHub, viz [Sestavení APK na GitHubu](#sestavení-apk-na-githubu-bez-android-studia). Postup s Android Studiem:

1. Nainstaluj **Android Studio** (Ladybug 2024.2 nebo novější).
2. `File → Open` → vyber složku **`android`** (ne kořen repozitáře).
3. Android Studio stáhne Gradle 8.11.1 a závislosti (AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01). Pokud se zeptá na JDK, použij vestavěné JBR 17/21.
4. Na telefonu zapni **Možnosti pro vývojáře → Ladění USB**, připoj telefon a dej **Run ▶**.

APK z příkazové řádky:

```powershell
cd android
.\gradlew.bat assembleDebug
# výsledek: android\app\build\outputs\apk\debug\app-debug.apk
```

## 3. Propojení

1. PC i telefon musí být ve **stejné síti** (stejná Wi-Fi / router). Pozor na „síť pro hosty“ a izolaci klientů (AP isolation) na routeru – ta spojení mezi zařízeními blokuje.
2. Na PC spusť přijímač a opiš IP adresu.
3. V aplikaci zadej IP, port 8765 (a PIN, pokud jsi ho nastavil) a ťukni **Připojit**. Stav se změní na zelené „Připojeno“.
4. Doporučení: v routeru nastav pro PC pevnou IP (DHCP rezervace), aby se adresa neměnila.

### Když to nejde

| Hláška v aplikaci | Příčina |
|---|---|
| Spojení odmítnuto | přijímač neběží, nebo je jiný port |
| Vypršel časový limit | firewall blokuje port, síť je „Veřejná“, nebo jiná Wi-Fi |
| PC není v síti dostupné | telefon a PC nejsou ve stejné síti / izolace klientů |
| Špatný PIN | PIN v aplikaci neodpovídá `--pin` |

Test z PC, že port poslouchá: `Test-NetConnection -ComputerName 127.0.0.1 -Port 8765` (PowerShell).

## Protokol

WebSocket na `ws://<IP>:<port>/`, každá zpráva je JSON objekt v textovém rámci. Pole `t` určuje typ.

| Zpráva (telefon → PC) | Význam |
|---|---|
| `{"t":"hello","token":"1234"}` | první zpráva, PC odpoví `{"t":"hello_ok"}` nebo `{"t":"error","msg":"Špatný PIN"}` a zavře spojení |
| `{"t":"move","dx":12,"dy":-3}` | relativní pohyb kurzoru v pixelech |
| `{"t":"click","b":"left","n":1}` | kliknutí (`left` / `right` / `middle`), `n` = počet |
| `{"t":"down","b":"left"}`, `{"t":"up","b":"left"}` | stisk / uvolnění tlačítka (tažení) |
| `{"t":"scroll","dx":0,"dy":-1}` | kroky kolečka, `dy>0` nahoru, `dx>0` doprava |
| `{"t":"text","s":"Dobrý den"}` | napsání textu (Unicode, `\n` = Enter) |
| `{"t":"key","k":"enter","n":1}` | klávesa `n`-krát |
| `{"t":"combo","keys":["ctrl","c"]}` | zkratka, klávesy se stisknou postupně a pustí v opačném pořadí |
| `{"t":"ping"}` | PC odpoví `{"t":"pong"}` |

Názvy kláves: `enter backspace esc tab space delete insert up down left right home end page_up page_down ctrl alt shift cmd(win) caps_lock print_screen menu f1–f12 volume_up volume_down volume_mute play_pause next_track prev_track` a jednotlivé znaky (`a`, `c`, `1`…).

Bezpečnost: spojení není šifrované a je určené jen pro domácí síť. Pro jistotu používej `--pin` a port nepřesměrovávej z internetu.

## Sestavení APK na GitHubu (bez Android Studia)

Repozitář obsahuje workflow `.github/workflows/build-apk.yml`. GitHub při každém nahrání změn do větve `main` sám sestaví APK a dá ho ke stažení. Nic nemusíš instalovat.

### 1. Vytvoření repozitáře
1. Přihlas se na <https://github.com> → vpravo nahoře **+** → **New repository**.
2. Název třeba `pc-ovladac`, viditelnost Public nebo Private (obojí funguje), **nezaškrtávej** „Add a README“. Klikni **Create repository**.

### 2. Nahrání souborů
**Varianta A – přes prohlížeč:**
1. Rozbal `RemotePC.zip`.
2. V novém repozitáři klikni na odkaz **uploading an existing file**.
3. Otevři rozbalenou složku `RemotePC` a přetáhni do prohlížeče **celý její obsah** (složky `android`, `pc`, `.github` a soubory `README.md`, `.gitignore`, `.gitattributes`). Ve Windows zobrazíš skryté soubory přes Průzkumník → Zobrazit → Zobrazit → Skryté položky.
4. Dole klikni **Commit changes**.
5. Zkontroluj, že v repozitáři je složka `.github/workflows`. Pokud chybí (některé prohlížeče složky začínající tečkou vynechají), klikni **Add file → Create new file**, jako název napiš `.github/workflows/build-apk.yml`, vlož obsah stejnojmenného souboru ze ZIPu a dej **Commit changes**.

**Varianta B – přes Git (Windows: <https://git-scm.com>, Debian: `sudo apt install git`):**
```bash
cd RemotePC
git init
git add .
git commit -m "PC Ovladač: Android aplikace + PC přijímač"
git branch -M main
git remote add origin https://github.com/<uzivatel>/pc-ovladac.git
git push -u origin main
```

### 3. Stažení APK
1. V repozitáři otevři záložku **Actions**. Běží workflow **Sestavit APK** (trvá zhruba 3–5 minut). Zelená fajfka = hotovo.
2. APK najdeš vpravo na hlavní stránce repozitáře v **Releases** → poslední „PC Ovladač – sestavení N“ → v části **Assets** soubor `PC-Ovladac-N.apk`. Alternativně v Actions → konkrétní běh → dole **Artifacts** (stáhne se ZIP s APK, nutné přihlášení).
3. Ruční spuštění bez změny kódu: **Actions → Sestavit APK → Run workflow**.

### 4. Instalace do telefonu
1. APK stáhni přímo v telefonu (nebo přenes kabelem) a otevři ho.
2. Android se zeptá na povolení **Instalovat neznámé aplikace** pro prohlížeč / správce souborů – povol.
3. Play Protect může upozornit na neznámého vývojáře → **Přesto nainstalovat**.

Aplikace je podepsaná pevným ladicím klíčem `android/app/debug.keystore`, takže každá další verze z GitHubu se nainstaluje přes tu starou a nastavení zůstane. Klíč je veřejný ladicí klíč, ne tajemství.

Pokud sestavení selže (červený křížek v Actions), otevři běh, rozklikni krok **Sestavení debug APK** a výpis chyby mi pošli.

`.gitignore` vynechává build výstupy, `local.properties`, `.idea`, `.venv` a `__pycache__`.
