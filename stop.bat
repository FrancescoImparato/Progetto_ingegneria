@echo off
title SideQuest - Arresto Applicazione
setlocal

cd /d "%~dp0"

echo ==========================================
echo         SIDEQUEST - ARRESTO
echo ==========================================
echo.

docker info >nul 2>&1

if errorlevel 1 (
    echo ERRORE: Docker non disponibile.
    pause
    exit /b 1
)

echo Arresto dei servizi...

docker compose down

if errorlevel 1 (
    echo ERRORE: Arresto dei servizi fallito.
    pause
    exit /b 1
)

echo.
echo SideQuest arrestato correttamente.
echo I dati PostgreSQL sono stati conservati.
echo.

pause
endlocal