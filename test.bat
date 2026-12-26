@echo off
title SideQuest - Test automatici
setlocal

cd /d "%~dp0"

echo ==========================================
echo       SIDEQUEST - TEST AUTOMATICI
echo ==========================================
echo.

echo [1/4] Verifica Docker...

docker info >nul 2>&1

if errorlevel 1 (
    echo ERRORE: Avviare Docker Desktop.
    pause
    exit /b 1
)

set "COMPOSE=docker compose -p sidequest-tests -f compose.test.yaml"

echo [2/4] Validazione configurazione...

%COMPOSE% config --quiet

if errorlevel 1 (
    echo ERRORE: Configurazione non valida.
    pause
    exit /b 1
)

echo [3/4] Esecuzione test automatici...
echo.

%COMPOSE% run --rm backend-test

set "TEST_RESULT=%ERRORLEVEL%"

echo.
echo [4/4] Rimozione ambiente temporaneo...

%COMPOSE% down

if errorlevel 1 (
    echo ATTENZIONE: Pulizia ambiente non completata.
    if "%TEST_RESULT%"=="0" set "TEST_RESULT=1"
)

echo.
echo ==========================================

if "%TEST_RESULT%"=="0" (
    echo     TEST COMPLETATI CON SUCCESSO
) else (
    echo     ESECUZIONE TEST FALLITA
)

echo ==========================================
echo.

pause

exit /b %TEST_RESULT%