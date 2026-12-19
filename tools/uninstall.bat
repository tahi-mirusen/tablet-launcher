@echo off
chcp 65001 >nul
setlocal EnableDelayedExpansion
title SevTabOS アンインストーラー

rem ============================================================
rem  SevTabOS アンインストーラー (Windows)
rem  - adb でアンインストール（アプリデータも全削除）
rem ============================================================

set "PKG=com.example.tabletlauncher"
set "DEF_IP=192.168.2.100"
set "DEF_PORT=5555"
set "WORK=%LOCALAPPDATA%\SevTabOS"
set "PT=%WORK%\platform-tools"

echo ============================================
echo   SevTabOS アンインストーラー
echo ============================================
echo.
echo   注意: アプリと全データ（設定・収集データ・履歴）が削除されます。
echo.
set /p "CONF=本当にアンインストールしますか？ [y/N]: "
if /i not "%CONF%"=="y" (echo キャンセルしました。 & pause & exit /b 0)

rem ---------- adb を探す ----------
set "ADB="
where adb >nul 2>nul && set "ADB=adb"
if not defined ADB if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not defined ADB if exist "%PT%\adb.exe" set "ADB=%PT%\adb.exe"
if not defined ADB (
  echo adb が見つかりません。install.bat を先に実行して platform-tools を取得してください。
  pause & exit /b 1
)

rem ---------- 接続 ----------
set /p "TIP=タブレットのIPアドレス [%DEF_IP%]: "
if "%TIP%"=="" set "TIP=%DEF_IP%"
set /p "TPORT=ポート [%DEF_PORT%]: "
if "%TPORT%"=="" set "TPORT=%DEF_PORT%"
set "DEV=%TIP%:%TPORT%"

"%ADB%" connect %DEV% >nul 2>nul
"%ADB%" devices | findstr /C:"%TIP%" | findstr /C:"device" >nul
if errorlevel 1 (
  echo 接続できません。ワイヤレスデバッグが有効か確認してください。
  echo （ペアリングが必要な場合は install.bat を先に実行してください）
  pause & exit /b 1
)

rem ---------- アンインストール ----------
echo アンインストール中: %PKG%
"%ADB%" -s %DEV% uninstall %PKG%
if errorlevel 1 (
  echo [ERROR] アンインストールに失敗しました。
  pause & exit /b 1
)

"%ADB%" disconnect %DEV% >nul 2>nul
echo.
echo ============================================
echo   アンインストール完了
echo ============================================
echo   %PKG% とその全データを削除しました。
echo   platform-tools は %WORK% に残っています（不要なら手動で削除可）。
echo.
pause
exit /b 0
