# 設計判断

## 2026-12: バックエンドを Pure Go に置き換える

### 決定

- バックエンドは Go 1.27 の単一バイナリにする。
- HTTP は標準ライブラリ `net/http`（Go 1.22+ のメソッド付きパターン）を使い、
  ルータ用フレームワークは入れない。
- 永続化は SQLite + `modernc.org/sqlite`（CGO 不要、FTS5/trigram 対応）にする。
- 実行イメージは最小構成の `scratch`（非 root UID 65532、シェルなし）にする。
  `gcr.io/distroless/static-debian12:nonroot` を第一候補にしたが、この作業環境から
  `gcr.io` に到達できなかったため、同じ性質（静的バイナリ・非 root・シェルなし）を
  満たす `scratch` を採用した。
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
- **distroless 実行イメージ**: この環境から `gcr.io` を解決できず取得できなかった。
  配布先では distroless に差し替え可能だが、CI で再現できる `scratch` を既定にした。

### 移行

- 既存の `storage/cache.db`（法令 XML / body / tabs）はそのまま使う。
  スキーマ v4 でアノテーション用テーブルを追加する。
- 既存の `storage/annotations.realm` は `realm-reader/export-all.js` で
  JSON に書き出し、`elaws import --json` で一度だけ取り込む。
  継続的な Realm 相互運用はしない。
- フロントの `.realm` import/export UI は JSON の import/export に置き換える。

### テスト方針

- Go: 設定・認証・XML パーサ・ストア・API のユニットテスト。
  XML パーサは `web/e2e/fixtures/*.json`（旧 Node パーサの実出力）と
  突き合わせて回帰を防ぐ。
- Web: 既存の Vitest / Playwright を維持。認証モックを追加する。
- ビルド: Docker で `go test ./...`、`pnpm test`、`pnpm build` を通す。
