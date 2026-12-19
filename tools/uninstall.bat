@echo off
setlocal
title SevTabOS Uninstaller

rem ============================================================
rem  SevTabOS Uninstaller (Windows)
rem  - adb uninstall (app + all data removed)
rem ============================================================

set "PKG=com.example.tabletlauncher"
set "DEF_IP=192.168.2.100"
set "DEF_PORT=5555"
set "WORK=%LOCALAPPDATA%\SevTabOS"
set "PT=%WORK%\platform-tools"

echo ============================================
echo   SevTabOS Uninstaller
echo ============================================
echo.
echo   WARNING: the app and ALL data (settings, collected
echo   data, history) will be deleted.
echo.
set /p "CONF=Uninstall? [y/N]: "
if /i not "%CONF%"=="y" (echo Cancelled. & pause & exit /b 0)

rem ---------- find adb ----------
set "ADB="
where adb >nul 2>nul && set "ADB=adb"
if not defined ADB if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not defined ADB if exist "%PT%\adb.exe" set "ADB=%PT%\adb.exe"
if not defined ADB (
  echo adb not found. Run install.bat first to get platform-tools.
  pause & exit /b 1
)

rem ---------- connect ----------
set /p "TIP=Tablet IP address [%DEF_IP%]: "
if "%TIP%"=="" set "TIP=%DEF_IP%"
set /p "TPORT=Port [%DEF_PORT%]: "
if "%TPORT%"=="" set "TPORT=%DEF_PORT%"
set "DEV=%TIP%:%TPORT%"

"%ADB%" connect %DEV% >nul 2>nul
"%ADB%" devices | findstr /C:"%TIP%" | findstr /C:"device" >nul
if errorlevel 1 (
  echo Could not connect. Check that wireless debugging is enabled.
  echo ^(If pairing is required, run install.bat first^)
  pause & exit /b 1
)

rem ---------- uninstall ----------
echo Uninstalling: %PKG%
"%ADB%" -s %DEV% uninstall %PKG%
if errorlevel 1 (
  echo [ERROR] Uninstall failed.
  pause & exit /b 1
)

"%ADB%" disconnect %DEV% >nul 2>nul
echo.
echo ============================================
echo   Uninstall complete
echo ============================================
echo   %PKG% and all its data were removed.
echo   platform-tools remains at %WORK% (delete manually if unneeded).
echo.
pause
exit /b 0
