# elaws-viewer Android

Kotlin + Jetpack Compose の Android クライアントです。Web と同じ配色・余白・
文字組みを使い、法律本文と本文中の括弧は明朝体、条項号番・条文見出しはゴシック体です。

## ビルド

```bash
cd android
./gradlew :app:assembleDebug
```

APK は `app/build/outputs/apk/debug/app-debug.apk` に出ます。

release ビルドは `android/keystore.properties` が必要です。

```bash
cp keystore.properties.example keystore.properties
# storeFile / storePassword / keyAlias / keyPassword を設定
./gradlew :app:assembleRelease
```

`keystore.properties` と `release.jks` はコミットしません。

## 接続先

debug ビルドの初期値は `http://10.0.2.2:3000` です。Android Emulator から
ホストの Go サーバーへ接続するためのアドレスです。実機ではログイン画面で
Tailscale 経由の HTTPS URL を入力してください。

release ビルドでは `http://` を受け付けません。

## 画面

- ログイン（サーバー URL / ユーザー名 / パスワード）
- 法令一覧・絞り込み
- e-Gov 検索と追加
- 法令本文（目次、法令内検索、ハイライト、ブックマーク）
- 横断検索
- ブックマーク一覧
- 設定・ログアウト

法律本文は長押しでハイライト色とブックマークのメニューを開きます。
ハイライトは文単位です。既存の Web/iOS の部分文字列ハイライトは本文上に
表示されます。

## 端末と insets

Pixel 10a を想定しています。エミュレータでは Pixel 10 プロファイル
（1080×2424 / 420dpi）を使いました。`enableEdgeToEdge()` と
`WindowInsets.safeDrawing` / `WindowInsets.navigationBars` で上端・下端を
処理しています。

## テスト

```bash
cd android
./gradlew :app:testDebugUnitTest
```

ユニットテストは API URL の正規化、本文のフラット化、ハイライト範囲、
法令内検索を確認します。

## F-Droid

配布用の署名と GitHub Pages の設定は [`../docs/fdroid.md`](../docs/fdroid.md)
を参照してください。
