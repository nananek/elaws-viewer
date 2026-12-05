# 設計判断

## 2026-12: バックエンドを Pure Go に置き換える

### 決定

- バックエンドは Go 1.27 の単一バイナリにする。
- HTTP は標準ライブラリ `net/http`（Go 1.22+ のメソッド付きパターン）を使い、
  ルータ用フレームワークは入れない。
- 永続化は SQLite + `modernc.org/sqlite`（CGO 不要、FTS5/trigram 対応）にする。
- 実行イメージは `gcr.io/distroless/static-debian12:nonroot`（非 root UID 65532、
  シェルなし）にする。
- 認証は単一ユーザー。`.env` の `ELAWS_USERNAME` と
  `ELAWS_PASSWORD_HASH`（PBKDF2-SHA256）を使い、Web は HttpOnly Cookie、
  Android は Bearer トークンで同じ API を叩く。

### 理由

- 既存の Node 実装は Realm（Node SDK）に強く依存しており、Realm には
  実用的な Go SDK がない。完全 Go 化には保存層の移行が必須だった。
- 個人利用・単一ユーザー・同時実行が少ないため、SQLite で十分。
  `modernc.org/sqlite` は CGO 不要で、arm64/amd64 のクロスビルドと
  distroless の静的バイナリに合う。
- FTS5 の trigram トークナイザは 3 文字以上の日本語検索に向く。
  2 文字検索は `LIKE` にフォールバックする。

### 却下した案

- **Go API + Node Realm サイドカー**: 既存の Realm 相互運用は維持できるが、
  実行時に Node と Realm を残す必要があり「Pure Go」にならない。
- **Go + Realm ファイルの独自読み書き**: Realm のファイル形式（B-tree /
  group / schema）を Go で再実装するのは現実的でない。
- **JSON ファイル保存**: 依存は減るが、検索・同時更新・バックアップを
  自前実装する必要があり、SQLite の利点を捨てることになる。
- **`scratch` 実行イメージ**: ビルド環境によっては `gcr.io` に到達できないため
  フォールバック候補にはなるが、CA 証明書や passwd を自前で用意する必要がある。
  標準で同じ性質を得られる distroless を既定にした。

### 移行

- 既存の `storage/cache.db`（法令 XML / body / tabs）はそのまま使う。
  スキーマ v4 でアノテーション用テーブルを追加する。
- 既存の `storage/annotations.realm` は `realm-reader/export-all.js` で
  JSON に書き出し、`elaws import-json` で一度だけ取り込む。
  継続的な Realm 相互運用はしない。
- フロントの `.realm` import/export UI は JSON の import/export に置き換える。

## 2026-12: Android アプリを追加する

### 決定

- Kotlin + Jetpack Compose + Material3 で実装する。
- `minSdk 26` / `targetSdk 35` / `compileSdk 35`。Pixel 10a は 1080×2424 / 420dpi
  の Pixel 10 プロファイルでエミュレータ確認する。
- edge-to-edge を有効にし、`WindowInsets.safeDrawing` と
  `WindowInsets.navigationBars` で上端・下端を処理する。
- 法律本文は e-Gov のマークアップに沿って組む。本文と本文中の括弧は明朝体、
  条項号番・条文見出し・条文見出しの括弧書きはゴシック体。
  本文中の括弧はグレーで少し小さくする。Web/Android 共通。
- 条文番号と第1項は同じ行に置き、項番号は e-Gov の表記（２、３…）をそのまま使う。
  XML に ParagraphNum が無い法令（憲法など）だけ、第2項以降に丸数字を補う。
- アイコンはクリーム地 + 明朝「六法」に統一する。
- F-Droid は GitHub Pages 上の自前リポジトリとして配布する。APK 署名と
  index 署名は GitHub Actions secrets で扱い、鍵はコミットしない。

### 理由

- Web の配色・余白・タイポグラフィを Compose にそのまま移植しやすい。
- Pixel 10a のパンチホール / ジェスチャーナビゲーション下でもコンテンツを欠けない。
- 法律本文の可読性は明朝体の方が高く、ユーザーの既存の読み方に合う。
- 自前 F-Droid リポジトリなら、f-droid.org の審査を待たずに更新を配布できる。

### 却下した案

- XML Views: Compose より画面遷移・状態管理・insets の記述が冗長になる。
- Flutter: Web とのデザイン共有はできるが、Android の insets と F-Droid ビルドを
  別途作り直す必要がある。
- 文字入りアイコン: フォント依存とカーニング調整が残るため、今回の指摘を再発しやすい。

### テスト方針

- Go: 設定・認証・XML パーサ・ストア・API のユニットテスト。
  XML パーサは `web/e2e/fixtures/*.json`（旧 Node パーサの実出力）と
  突き合わせて回帰を防ぐ。
- Web: 既存の Vitest / Playwright を維持。認証モックを追加する。
- ビルド: Docker で `go test ./...`、`pnpm test`、`pnpm build` を通す。
