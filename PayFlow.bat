@echo off
setlocal
title PayFlow Launcher

set "PROJECT_DIR=%~dp0"
set "JAVA_HOME=C:\Program Files\Java\jdk-25.0.4"
set "PATH=%JAVA_HOME%\bin;%PATH%"

if not exist "%JAVA_HOME%\bin\java.exe" (
    echo ERROR: Java was not found at the configured JAVA_HOME.
    echo Expected: C:\Program Files\Java\jdk-25.0.4
    goto failed
)

where.exe npm.cmd >nul 2>&1
if errorlevel 1 (
    echo ERROR: npm.cmd was not found on PATH.
    echo Install Node.js or add npm.cmd to PATH, then run PayFlow.bat again.
    goto failed
)

if not defined DB_PASSWORD (
    echo ERROR: DB_PASSWORD is not configured.
    set "MISSING_SECRET=1"
)
if not defined JWT_SECRET_BASE64 (
    echo ERROR: JWT_SECRET_BASE64 is not configured.
    set "MISSING_SECRET=1"
)
if defined MISSING_SECRET (
    echo Configure the missing variable in your Windows user Environment Variables.
    echo Do not enter secret values in this launcher. Then run PayFlow.bat again.
    goto failed
)

powershell.exe -NoProfile -ExecutionPolicy Bypass -Command "$services = Get-Service -Name '*mysql*' -ErrorAction SilentlyContinue; if ($services | Where-Object { $_.Status -eq 'Running' }) { exit 0 } else { exit 1 }" >nul 2>&1
if errorlevel 1 (
    echo ERROR: No running MySQL service was found.
    echo Start your MySQL service and run PayFlow.bat again.
    goto failed
)
echo MySQL service is running.

call :check_backend
if not errorlevel 1 goto backend_already_running
netstat -ano -p tcp | findstr /R /C:":8080 .*LISTENING" >nul
if not errorlevel 1 goto backend_port_conflict
echo Starting the backend...
start "PayFlow Backend" /min "%ComSpec%" /k "cd /d ""%PROJECT_DIR%"" && call mvnw.cmd spring-boot:run"
set /a BACKEND_ATTEMPTS=0

:wait_backend
call :check_backend
if not errorlevel 1 goto backend_ready
set /a BACKEND_ATTEMPTS+=1
if %BACKEND_ATTEMPTS% GEQ 60 goto backend_startup_timeout
timeout /t 1 /nobreak >nul
goto wait_backend

:backend_port_conflict
echo ERROR: Port 8080 is occupied, but /api/hello is not responding.
echo Close the process using port 8080 or resolve its startup issue.
goto failed

:backend_startup_timeout
echo ERROR: Backend did not respond at /api/hello within 120 seconds.
echo Check the minimized PayFlow Backend window for startup errors.
goto failed

:backend_already_running
echo Backend is already responding at http://localhost:8080.

:backend_ready
call :check_frontend
if not errorlevel 1 goto frontend_already_running
netstat -ano -p tcp | findstr /R /C:":5173 .*LISTENING" >nul
if not errorlevel 1 goto frontend_port_conflict
echo Starting the frontend...
start "PayFlow Frontend" /min "%ComSpec%" /k "cd /d ""%PROJECT_DIR%frontend"" && call npm run dev -- --strictPort"
set /a FRONTEND_ATTEMPTS=0

:wait_frontend
call :check_frontend
if not errorlevel 1 goto frontend_ready
set /a FRONTEND_ATTEMPTS+=1
if %FRONTEND_ATTEMPTS% GEQ 45 goto frontend_startup_timeout
timeout /t 1 /nobreak >nul
goto wait_frontend

:frontend_port_conflict
echo ERROR: Port 5173 is occupied, but the frontend is not responding.
echo Close the process using port 5173 or resolve its startup issue.
goto failed

:frontend_startup_timeout
echo ERROR: Frontend did not respond at http://localhost:5173 within 90 seconds.
echo Check the minimized PayFlow Frontend window for startup errors.
goto failed

:frontend_already_running
echo Frontend is already responding at http://localhost:5173.

:frontend_ready
echo PayFlow is ready. Opening the frontend in your default browser...
start "" "http://localhost:5173"
echo To stop services started by this launcher, press Ctrl+C in each minimized
echo PayFlow Backend and PayFlow Frontend window, or close those windows.
echo Press any key to close this launcher.
pause >nul
exit /b 0

:check_backend
powershell.exe -NoProfile -ExecutionPolicy Bypass -Command "try { $response = Invoke-WebRequest -UseBasicParsing -Uri 'http://127.0.0.1:8080/api/hello' -TimeoutSec 1; if ($response.StatusCode -eq 200) { exit 0 } else { exit 1 } } catch { exit 1 }" >nul 2>&1
exit /b %errorlevel%

:check_frontend
powershell.exe -NoProfile -ExecutionPolicy Bypass -Command "try { $response = Invoke-WebRequest -UseBasicParsing -Uri 'http://127.0.0.1:5173/' -TimeoutSec 1; if ($response.StatusCode -eq 200) { exit 0 } else { exit 1 } } catch { exit 1 }" >nul 2>&1
exit /b %errorlevel%

:failed
echo.
echo PayFlow could not be started. See the error above.
pause
exit /b 1
