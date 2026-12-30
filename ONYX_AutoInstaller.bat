@echo off
title ONYX Enterprise Auto Installer & Server Launcher
setlocal EnableExtensions

echo =================================================================
echo   ONYX - OMID GOLD ^& JEWELRY  ^|  Automatic Windows Installer
echo   Designed ^& Developed by Pezhman Aminpour
echo =================================================================
echo.

set "LOCAL_PS1=%~dp0scripts\ONYX_Manager.ps1"
set "TEMP_PS1=%TEMP%\ONYX_Manager.ps1"
set "REMOTE_URL=https://github.com/pezhmanaaminpoor-rgb/pezhman2020/raw/main/scripts/ONYX_Manager.ps1"

if exist "%LOCAL_PS1%" (
    echo [*] Found local manager script: %LOCAL_PS1%
    set "TARGET_PS1=%LOCAL_PS1%"
) else (
    echo [*] Downloading latest ONYX Manager script from GitHub...
    powershell.exe -NoProfile -ExecutionPolicy Bypass -Command "[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12; Invoke-WebRequest -Uri '%REMOTE_URL%' -OutFile '%TEMP_PS1%' -UseBasicParsing"
    if not exist "%TEMP_PS1%" (
        echo [X] Download failed. Please check your internet connection.
        pause
        exit /b 1
    )
    set "TARGET_PS1=%TEMP_PS1%"
)

powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%TARGET_PS1%" -Action auto
if errorlevel 1 (
    echo.
    echo [X] ONYX Installer exited with an error. Check messages above.
    pause
)
