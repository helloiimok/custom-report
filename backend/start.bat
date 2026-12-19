@echo off
setlocal enabledelayedexpansion

rem ====== Config ======
set PORT=18089

if "%JWT_SECRET%"=="" (
    echo [ERROR] JWT_SECRET is not set. Configure it in your environment before starting.
    pause
    exit /b 1
)
if "%CRYPTO_SECRET%"=="" (
    echo [ERROR] CRYPTO_SECRET is not set. Configure it in your environment before starting.
    pause
    exit /b 1
)
if "%EMBED_SIGN_SECRET%"=="" (
    echo [ERROR] EMBED_SIGN_SECRET is not set. Configure it in your environment before starting.
    pause
    exit /b 1
)

rem ====== Ensure log dir exists ======
if not exist "scratch\logs" mkdir "scratch\logs"

echo [INFO] Checking if port %PORT% is already in use...
set "ANY="

for /f "tokens=5" %%a in ('netstat -aon ^| findstr /r ":%%PORT%%[ ]" ^| findstr "LISTENING"') do (
    set "ANY=1"
    echo [INFO] Port %PORT% occupied by PID=%%a. Killing process tree...
    taskkill /F /T /PID %%a >nul 2>&1
    if !errorlevel! == 0 (
        echo [INFO]   killed PID=%%a.
    ) else (
        echo [WARN]   failed to kill PID=%%a. Access denied? Try running this bat as Administrator.
    )
)

set "STUCK="
if defined ANY (
    echo [INFO] Waiting for the port to be released...
    timeout /t 3 /nobreak >nul
    for /f "tokens=5" %%b in ('netstat -aon ^| findstr /r ":%%PORT%%[ ]" ^| findstr "LISTENING"') do (
        set "STUCK=%%b"
    )
)

if defined STUCK (
    echo [ERROR] Port %PORT% is STILL occupied by PID=%STUCK% after kill.
    echo [ERROR] Close it manually via Task Manager, or run: taskkill /F /PID %STUCK%
    pause
    exit /b 1
) else (
    if defined ANY (
        echo [INFO] Port %PORT% is now free.
    ) else (
        echo [INFO] Port %PORT% is free.
    )
)

where mvn >nul 2>&1
if errorlevel 1 (
    echo [ERROR] 'mvn' not found on PATH. Please install Maven or add it to PATH.
    pause
    exit /b 1
)

cd /d D:\workspace_clawbot\custom_report\backend

for /f "delims=" %%t in ('powershell -NoProfile -Command "Get-Date -Format yyyyMMdd-HHmmss"') do set TS=%%t
set LOGFILE=scratch\logs\backend-run-!TS!.log

echo [INFO] Starting backend via 'mvn spring-boot:run' ...
echo [INFO] Logs are shown on this console AND saved to !LOGFILE!
mvn spring-boot:run 2>&1 | powershell -NoProfile -Command "$Input | ForEach-Object { Write-Host $_; $_ } | Out-File -Encoding utf8 -FilePath '!LOGFILE!'"

echo [INFO] Backend process exited.
pause
