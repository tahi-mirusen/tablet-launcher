# WinTabOS 詳細仕様書

root化された Android タブレット上で動作する、Windows風デスクトップ環境＋Webサーバー統合ランチャー。
旧称: Tablet Launcher / Tablet Server

- **対象環境**: Android 7.0+ (API 24+) / arm64 / root (su) 必須機能あり
- **実機例**: 192.168.2.100:5555 (adb), サーバーポート 8080
- **リポジトリ**: github.com/tahi-mirusen/tablet-launcher

---

## 1. アーキテクチャ

```
┌─────────────────────────────┐
│  WinTabOS Android App       │
│  ├ MainActivity (ホーム画面) │
│  │   ├ DesktopFragment      │ タブレット側ランチャーUI
│  │   ├ ExplorerFragment     │ ファイルブラウザ
│  │   ├ TerminalFragment     │ Androidターミナル
│  │   ├ WebFragment          │ 内蔵ブラウザ
│  │   └ SettingsFragment     │ 設定
│  ├ ServerService (常駐)     │ NanoHTTPD :8080
│  ├ ScreenStreamServer       │ 画面共有/VNC用 WebSocket
│  ├ NotifListenerService     │ 通知監視(要権限)
│  ├ BootReceiver             │ 自動起動
│  ├ Quake / P2P              │ 地震速報(P2P地震情報)
│  ├ Backup                   │ USB自動バックアップ
│  └ LinuxManager             │ Alpine proot環境
└─────────────────────────────┘
         │ HTTP :8080
         ▼
   Web UI (index.html) ── Windows 11 / iOS 風デスクトップ
   login.html            ── サインイン + 初期設定ウィザード
   send ページ           ── QR経由テキスト送信(スマホ用)
```

- Web UI は `app/src/main/assets/www/` に同梱され、NanoHTTPD が配信
- PWA対応 (manifest.webmanifest + アイコン) — スマホブラウザからホーム画面追加可能
- 画面幅720px未満で iOS風コンパクトUIに自動切替（設定で手動固定も可）

## 2. Web UI デスクトップ機能

### デスクトップ
- アイコン配置（長押しドラッグで並び替え、localStorageに保存）
- 右クリックメニュー：新規フォルダ / アップロード / 壁紙変更
- デフォルト壁紙：青オーロラグラデーション、右下に時計・日付ウィジェット
- カスタムショートカット（Python実行 / シェルコマンド / 地震監視）

### ウィンドウシステム
- ドラッグ移動・最大化/復元・右クリックメニュー（最大化/閉じる）
- 全ウィンドウのタイトルバーにSVGアイコン
- z-order管理

### タスクバー（Windows 11風・カスタマイズ可）
- スタートボタン → スタートメニュー（検索・最近使った項目・全アプリ一覧・ユーザー表示・ログアウト）
- ピン留め / ピン解除 / 並び替え / 表示切替 / カスタムURLボタン追加
- アイコンのみ表示（現在デフォルト）
- 右端：アップロード / フォルダ / 時計

### ファイルエクスプローラー
- 共有フォルダバー（ユーザー専用フォルダ `/sdcard/users/<name>` 自動作成・ワンクリック）
- ソート（名前/サイズ/更新日時、フォルダ優先、昇順⇄降順）
- 右クリック：開く/表示/編集/ZIP/DL/名前変更/パスコピー/削除/共有追加
- 複数選択チェックボックス → 一括ZIPダウンロード
- ドラッグ&ドロップ アップロード
- パスバークリックでフルパスコピー

### タスクマネージャー（Windows パフォーマンスタブ風）
- タブ：パフォーマンス / プロセス
- パフォーマンス：CPU / メモリ / 温度 / ネットワーク をサイドバー選択
  - 大きな使用率 + リアルタイムグラフ + 詳細情報
  - CPU: 使用率・プロセッサ名・コア数
  - メモリ: 使用率・搭載/使用可能/使用中
  - 温度: 現在・最高・最低（/sys/class/thermal）
  - ネットワーク: 受信/送信/合計 KB/s
- プロセス：一覧・PID・メモリ・重要度・強制終了(su kill)

## 3. 認証・ユーザー管理

- **初期設定ウィザード**：ユーザー0人時、**公式サイトのセットアップページ経由のみ** `/setup` で管理者作成（2ステップ）。Refererが公式サイトでない `/setup` アクセスは `/login` のゲート画面へリダイレクト
- **サインイン**：Windows風2ステップ（ユーザー名→パスワード）、Cookieセッション7日
- **複数ユーザー**：設定→アカウントで追加/削除/パスワード変更
  - ロール：`admin`（全権限）/ `user`（自分のPW変更のみ）
  - 自分自身・最後の管理者は削除不可
- パスワード：ソルト付き SHA-256 ハッシュ保存（平文非保存）
- `tl_session` Cookie（HttpOnly, SameSite=Lax）
- Basic認証フォールバックあり（API/スクリプト用、登録ユーザーで検証）
- `/api/reset`：全設定初期化（/sdcard個人ファイルは消さない、要admin）

## 4. HTTP API 一覧（:8080）

認証必須（`authorized()`）：セッションCookie or Basic or ループバック。`/login`,`/setup`,`/send`,`/api/auth|login|setup|logout` は除外。

| カテゴリ | エンドポイント |
|---|---|
| 認証 | `GET /api/auth`, `POST /api/login`, `POST /api/logout`, `POST /api/setup`, `GET/POST/DELETE /api/users`, `POST /api/reset` |
| ファイル | `GET /api/files`, `GET/POST /api/file`, `POST /api/mkdir`, `POST /api/delete`, `POST /api/rename`, `POST /api/upload`, `GET /api/zip`, `POST /api/zipmulti`, `GET /api/folders` |
| 共有フォルダ | `GET /api/folders`（共有追加/解除含む） |
| クリップボード | `GET/POST /api/clipboard` |
| システム | `GET /api/system`, `GET /api/stats`, `GET /api/procs`, `POST /api/kill`, `POST /api/power`, `GET /api/battery`, `POST /api/schedule` |
| アプリ | `GET /api/apps`（アイコンdata URL付）, `POST /api/launch`, `GET /api/windows` |
| 画面共有 | `GET /api/screen`（JPEG）, `POST /api/input`, WS/VNC: ScreenStreamServer |
| ターミナル/実行 | `POST /api/exec`（Alpine prootコマンド）, `GET /api/py/check|list`, `POST /api/py/setup|run|stop`, `GET/POST /api/py/x11` |
| Python | `/api/py/*` 一式 |
| su | `POST /api/su` |
| ショートカット | `GET/POST /api/shortcut`, `POST /api/shortcut/delete` |
| 地震 | `GET /api/quake`, `GET /api/quake/history`, `POST /api/quake/test|eewtest` |
| 通知 | `GET /api/notif`, `POST /api/notif/clear`, `POST /api/notif/open` |
| INBOX | `GET /api/inbox?since=`, `POST /api/inbox`（/send ページからQR送信） |
| その他 | `GET /api/qrcode.png`, `GET /api/wallpaper`(GET/POST), `POST /api/backup`, `GET /api/browser` |

## 5. 設定項目（server_prefs / SharedPreferences）

| 項目 | 内容 |
|---|---|
| auth_enabled / users_json / setup_done | 認証・ユーザー・初期設定済みフラグ |
| server_port | HTTPポート（既定8080） |
| shared_folders / storage_root | 共有フォルダ・ストレージルート |
| wall_color / wall_image | 壁紙色・壁紙画像（Web＋タブレット共通） |
| shortcuts | デスクトップショートカット |
| quake_enabled / quake_eew_sound / quake_eew_regions | 地震監視・EEW音・地域 |
| power_saver / keep_screen_on / battery_alert_level | 電源管理 |
| sched_reboot / sched_dim | スケジュール電源（自動再起動・省電力時間帯） |
| backup_enabled / backup_interval_min / backup_sources | USB自動バックアップ |
| auto_start | 起動時自動開始 |
| show_hidden / clipboard / device_name | その他 |

## 6. 外部連携

- **Alpine Linux (proot)**: `LinuxManager` が proot 環境を管理。`/api/exec` 経由でコマンド実行。MCサーバー管理は `/root/mcctl.sh`（start/stop/restart/status/cmd/log）
- **Minecraft**: Alpine内の `mcctl.sh` で統合管理（Web UI「Minecraft サーバー管理」）
- **地震速報**: P2P地震情報WebSocket + EEW警報音（`Quake.kt`, `P2P.kt`）
- **通知**: Android NotificationListener でタブレット通知を `/api/notif` に集約、Web Pushトースト表示
- **VNC**: ScreenStreamServer が WebSocket↔TCP ブリッジ（noVNC的な画面共有/操作）
- **QR送信**: `/send` ページにスマホでアクセス→テキスト入力→INBOXへ（トークン認証）

## 7. ビルド・リリース

- `./gradlew assembleDebug` → `app-debug.apk`
- GitHub Actions (`.github/workflows/build.yml`):
  - master push → APKビルド＋Artifact保存（`wintabos-apk`）
  - `v*` タグ push → Release自動作成（`wintabos-x.x.x.apk`）
- adb: `adb -s 192.168.2.100:5555 install -r app/build/outputs/apk/debug/app-debug.apk`

## 8. 今後の拡張候補

- マルチモニタ/外部ディスプレイ対応
- ウィンドウスナップ（左右半分配置など）
- タスクバーボタンの起動中インジケータ
- ユーザー別の壁紙・レイアウト
- PWAのオフライン対応
