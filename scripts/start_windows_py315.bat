@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0..\backend"

echo ========================================================
echo   ONYX Enterprise Backend Launcher (Python 3.15.2)
echo ========================================================
python --version

if not exist ".venv\Scripts\python.exe" (
    echo [1/3] Creating virtual environment (.venv)...
    python -m venv .venv
)

call ".venv\Scripts\activate.bat"

echo [2/3] Installing Python 3.15.2-verified packages...
python -m pip install --upgrade pip
pip install -r requirements-py315.txt

echo.
echo [3/3] Laptop IPv4 Address(es) - enter http://YOUR_IP:8000 in ONYX Android App:
ipconfig | findstr /i "IPv4"
echo.
echo Starting ONYX Central API Server on http://0.0.0.0:8000 ...
echo Keep this window open! Press Ctrl+C to stop.
echo ========================================================
uvicorn app.main:app --host 0.0.0.0 --port 8000
pause
