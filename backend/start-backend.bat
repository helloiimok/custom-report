@echo off
if "%JWT_SECRET%"=="" (
    echo [ERROR] JWT_SECRET is not set. Configure it in your environment before starting.
    exit /b 1
)
if "%CRYPTO_SECRET%"=="" (
    echo [ERROR] CRYPTO_SECRET is not set. Configure it in your environment before starting.
    exit /b 1
)
if "%EMBED_SIGN_SECRET%"=="" (
    echo [ERROR] EMBED_SIGN_SECRET is not set. Configure it in your environment before starting.
    exit /b 1
)
cd /d D:\workspace_clawbot\custom_report\backend
mvn spring-boot:run > backend-debug.log 2>&1
