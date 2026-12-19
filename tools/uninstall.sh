#!/usr/bin/env bash
# ============================================================
#  SevTabOS アンインストーラー (macOS / Linux)
#  - adb でアンインストール（アプリデータも全削除）
# ============================================================
set -u

PKG="com.example.tabletlauncher"
DEF_IP="192.168.2.100"
DEF_PORT="5555"
WORK="$HOME/.local/share/sevtabos"
PT="$WORK/platform-tools"

say() { printf '\033[1;36m==>\033[0m %s\n' "$*"; }
err() { printf '\033[1;31m[ERROR]\033[0m %s\n' "$*" >&2; }

echo "============================================"
echo "  SevTabOS アンインストーラー"
echo "============================================"
echo
echo "  注意: アプリと全データ（設定・収集データ・履歴）が削除されます。"
echo
read -r -p "本当にアンインストールしますか？ [y/N]: " CONF
[ "$CONF" = "y" ] || [ "$CONF" = "Y" ] || { echo "キャンセルしました。"; exit 0; }

ADB=""
for c in adb "$HOME/Library/Android/sdk/platform-tools/adb" \
         "$HOME/Android/Sdk/platform-tools/adb" "$PT/adb"; do
  if command -v "$c" >/dev/null 2>&1 || [ -x "$c" ]; then ADB="$c"; break; fi
done
[ -n "$ADB" ] || { err "adb が見つかりません。install.sh を先に実行してください。"; exit 1; }

read -r -p "タブレットのIPアドレス [$DEF_IP]: " TIP
TIP="${TIP:-$DEF_IP}"
read -r -p "ポート [$DEF_PORT]: " TPORT
TPORT="${TPORT:-$DEF_PORT}"
DEV="$TIP:$TPORT"

"$ADB" connect "$DEV" >/dev/null 2>&1
"$ADB" devices | grep -q "^$TIP.*device$" || {
  err "接続できません。ワイヤレスデバッグが有効か確認してください。"; exit 1; }

say "アンインストール中: $PKG"
"$ADB" -s "$DEV" uninstall "$PKG" || { err "アンインストール失敗"; exit 1; }
"$ADB" disconnect "$DEV" >/dev/null 2>&1

echo
echo "============================================"
echo "  アンインストール完了"
echo "============================================"
echo "  $PKG とその全データを削除しました。"
echo "  platform-tools は $WORK に残っています（不要なら手動で削除可）。"
