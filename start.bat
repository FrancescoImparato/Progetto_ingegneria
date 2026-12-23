@echo off
title SideQuest - Avvio Applicazione
setlocal

set "ROOT_DIR=%~dp0"
if exist "%ROOT_DIR%backend\mvnw.cmd" (
    set "BACKEND_DIR=%ROOT_DIR%backend"
) else (
    set "BACKEND_DIR=%ROOT_DIR%backend\demo\demo"
)
set "FRONTEND_DIR=%ROOT_DIR%frontend"

echo ==========================================
echo   SideQuest - Avvio Back-end e Front-end
echo ==========================================

echo Avvio Back-end su http://localhost:8080 ...
start "SideQuest Back-end" cmd /k "cd /d "%BACKEND_DIR%" && mvnw.cmd spring-boot:run"
echo.
echo Attendo che il Back-end sia pronto...

set /a attempts=0

:wait_backend
curl.exe -fsS --max-time 3 http://localhost:8080/api/missions >nul 2>&1

if not errorlevel 1 goto backend_ready

set /a attempts+=1

if %attempts% GEQ 60 (
    echo ERRORE: Back-end non disponibile.
    echo Controllare la finestra del Back-end.
    pause
    exit /b 1
)

timeout /t 2 /nobreak >nul
goto wait_backend

:backend_ready
echo Back-end pronto!

echo.
echo Avvio Front-end su http://localhost:5173 ...
start "SideQuest Front-end" cmd /k "cd /d "%FRONTEND_DIR%" && npm run dev -- --strictPort"

echo.
echo Attendo che il Front-end sia pronto...

set /a attempts=0

:wait_frontend
curl.exe -fsS --max-time 3 http://localhost:5173 >nul 2>&1

if not errorlevel 1 goto frontend_ready

set /a attempts+=1

if %attempts% GEQ 30 (
    echo ERRORE: Front-end non disponibile.
    echo Controllare la finestra del Front-end.
    pause
    exit /b 1
)

timeout /t 2 /nobreak >nul
goto wait_frontend

:frontend_ready
echo Front-end pronto!

echo.
echo Apertura del browser...
start "" "http://localhost:5173"

echo.
echo ==========================================
echo   SideQuest avviato correttamente!
echo ==========================================
echo.
echo Per fermare l'applicazione chiudi le due finestre.
pause