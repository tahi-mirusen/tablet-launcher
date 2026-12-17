# SevTabOS (旧 Tablet Launcher)

Android タブレット用ホームランチャー + ローカルHTTPサーバー。
rooted Android 7.0+ (arm64) 向けに開発・実機検証済み。

📄 **[詳細仕様書 (docs/SEVTABOS.md)](docs/SEVTABOS.md)** — アーキテクチャ・全API・設定項目・機能一覧

## クイックスタート

## 機能

- **デスクトップ/ウィンドウ管理**: ファイルエクスプローラー、Webブラウザ、ターミナル、設定などをウィンドウ表示
- **HTTP APIサーバー** (port 8080): ブラウザからタブレットを操作
- **Web UI**: `http://<tablet-ip>:8080` にアクセス（Basic認証対応）
- **Linux環境 (Alpine/proot)**: Alpine Linuxをprootで実行。Python3/tkinter/X11(Xvfb+x11vnc+noVNC)対応
- **Pythonアプリ実行**: `/sdcard/python/` の .py をワンクリック実行
- **デスクトップショートカット**: Pythonスクリプト/シェルコマンド/地震監視をアイコン化
- **地震監視**: P2P地震情報 WebSocket でリアルタイム受信。震度1以上・EEW・津波警報を通知。気象庁ポーリングにフォールバック。全履歴をローカル保存
- **通知取得**: NotificationListenerService で全アプリ通知を収集・表示（要「通知へのアクセス」許可）
- **省電力モード**: CPUガバナーをpowersaveに切替（su権限使用）
- **バッテリー監視**: 残量・電圧・温度の表示と充電アラート通知
- **画面共有**: WebSocket経由の画面ストリーム + noVNC
- **データ収集**: メトリクス・加速度・地震/通知/アプリ起動イベントを匿名でJSONL記録。任意のURLへ自動アップロード（受信側は `tools/collector_receiver.py`）

### データ収集の使い方

1. PCで受信サーバーを起動: `python tools/collector_receiver.py`（既定ポート8790、`collected-data/` に保存）
2. タブレットの設定 → データ収集 で「収集」をONにし、送信先URLに `http://<PCのIP>:8790` を入力して保存
3. 記録間隔・今すぐ送信/記録/全削除は同じ画面から操作可能

収集内容は匿名化されています（ユーザー名・ファイル名・通知本文・ウィンドウタイトル等は含みません）。URLを空欄にすればタブレット内への保存のみになります。

## ビルド

```
.\gradlew.bat assembleDebug
```

出力: `app/build/outputs/apk/debug/app-debug.apk`

## 構成

- `minSdk 24` / Kotlin / NanoHTTPD / OkHttp
- `su` (Magisk) によるroot操作を一部機能で使用（省電力・Alpine管理・通知設定画面起動など）

## ライセンス

MIT License — 詳細は [LICENSE](LICENSE) を参照。

## クレジット / オープンソースライブラリ

| ライブラリ | ライセンス | 用途 |
|---|---|---|
| [NanoHTTPD](https://github.com/NanoHttpd/nanohttpd) | Apache-2.0 | HTTPサーバー |
| [ZXing](https://github.com/zxing/zxing) | Apache-2.0 | QRコード生成 |
| [OkHttp](https://github.com/square/okhttp) | Apache-2.0 | WebSocketクライアント（地震P2P） |
| [AndroidX](https://developer.android.com/jetpack/androidx) | Apache-2.0 | Androidサポートライブラリ |
