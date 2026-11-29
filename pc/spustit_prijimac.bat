@echo off
chcp 65001 >nul
cd /d "%~dp0"
echo Instaluji/kontroluji knihovny...
py -m pip install --disable-pip-version-check -q -r requirements.txt
if errorlevel 1 (
  echo.
  echo Python nebyl nalezen. Nainstaluj ho z https://www.python.org/downloads/ ^(zaskrtni "Add python.exe to PATH"^).
  pause
  exit /b 1
)
py remote_pc_server.py %*
pause
