@echo off
setlocal EnableDelayedExpansion
title SevTabOS Installer

rem ============================================================
rem  SevTabOS PC Installer (Windows)
rem  - adb setup -> latest APK install -> launch check
rem  - root (Magisk etc.) detection and guidance
rem ============================================================

set "PKG=com.example.tabletlauncher"
set "DEF_IP=192.168.2.100"
set "DEF_PORT=5555"
set "WORK=%LOCALAPPDATA%\SevTabOS"
set "PT=%WORK%\platform-tools"
set "APK=%WORK%\sevtabos.apk"

echo ============================================
echo   SevTabOS Installer
echo ============================================
echo.

rem ---------- 1. find adb ----------
echo [1/5] Checking adb...
set "ADB="
where adb >nul 2>nul && set "ADB=adb"
if not defined ADB if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not defined ADB if exist "%PT%\adb.exe" set "ADB=%PT%\adb.exe"

if not defined ADB (
  echo   adb not found. Downloading platform-tools...
  if not exist "%WORK%" mkdir "%WORK%"
  powershell -NoProfile -Command "[Net.ServicePointManager]::SecurityProtocol='Tls12'; Invoke-WebRequest -Uri 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip' -OutFile '%WORK%\pt.zip'" || goto :err_dl
  powershell -NoProfile -Command "Expand-Archive -Force '%WORK%\pt.zip' '%WORK%'"
  set "ADB=%PT%\adb.exe"
  if not exist "!ADB!" goto :err_dl
  echo   platform-tools extracted to %PT%.
)
echo   adb: %ADB%
echo.

rem ---------- 2. tablet IP ----------
echo [2/5] Enter the tablet IP address
echo   (shown in SevTabOS settings on the tablet)
set /p "TIP=IP address [%DEF_IP%]: "
if "%TIP%"=="" set "TIP=%DEF_IP%"
set /p "TPORT=Port [%DEF_PORT%]: "
if "%TPORT%"=="" set "TPORT=%DEF_PORT%"
set "DEV=%TIP%:%TPORT%"
echo.

rem ---------- 3. connect (pair if needed) ----------
echo [3/5] Connecting to %DEV%...
"%ADB%" connect %DEV% >nul 2>nul
"%ADB%" devices | findstr /C:"%TIP%" | findstr /C:"device" >nul && goto :connected

echo   Direct connection failed. Pairing via wireless debugging.
echo   (On tablet: Settings -^> Developer options -^> Wireless debugging -^> "Pair device with pairing code")
set /p "PPORT=Pairing port: "
set /p "PCODE=Pairing code (6 digits): "
if "%PPORT%"=="" goto :err_conn
"%ADB%" pair %TIP%:%PPORT% %PCODE%
if errorlevel 1 goto :err_conn
"%ADB%" connect %DEV%
"%ADB%" devices | findstr /C:"%TIP%" | findstr /C:"device" >nul || goto :err_conn

:connected
echo   Connected: %DEV%
echo.

rem ---------- 4. APK ----------
if not exist "%WORK%" mkdir "%WORK%"
echo [4/5] Fetching APK...
set "APK_URL="
for /f "usebackq delims=" %%u in (`powershell -NoProfile -Command "(Invoke-RestMethod 'https://api.github.com/repos/tahi-mirusen/tablet-launcher/releases/latest').assets | Where-Object { $_.name -like 'sevtabos-*.apk' } | Select-Object -First 1 -ExpandProperty browser_download_url"`) do set "APK_URL=%%u"

if defined APK_URL (
  echo   Downloading latest release: !APK_URL!
  powershell -NoProfile -Command "[Net.ServicePointManager]::SecurityProtocol='Tls12'; Invoke-WebRequest -Uri '!APK_URL!' -OutFile '%APK%'" || goto :err_apk
) else (
  echo   No release APK found. Enter a local APK path:
  set /p "LAPK=APK path: "
  if "%LAPK%"=="" goto :err_apk
  copy /y "%LAPK%" "%APK%" >nul || goto :err_apk
)
if not exist "%APK%" goto :err_apk

echo   Installing...
"%ADB%" -s %DEV% install -r "%APK%"
if errorlevel 1 goto :err_inst

echo   Launching app...
"%ADB%" -s %DEV% shell monkey -p %PKG% -c android.intent.category.LAUNCHER 1 >nul 2>nul

rem ---------- 5. root check ----------
echo.
echo [5/5] Checking root...
"%ADB%" -s %DEV% shell "su -c id" 2>nul | findstr /C:"uid=0" >nul
if not errorlevel 1 (
  echo   Root detected (Magisk etc.). Process manager and force-stop features are available.
) else (
  echo   Root not detected.
  echo   Some features (full process list, force-stop) require root.
  echo   To install root, use Magisk:
  echo   https://topjohnwu.github.io/Magisk/
  echo   NOTE: bootloader unlock required. May void warranty.
)

echo.
echo ============================================
echo   Installation complete!
echo ============================================
echo   Web UI: http://%TIP%:8080/
set /p "OPEN=Open in browser? [Y/n]: "
if /i not "%OPEN%"=="n" start "" "http://%TIP%:8080/"
echo.
pause
exit /b 0

:err_dl
echo [ERROR] Failed to download platform-tools. Get it manually from https://developer.android.com/tools/releases/platform-tools and add adb.exe to PATH.
goto :end
:err_conn
echo [ERROR] Could not connect to the device. Check that wireless debugging is enabled on the tablet.
goto :end
:err_apk
echo [ERROR] Could not obtain the APK.
goto :end
:err_inst
echo [ERROR] APK installation failed.
goto :end
:end
pause
exit /b 1
