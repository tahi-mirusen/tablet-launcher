# SevTabOS — project notes

## Rules

- **`docs/manual.html` を1文字でも変更したら、必ず `docs/SevTabOS-Manual.pdf` を再生成してコミットすること。例外なし。**
  手順（この順番で必ず実行）:
  1. `docs/manual.html` を編集
  2. 下記コマンドでPDF再生成
  3. `git add docs/manual.html docs/SevTabOS-Manual.pdf`（**両方を必ずステージ**）
  4. コミット＆push
  PDFが古いままコミットすることは禁止。
  PDF化コマンド（Edgeヘッドレス）:
  ```
  "C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe" --headless --disable-gpu --print-to-pdf="C:\Users\morih\TabletLauncher\docs\SevTabOS-Manual.pdf" --no-pdf-header-footer "file:///C:/Users/morih/TabletLauncher/docs/manual.html"
  ```

## Build / install / release

- ビルド: `./gradlew assembleRelease`（APK: `app/build/outputs/apk/release/app-release.apk`）
- タブレットへインストール: `adb connect 192.168.2.100:5555` → `adb -s 192.168.2.100:5555 install -r app/build/outputs/apk/release/app-release.apk`（リリース署名のためrelease APK必須）
- リリース: `versionCode`/`versionName` を `app/build.gradle` で上げ、`git tag vX.Y` → `git push origin master vX.Y` → `gh release create vX.Y <apk> --title ... --notes ...`（アセット名は `sevtabos-X.Y.apk` にリネームしてアップロード）
- サイトのお知らせ: `docs/index.html` の `.announce` バナーを更新

## Web UI (app/src/main/assets/www/)

- `index.html` がメインUI、`i18n.js` が多言語辞書（STR: jaキー → [en,zh,ko,ru]）。新規文字列は `T()` でラップし辞書に追加
- **JS変更後は必ず構文チェック**: `<script>` ブロックを個別に抽出して `node --check`（連結チェックはパス解決ミスで無効になることがある）
- APIエンドポイントは `TabletHttpServer.kt` の `route()`、認証免除は `serve()` の `exempt`
