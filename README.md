# SevTabOS (旧 Tablet Launcher)

Android タブレットを「常時起動の情報端末」に変えるホームランチャー + ローカルHTTPサーバー。
rooted Android 7.0+ (arm64) 向けに開発・実機検証済み。現在 **v2.11.x**。

ブラウザ（PC・スマホ・他タブレット）から `http://<タブレットIP>:8080` にアクセスするだけで、
ファイル操作・ターミナル・地震速報・家計簿・RSS・BBS・監視カメラなどをWeb UIから操作できます。

📄 **[詳細仕様書 (docs/SEVTABOS.md)](docs/SEVTABOS.md)** — アーキテクチャ・全API・設定項目
📖 **[ユーザーマニュアル (docs/manual.html)](docs/manual.html)** — PDF版: `docs/SevTabOS-Manual.pdf`
🌐 **[プロジェクトサイト](https://tahi-mirusen.github.io/tablet-launcher/)** — `docs/index.html`

---

## 主な機能

### 🖥 デスクトップ / ウィンドウ管理

- **ファイルエクスプローラー** — zip解凍・圧縮、画像一括変換（長辺リサイズ/回転/トリミング/明るさ・コントラスト/透かし文字）、重複検出（完全一致/類似画像pHash/空フォルダ/大容量TOP）、USB間コピー、デバイス間ファイル送信
- **Webブラウザ / ターミナル / コンソール / Linux(LX)** — 内蔵ブラウザ、suシェル端末、Alpine Linux (proot) + X11/noVNC
- **Python実行** — `/sdcard/python/` の `.py` をワンクリック実行
- **デスクトップショートカット** — Python/シェルコマンド/地震監視をアイコン化
- **ウィジェットメーカー** — 時計・天気・バッテリー・RSS・JSON API値・株価/為替・家計簿などを自由に組み合わせたカスタムウィジェットを作成
- **設定画面** — 検索ボックス付き（入力で該当項目へジャンプ＆ハイライト）、テーマ/言語/リージョン切替
- **5言語対応** — 日本語・English・中文・한국어・Русский（`i18n.js` 辞書 + サーバー側 `I18n.kt`）

### 🌊 地震・防災

- **緊急地震速報(EEW)** — P2P WebSocketでリアルタイム受信。対象地域の予想最大震度を**音声読み上げ**（TTS）
- **震度情報(DetailScale)** — 観測された最大震度を即時読み上げ。最低震度の閾値設定可
- **地震履歴** — 全履歴をローカル保存・一覧表示。全画面警告アラート
- **津波警報・気象警報** — 通知＋履歴記録
- 気象庁ポーリングへのフォールバックあり

### 🔔 通知

- **NotificationListenerService** — 全アプリ通知を収集・一覧表示・既読管理
- **通知ルール** — 静粛時間帯、アプリ別ミュート、**重要アプリ例外**（静粛・ミュートをバイパス）、静粛中に許可する重要度の選択
- 過去24時間の通知レポート

### 📊 データ収集・可視化

- **匿名データ収集** — メトリクス(CPU/MEM/電池/温度/ネットワーク)・加速度・地震/通知/アプリ起動イベントをJSONL記録。任意URLへ自動アップロード（受信側 `tools/collector_receiver.py`）
- **システムグラフ** — CPU/メモリ/温度/通信量の時系列表示

### 💰 家計簿

- 金額・カテゴリ・メモ入力 → 月別合計・カテゴリ別グラフ（横棒＋ドーナツ）・前月比
- **月予算アラート** — 予算超過時に通知。予算バー表示
- **ウィジェットパーツ** — デスクトップに今月の支出＋予算バーを常時表示

### 📡 情報・コミュニケーション

- **RSSリーダー** — RSS/Atomフィード登録（Shift_JIS/EUC-JP自動判定）、一覧・既読管理、**記事のローカル保存**（オフライン読書）
- **BBS伝言板 / デバイス間チャット** — LAN内デバイス間でメッセージ投稿。宛先指定の1対1チャット風UI
- **音声アシスタント** — 「todoに牛乳を追加」「15時に通知して」等の音声/テキストコマンドでToDo・スケジュール操作、TTS読み上げ応答
- **音声メモ** — 録音→`/sdcard/VoiceMemos/`保存。OpenAI互換APIで**音声文字起こし**（設定でエンドポイント指定）

### 📷 カメラ・録画

- **監視カメラ** — Webカメラプレビュー＋動体検知（差分検出）。検知時に自動スクリーンショット保存（`/sdcard/Motion/`）
- **離席検知** — 一定時間無人で自動画面OFF
- **タイムラプス撮影** — 画面を定期キャプチャ→WebM動画化
- ※カメラ機能はHTTPSまたはlocalhost接続が必要（ブラウザのセキュリティ制限）

### 🕐 常駐・演出

- **時計モード（サイネージ）** — フルスクリーンで時計＋天気を常駐表示
- **間違い探しゲーム** — ランダム図形を2枚生成、タップで違いを指摘
- **楽譜ビューア** — 画像フォルダをめくり表示、ピンチ/ボタンでズーム

### ⚙ 自動化

- **スケジュールジョブ** — 毎日/毎週/毎時の時刻指定でコマンド実行（収集・バックアップ・任意シェル）
- **自動再起動・調光・画面OFF時間帯** — 設定した時間帯で自動制御
- **USBバックアップ** — 差分コピー、世代ローテーション（最新8世代）、毎日時刻/空き容量閾値トリガー、世代一覧UI
- **アプリ自動更新** — GitHub ReleasesからAPK検出・ダウンロード・インストール
- **省電力モード** — CPUガバナーをpowersaveに切替

### 🔐 セキュリティ

- **Basic認証 / TOTP二段階認証** — Web UIアクセス制御
- **Googleログイン** — OAuthデバイスフロー対応
- 設定のエクスポート/インポート・世代バックアップ
- パストラバーサル対策・アップロードサイズ制限

---

## 必要環境

| 項目 | 要件 |
|---|---|
| デバイス | Android 7.0+ (API 24) / **arm64** / **rooted (Magisk推奨)** |
| CPU | arm64-v8a |
| 権限 | su権限（一部機能で必須） |
| ネットワーク | 同一LAN内のクライアントからアクセス |

> root権限は省電力モード・Alpine管理・画面キーイベント・一部システム設定に使用します。
> 非rootでも基本機能（ファイル・HTTP・Web UI）は動作しますが、一部機能が制限されます。

## ビルド

```bash
# デバッグビルド
./gradlew assembleDebug

# リリースビルド（署名済みAPK）
./gradlew assembleRelease
```

出力:
- `app/build/outputs/apk/debug/app-debug.apk`
- `app/build/outputs/apk/release/app-release.apk`

### CI

GitHub Actions (`.github/workflows/build.yml`) でタグ push 時にリリースAPKを自動ビルド。
`gh release` で `sevtabos-X.Y.apk` として公開されます。

## インストール

```bash
# adb経由
adb install -r app-release.apk

# またはタブレット上でAPKを直接インストール
# （初回は「提供元不明のアプリ」を許可）
```

初回起動後、設定画面で以下を許可してください：

- **通知へのアクセス** — 通知履歴・通知ルール機能に必要
- **su権限** — MagiskでSevTabOSにroot許可
- **バッテリー最適化の除外** — 常時接続維持に推奨

## 使い方

### Web UIアクセス

```
http://<タブレットのIPアドレス>:8080
```

例: `http://192.168.2.100:8080`

- 認証を有効にした場合はBasic認証またはログイン画面が表示されます
- PWA対応（`manifest.webmanifest` + Service Worker）— ホーム画面に追加するとアプリ風に使えます

### デスクトップショートカット追加

設定 → その他 → デスクトップショートカット で Pythonスクリプトやシェルコマンドをアイコン化できます。

## アーキテクチャ

```
app/src/main/java/com/example/tabletlauncher/
├── MainActivity.kt          # ホーム画面Activity
├── ServerService.kt         # フォアグラウンドサービス（HTTPサーバー常駐）
├── TabletHttpServer.kt      # NanoHTTPDベースのHTTP API（118エンドポイント）
├── DesktopFragment.kt       # デスクトップ/ウィジェット描画
├── ExplorerFragment.kt      # ファイルエクスプローラー
├── SettingsFragment.kt      # 設定画面
├── TerminalFragment.kt      # suシェルターミナル
├── WebFragment.kt           # 内蔵WebViewブラウザ
├── Quake.kt                 # 地震監視・TTS読み上げ
├── P2P.kt                   # P2P WebSocket（地震情報リアルタイム受信）
├── NotifListenerService.kt  # 通知リスナー
├── Backup.kt                # USB差分バックアップ・世代管理
├── Collector.kt             # 匿名データ収集
├── LinuxManager.kt          # Alpine Linux (proot) 管理
├── GoogleAuth.kt            # Google OAuth
├── Totp.kt                  # TOTP二段階認証
├── Updater.kt               # アプリ自動更新
├── I18n.kt                  # サーバー側多言語
├── Prefs.kt                 # SharedPreferencesラッパー
├── FileOps.kt               # ファイル操作ユーティリティ
├── Battery.kt               # バッテリー監視
├── ScreenStreamServer.kt    # 画面ストリーム/WebSocket
└── BootReceiver.kt          # 起動時自動起動

app/src/main/assets/www/
├── index.html               # メインWeb UI（シングルページ）
├── login.html               # ログイン画面
├── i18n.js                  # クライアント側多言語辞書
├── sw.js                    # Service Worker（オフライン対応）
├── manifest.webmanifest     # PWAマニフェスト
└── icons/                   # アイコンSVG
```

## APIサーバー

`TabletHttpServer.kt` が NanoHTTPD 上に **118個のRESTエンドポイント**を実装。

### 代表的なエンドポイント

| カテゴリ | エンドポイント例 |
|---|---|
| ファイル | `/api/files`, `/api/file`, `/api/upload`, `/api/download`, `/api/zip`, `/api/unzip`, `/api/delete`, `/api/mkdir`, `/api/rename` |
| 画像 | `/api/image/convert`, `/api/thumb`, `/api/dupes` |
| システム | `/api/stats`, `/api/battery`, `/api/screen`, `/api/exec`, `/api/screenoff` |
| 地震 | `/api/quake`, `/api/quake/history` |
| 通知 | `/api/notifications`, `/api/notif/read` |
| スケジュール | `/api/schedule` |
| バックアップ | `/api/backup`, `/api/backup/gens` |
| データ収集 | `/api/collector`, `/api/sysgraph` |
| 家計簿 | `/api/kakeibo` |
| RSS | `/api/reader`, `/api/fetch` |
| BBS/チャット | `/api/bbs` |
| 音声 | `/api/speak`, `/api/transcribe` |
| ウィジェット | `/api/widget/*` |
| デバイス | `/api/devices`, `/api/inbox` |
| 設定 | `/api/settings/export`, `/api/settings/import`, `/api/settings/history` |
| その他 | `/api/todo`, `/api/apps`, `/api/wallpaper`, `/api/clipimg` |

### 認証

- `Prefs.authEnabled` でBasic認証を有効化可能
- TOTP（Google Authenticator等）対応
- Googleログイン（OAuth 2.0デバイスフロー）
- `/api/inbox`, `/send`, `/share`, `/login`, `/api/auth`, `/api/login`, `/api/setup` は認証免除

## 設定項目（主要）

| 項目 | 説明 |
|---|---|
| 言語 | ja/en/zh/ko/ru |
| テーマ | ライト/ダーク/自動 |
| リージョン | 日本/海外（地震通知・TTSの有効/無効を制御） |
| 通知ルール | 静粛時間帯・ミュート・重要アプリ例外・重要度バイパス |
| 地震 | 対象地域・EEW音声・震度情報音声・最低震度 |
| スケジュール | 自動再起動・調光・画面OFF時間帯・カスタムジョブ |
| バックアップ | 間隔・毎日時刻・空き容量閾値・対象フォルダ |
| データ収集 | ON/OFF・間隔・送信先URL |
| 文字起こし | OpenAI互換APIエンドポイント |
| デバイス登録 | LAN内他SevTabOSデバイスとの連携 |

## i18n

- クライアント: `i18n.js` の `STR` 辞書（ja → [en,zh,ko,ru]）
- サーバー: `I18n.kt` の `t()`/`tf()` 関数
- 新規文字列は `T("日本語")` でラップし、辞書に4言語分追加

## トラブルシューティング

| 症状 | 対処 |
|---|---|
| サーバーに繋がらない | 同一Wi-Fi確認、`adb shell netstat -tlnp \| grep 8080` でポート確認 |
| su権限が効かない | Magiskでアプリにroot許可、`su -c id` で確認 |
| 通知が取れない | 設定→通知へのアクセスを許可 |
| カメラが動かない | HTTPSまたはlocalhostでアクセス（ブラウザ制限） |
| iOSで文字化け | v2.11.2以降でUTF-8 BOM対応済み。ブラウザキャッシュをクリア |
| 遅い | v2.9.3以降でgzip圧縮＋キャッシュ対応済み |

## プライバシー

- データ収集は**匿名化**（ユーザー名・ファイル名・通知本文・ウィンドウタイトル等は含まない）
- すべてのデータはローカル（`/sdcard/` or アプリ領域）に保存
- 外部送信は設定したURLのみ（データ収集・RSS・株価API等）

## クレジット / オープンソースライブラリ

| ライブラリ | ライセンス | 用途 |
|---|---|---|
| [NanoHTTPD](https://github.com/NanoHttpd/nanohttpd) | BSD-3 | HTTPサーバー |
| [ZXing](https://github.com/zxing/zxing) | Apache-2.0 | QRコード生成 |
| [OkHttp](https://github.com/square/okhttp) | Apache-2.0 | WebSocketクライアント（地震P2P） |
| [AndroidX](https://developer.android.com/jetpack/androidx) | Apache-2.0 | Androidサポートライブラリ |
| [noVNC](https://github.com/novnc/noVNC) | MPL-2.0 | 画面共有VNCクライアント |
| [Leaflet](https://leafletjs.com/) | BSD-2 | 地図表示 |

## ライセンス

MIT License — 詳細は [LICENSE](LICENSE) を参照。

---

*SevTabOS is developed and tested on real rooted Android tablets.*
