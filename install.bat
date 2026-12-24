@echo off
title SideQuest - Installazione
setlocal

cd /d "%~dp0"

echo ==========================================
echo          SIDEQUEST - INSTALLAZIONE
echo ==========================================
echo.

echo [1/5] Verifica installazione Docker...

where docker >nul 2>&1

if errorlevel 1 (
    echo ERRORE: Docker non installato.
    echo Installare Docker Desktop.
    pause
    exit /b 1
)

docker info >nul 2>&1

if errorlevel 1 (
    echo ERRORE: Docker non avviato.
    echo Avviare Docker Desktop e riprovare.
    pause
    exit /b 1
)

echo Docker disponibile.
echo.

echo [2/5] Verifica Docker Compose...

docker compose version >nul 2>&1

if errorlevel 1 (
    echo ERRORE: Docker Compose non disponibile.
    pause
    exit /b 1
)

echo Docker Compose disponibile.
echo.

echo [3/5] Configurazione ambiente...

if exist ".env" (
    echo Configurazione esistente preservata.
) else (
    echo Generazione credenziali...

    powershell -NoProfile -Command "$ErrorActionPreference='Stop'; $rng=[Security.Cryptography.RandomNumberGenerator]::Create(); $p=New-Object byte[] 32; $k=New-Object byte[] 64; $rng.GetBytes($p); $rng.GetBytes($k); $lines=@('POSTGRES_DB=sidequest','POSTGRES_USER=sidequest_user',('POSTGRES_PASSWORD='+[Convert]::ToBase64String($p)),('JWT_SECRET='+[Convert]::ToBase64String($k))); [IO.File]::WriteAllLines((Join-Path $PWD '.env'),$lines,[Text.UTF8Encoding]::new($false))"

    if errorlevel 1 (
        echo ERRORE: Generazione credenziali fallita.
        pause
        exit /b 1
    )

    echo Configurazione creata correttamente.
)

echo.
echo [4/5] Validazione configurazione...

docker compose config --quiet

if errorlevel 1 (
    echo ERRORE: Configurazione Docker non valida.
    pause
    exit /b 1
)

echo.
echo [5/5] Preparazione immagini Docker...

docker compose pull db

if errorlevel 1 (
    echo ERRORE: Download PostgreSQL fallito.
    pause
    exit /b 1
)

docker compose build

if errorlevel 1 (
    echo ERRORE: Compilazione immagini fallita.
    pause
    exit /b 1
)

echo.
echo ==========================================
echo       INSTALLAZIONE COMPLETATA
echo ==========================================
echo.
echo Eseguire start.bat per avviare SideQuest.
echo.

pause
endlocal