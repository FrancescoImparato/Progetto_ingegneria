@echo off
title SideQuest - Avvio Applicazione
setlocal

cd /d "%~dp0"

echo ==========================================
echo          SIDEQUEST - AVVIO
echo ==========================================
echo.

echo [1/3] Verifica Docker...

docker info >nul 2>&1

if errorlevel 1 (
    echo ERRORE: Docker non disponibile.
    echo Avvia Docker Desktop e riprova.
    pause
    exit /b 1
)

echo Docker disponibile.
echo.

echo [2/3] Verifica configurazione...

if not exist ".env" (
    echo ERRORE: File .env non trovato.
    echo Eseguire prima install.bat.
    pause
    exit /b 1
)

docker compose config --quiet

if errorlevel 1 (
    echo ERRORE: Configurazione Docker non valida.
    pause
    exit /b 1
)

echo Configurazione valida.
echo.

echo [3/3] Avvio dei servizi...

docker compose up -d --build --wait --wait-timeout 180

if errorlevel 1 (
    echo ERRORE: Avvio dei servizi fallito.
    docker compose ps
    pause
    exit /b 1
)

echo.
echo ==========================================
echo       SIDEQUEST AVVIATO CORRETTAMENTE
echo ==========================================
echo.
echo Frontend: http://localhost:5173
echo Backend:  http://localhost:8080
echo.
echo Apertura del browser...

start "" "http://localhost:5173"

echo.
echo Per arrestare SideQuest esegui stop.bat.
echo.

pause
endlocal