@echo off
chcp 65001 >nul
setlocal EnableDelayedExpansion
title SevTabOS インストーラー

rem ============================================================
rem  SevTabOS PC インストーラー (Windows)
rem  - adb 接続 → 最新APKインストール → 起動確認
rem  - root(Magisk等)の検出と案内
rem ============================================================

set "PKG=com.example.tabletlauncher"
set "DEF_IP=192.168.2.100"
set "DEF_PORT=5555"
set "WORK=%LOCALAPPDATA%\SevTabOS"
set "PT=%WORK%\platform-tools"
set "APK=%WORK%\sevtabos.apk"

echo ============================================
echo   SevTabOS インストーラー
echo ============================================
echo.

rem ---------- 1. adb を探す ----------
echo [1/5] adb を確認しています...
set "ADB="
where adb >nul 2>nul && set "ADB=adb"
if not defined ADB if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not defined ADB if exist "%PT%\adb.exe" set "ADB=%PT%\adb.exe"

if not defined ADB (
  echo   adb が見つかりません。platform-tools をダウンロードします...
  if not exist "%WORK%" mkdir "%WORK%"
  powershell -NoProfile -Command "[Net.ServicePointManager]::SecurityProtocol='Tls12'; Invoke-WebRequest -Uri 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip' -OutFile '%WORK%\pt.zip'" || goto :err_dl
  powershell -NoProfile -Command "Expand-Archive -Force '%WORK%\pt.zip' '%WORK%'"
  set "ADB=%PT%\adb.exe"
  if not exist "!ADB!" goto :err_dl
  echo   platform-tools を %PT% に展開しました。
)
echo   adb: %ADB%
echo.

rem ---------- 2. タブレットIP入力 ----------
echo [2/5] タブレットのIPアドレスを入力してください
echo   （タブレットで SevTabOS を起動し、設定画面に表示されるアドレス）
set /p "TIP=IPアドレス [%DEF_IP%]: "
if "%TIP%"=="" set "TIP=%DEF_IP%"
set /p "TPORT=ポート [%DEF_PORT%]: "
if "%TPORT%"=="" set "TPORT=%DEF_PORT%"
set "DEV=%TIP%:%TPORT%"
echo.

rem ---------- 3. 接続（必要ならペアリング） ----------
echo [3/5] %DEV% に接続しています...
"%ADB%" connect %DEV% >nul 2>nul
"%ADB%" devices | findstr /C:"%TIP%" | findstr /C:"device" >nul && goto :connected

echo   直接接続できません。ワイヤレスデバッグのペアリングを行います。
echo   （タブレット側: 設定 → 開発者向けオプション → ワイヤレスデバッグ → 「ペア設定コードによる端末のペア設定」）
set /p "PPORT=ペアリングポート（画面に表示される番号）: "
set /p "PCODE=ペアリングコード（6桁）: "
if "%PPORT%"=="" goto :err_conn
"%ADB%" pair %TIP%:%PPORT% %PCODE%
if errorlevel 1 goto :err_conn
"%ADB%" connect %DEV%
"%ADB%" devices | findstr /C:"%TIP%" | findstr /C:"device" >nul || goto :err_conn

:connected
echo   接続しました: %DEV%
echo.

rem ---------- 4. APK 取得＆インストール ----------
echo [4/5] APK を取得しています...
set "APK_URL="
for /f "usebackq delims=" %%u in (`powershell -NoProfile -Command "(Invoke-RestMethod 'https://api.github.com/repos/tahi-mirusen/tablet-launcher/releases/latest').assets | Where-Object { $_.name -like 'sevtabos-*.apk' } | Select-Object -First 1 -ExpandProperty browser_download_url"`) do set "APK_URL=%%u"

if defined APK_URL (
  echo   最新リリースをダウンロード: !APK_URL!
  powershell -NoProfile -Command "[Net.ServicePointManager]::SecurityProtocol='Tls12'; Invoke-WebRequest -Uri '!APK_URL!' -OutFile '%APK%'" || goto :err_apk
) else (
  echo   リリースAPKが見つかりません。ローカルAPKのパスを入力してください:
  set /p "LAPK=APKパス: "
  if "%LAPK%"=="" goto :err_apk
  copy /y "%LAPK%" "%APK%" >nul || goto :err_apk
)
if not exist "%APK%" goto :err_apk

echo   インストール中...
"%ADB%" -s %DEV% install -r "%APK%"
if errorlevel 1 goto :err_inst

echo   アプリを起動しています...
"%ADB%" -s %DEV% shell monkey -p %PKG% -c android.intent.category.LAUNCHER 1 >nul 2>nul

rem ---------- 5. root / Magisk 検出 ----------
echo.
echo [5/5] root 環境を確認しています...
"%ADB%" -s %DEV% shell "su -c id" 2>nul | findstr /C:"uid=0" >nul
if not errorlevel 1 (
  echo   root が検出されました（Magisk等）。プロセス管理・強制終了などの機能が使えます。
) else (
  echo   root は検出されませんでした。
  echo   タスクマネージャーの全プロセス表示・強制終了など一部機能には root が必要です。
  echo   root を導入する場合は Magisk をインストールしてください:
  echo   https://topjohnwu.github.io/Magisk/
  echo   ※ ブートローダーのアンロックが必要です。保証対象外になる場合があります。
)

echo.
echo ============================================
echo   インストール完了！
echo ============================================
echo   Web UI: http://%TIP%:8080/
echo   ブラウザで開きますか？ [Y/n]
set /p "OPEN=ブラウザで開く [Y/n]: "
if /i not "%OPEN%"=="n" start "" "http://%TIP%:8080/" start "" "http://%TIP%:8080/"
echo.
pause
exit /b 0

:err_dl
echo [ERROR] platform-tools のダウンロードに失敗しました。手動で https://developer.android.com/tools/releases/platform-tools から取得し、adb.exe をPATHに通してください。
goto :end
:err_conn
echo [ERROR] デバイスに接続できません。タブレットでワイヤレスデバッグが有効か確認してください。
goto :end
:err_apk
echo [ERROR] APKを取得できませんでした。
goto :end
:err_inst
echo [ERROR] APKのインストールに失敗しました。
goto :end
:end
pause
exit /b 1
