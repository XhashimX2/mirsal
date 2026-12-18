@echo off
chcp 65001 >nul
cd /d "%~dp0"
python mirsal_desktop.py 2>nul || py -3 mirsal_desktop.py
if %errorlevel% neq 0 (
    echo [!] Python 3 is required. Download from https://www.python.org/downloads/
    pause
)
