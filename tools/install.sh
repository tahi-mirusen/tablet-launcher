#!/usr/bin/env bash
# ============================================================
#  SevTabOS PC インストーラー (macOS / Linux)
#  - adb 接続 → 最新APKインストール → 起動確認
#  - root(Magisk等)の検出と案内
# ============================================================
set -u

PKG="com.example.tabletlauncher"
DEF_IP="192.168.2.100"
DEF_PORT="5555"
WORK="$HOME/.local/share/sevtabos"
PT="$WORK/platform-tools"
APK="$WORK/sevtabos.apk"

say() { printf '\033[1;36m==>\033[0m %s\n' "$*"; }
err() { printf '\033[1;31m[ERROR]\033[0m %s\n' "$*" >&2; }

echo "============================================"
echo "  SevTabOS インストーラー"
echo "============================================"
echo

# ---------- 1. adb ----------
say "[1/5] adb を確認しています..."
ADB=""
for c in adb "$HOME/Library/Android/sdk/platform-tools/adb" \
         "$HOME/Android/Sdk/platform-tools/adb" "$PT/adb"; do
  if command -v "$c" >/dev/null 2>&1 || [ -x "$c" ]; then ADB="$c"; break; fi
done

if [ -z "$ADB" ]; then
  say "  adb が見つかりません。platform-tools をダウンロードします..."
  mkdir -p "$WORK"
  OS="$(uname -s)"
  if [ "$OS" = "Darwin" ]; then Z="platform-tools-latest-darwin.zip"
  else Z="platform-tools-latest-linux.zip"; fi
  curl -fSL "https://dl.google.com/android/repository/$Z" -o "$WORK/pt.zip" || {
    err "ダウンロード失敗。手動で platform-tools を取得してください。"; exit 1; }
  unzip -q -o "$WORK/pt.zip" -d "$WORK" || { err "展開失敗"; exit 1; }
  ADB="$PT/adb"
  chmod +x "$ADB" 2>/dev/null || true
  [ -x "$ADB" ] || { err "adb が見つかりません"; exit 1; }
  say "  platform-tools を $PT に展開しました。"
fi
say "  adb: $ADB"
echo

# ---------- 2. IP ----------
say "[2/5] タブレットのIPアドレスを入力してください"
echo "  （タブレットで SevTabOS を起動し、設定画面に表示されるアドレス）"
read -r -p "IPアドレス [$DEF_IP]: " TIP
TIP="${TIP:-$DEF_IP}"
read -r -p "ポート [$DEF_PORT]: " TPORT
TPORT="${TPORT:-$DEF_PORT}"
DEV="$TIP:$TPORT"
echo

# ---------- 3. 接続 ----------
say "[3/5] $DEV に接続しています..."
"$ADB" connect "$DEV" >/dev/null 2>&1
if ! "$ADB" devices | grep -q "^$TIP.*device$"; then
  say "  直接接続できません。ワイヤレスデバッグのペアリングを行います。"
  echo "  （タブレット側: 設定 → 開発者向けオプション → ワイヤレスデバッグ → 「ペア設定コードによる端末のペア設定」）"
  read -r -p "ペアリングポート: " PPORT
  read -r -p "ペアリングコード（6桁）: " PCODE
  [ -n "$PPORT" ] || { err "ポートが入力されませんでした"; exit 1; }
  "$ADB" pair "$TIP:$PPORT" "$PCODE" || { err "ペアリング失敗"; exit 1; }
  "$ADB" connect "$DEV"
  "$ADB" devices | grep -q "^$TIP.*device$" || { err "接続失敗"; exit 1; }
fi
say "  接続しました: $DEV"
echo

# ---------- 4. APK ----------
mkdir -p "$WORK"
say "[4/5] APK を取得しています..."
APK_URL=$(curl -fsSL "https://api.github.com/repos/tahi-mirusen/tablet-launcher/releases/latest" \
  | grep -o '"browser_download_url": *"[^"]*sevtabos-[^"]*\.apk"' \
  | head -1 | sed 's/.*"browser_download_url": *"//; s/"$//')

if [ -n "$APK_URL" ]; then
  say "  最新リリースをダウンロード: $APK_URL"
  curl -fSL "$APK_URL" -o "$APK" || { err "APKダウンロード失敗"; exit 1; }
else
  read -r -p "リリースAPKが見つかりません。ローカルAPKのパス: " LAPK
  [ -n "$LAPK" ] && cp "$LAPK" "$APK" || { err "APKが指定されませんでした"; exit 1; }
fi
[ -f "$APK" ] || { err "APKがありません"; exit 1; }

say "  インストール中..."
"$ADB" -s "$DEV" install -r "$APK" || { err "インストール失敗"; exit 1; }
"$ADB" -s "$DEV" shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1

# ---------- 5. root ----------
echo
say "[5/5] root 環境を確認しています..."
if "$ADB" -s "$DEV" shell "su -c id" 2>/dev/null | grep -q "uid=0"; then
  say "  root が検出されました（Magisk等）。プロセス管理・強制終了などの機能が使えます。"
else
  say "  root は検出されませんでした。"
  echo "  タスクマネージャーの全プロセス表示・強制終了など一部機能には root が必要です。"
  echo "  root を導入する場合は Magisk をインストールしてください:"
  echo "  https://topjohnwu.github.io/Magisk/"
  echo "  ※ ブートローダーのアンロックが必要です。保証対象外になる場合があります。"
fi

echo
echo "============================================"
echo "  インストール完了！"
echo "============================================"
echo "  Web UI: http://$TIP:8080/"
read -r -p "ブラウザで開きますか？ [Y/n]: " OPEN
if [ "${OPEN:-Y}" != "n" ] && [ "${OPEN:-Y}" != "N" ]; then
  case "$(uname -s)" in
    Darwin) open "http://$TIP:8080/" ;;
    *) xdg-open "http://$TIP:8080/" 2>/dev/null || true ;;
  esac
fi
