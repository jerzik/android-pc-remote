@echo off
chcp 65001 >nul
REM Povolí příchozí TCP spojení na port 8765 ve Windows Defender Firewallu.
REM Spusť pravým tlačítkem -> "Spustit jako správce".
net session >nul 2>&1
if errorlevel 1 (
  echo Tento soubor je potreba spustit jako spravce ^(prave tlacitko - Spustit jako spravce^).
  pause
  exit /b 1
)
netsh advfirewall firewall delete rule name="PC Ovladac 8765" >nul 2>&1
netsh advfirewall firewall add rule name="PC Ovladac 8765" dir=in action=allow protocol=TCP localport=8765 profile=private
echo.
echo Hotovo. Port 8765 je povolen pro SOUKROME site.
echo Pokud mas Wi-Fi nastavenou jako "Verejnou", prepni ji v Nastaveni - Sit a internet - Wi-Fi - ^(tvoje sit^) - Typ profilu site: Soukroma.
pause
