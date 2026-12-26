@echo off
title SideQuest - Ambiente di sviluppo
setlocal

cd /d "%~dp0"

echo ==========================================
echo   SideQuest - Ambiente di sviluppo
echo ==========================================
echo.

echo Verifica Docker...

docker info >nul 2>&1

if errorlevel 1 (
    echo ERRORE: Avvia Docker Desktop.
    pause
    exit /b 1
)

if not exist ".env" (
    echo ERRORE: File .env mancante.
    echo Esegui prima install.bat.
    pause
    exit /b 1
)

set "COMPOSE=docker compose -f compose.yaml -f compose.dev.yaml"

echo Verifica configurazione...

%COMPOSE% config --quiet

if errorlevel 1 (
    echo ERRORE: Configurazione Docker non valida.
    pause
    exit /b 1
)

echo Avvio ambiente di sviluppo...

%COMPOSE% up -d --build --wait --wait-timeout 180

if errorlevel 1 (
    echo ERRORE: Avvio non riuscito.
    %COMPOSE% ps
    pause
    exit /b 1
)

echo.
echo Ambiente di sviluppo pronto!
echo Frontend: http://localhost:5173
echo Backend:  http://localhost:8080
echo.

start "" http://localhost:5173

echo Monitoraggio delle modifiche attivo.
echo Premi CTRL+C per interrompere il monitoraggio.
echo.

%COMPOSE% watch --no-up

endlocal