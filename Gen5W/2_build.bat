@echo off
setlocal
if not exist "%~dp0Gen5WLauncher\oem\framework-res.apk" (
  echo ERROR: Gen5WLauncher\oem\framework-res.apk is missing. See README_KO.txt.
  pause
  exit /b 1
)
rem Map this kit folder to a spare drive letter so the build tools only see an
rem ASCII path (folder names with Korean letters or spaces can break aapt/javac).
set "KIT=%~dp0"
set "KIT=%KIT:~0,-1%"
set "DRV="
for %%D in (W V U T S R Q P O N) do if not defined DRV if not exist %%D:\ set "DRV=%%D:"
if not defined DRV (
  echo ERROR: no free drive letter for SUBST.
  pause
  exit /b 1
)
subst %DRV% "%KIT%"
if errorlevel 1 (
  echo ERROR: subst %DRV% failed.
  pause
  exit /b 1
)
echo Kit folder mapped to %DRV%\
cd /d %DRV%\Gen5WLauncher
powershell -NoProfile -ExecutionPolicy Bypass -File "%DRV%\Gen5WLauncher\scripts\build.ps1"
set "RC=%ERRORLEVEL%"
echo Output files: %KIT%\Gen5WLauncher\dist
cd /d "%KIT%"
subst %DRV% /d
echo.
if "%RC%"=="0" (echo RESULT: OK) else (echo RESULT: FAILED, exit code %RC%)
pause
exit /b %RC%
