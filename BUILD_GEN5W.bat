@echo off
setlocal
rem One-click: unpack the kit, use the backed-up signing keys, build. Everything is written to build_log.txt.
set "ROOT=%~dp0"
set "ROOT=%ROOT:~0,-1%"
set "KIT=%ROOT%\Gen5W"
echo Building... progress goes to "%ROOT%\build_log.txt"
call :main > "%ROOT%\build_log.txt" 2>&1
set "RC=%ERRORLEVEL%"
if "%RC%"=="0" (echo RESULT: OK) else (echo RESULT: FAILED, see build_log.txt)
timeout /t 15 >nul
exit /b %RC%

:main
echo [%time%] start
echo [1/4] Unpacking kit to %KIT% ...
powershell -NoProfile -ExecutionPolicy Bypass -Command "Expand-Archive -Force -LiteralPath '%ROOT%\Gen5W-MQ4-kit.zip' -DestinationPath '%KIT%'"
if errorlevel 1 (echo unpack failed & exit /b 1)
echo [%time%] [2/4] Signing keys
if exist "%ROOT%\keys\gen5w-launcher-author.key" (
  if not exist "%KIT%\Gen5WLauncher\keys" mkdir "%KIT%\Gen5WLauncher\keys"
  copy /y "%ROOT%\keys\*" "%KIT%\Gen5WLauncher\keys\" >nul
  echo   using keys from %ROOT%\keys
) else (
  echo   keys folder missing - stopping so no new signing key is created
  exit /b 1
)
set "DRV="
for %%D in (W V U T S R Q P O N) do if not defined DRV if not exist %%D:\ set "DRV=%%D:"
if not defined DRV (echo no free drive letter & exit /b 1)
subst %DRV% "%KIT%"
if errorlevel 1 (echo subst failed & exit /b 1)
cd /d %DRV%\Gen5WLauncher
if not exist ".build-tools\jdk\jdk-11.0.21+9\bin\javac.exe" (
  echo build tools missing - run the old setup first
  cd /d "%ROOT%\"
  subst %DRV% /d
  exit /b 1
)
echo [%time%] [4/4] Building on %DRV% ...
powershell -NoProfile -ExecutionPolicy Bypass -File "%DRV%\Gen5WLauncher\scripts\build.ps1" < nul
set "BRC=%ERRORLEVEL%"
cd /d "%ROOT%\"
subst %DRV% /d
echo [%time%] build exit code %BRC%
exit /b %BRC%
