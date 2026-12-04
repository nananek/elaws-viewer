# elaws-viewer

e-Gov 法令API v2 から日本の法令本文を取得し、ハイライト・下線・タグ・ブックマーク・メモを
管理する個人用の法令ビューア。Tailscale 内 LAN で常時稼働させ、PC・iPhone・iPad・
Android から使うことを想定しています。

## 主な機能

- e-Gov 法令API v2 から法令を取得して構造化表示
- e-Gov マークアップに沿った六法組版（条文番号 + 第1項を同じ行、項番号は e-Gov 表記、号はぶら下げ）
- 条文番号ジャンプ（`123` / `第百二十三条` / `2の7` を受け付け）
- 7色マーカー + 7色下線 + 暗記隠しグレーマーカー
- ブックマーク（フォルダ整理）、タグ
- 法令内検索・横断全文検索
- タブで複数法令を同時に開く
- オフライン PWA（ホーム画面追加可）
- JSON エクスポート / インポート
- 単一ユーザーのパスワード認証（Cookie + Bearer トークン）

## 動作環境

- Go 1.27（サーバー）
- Node.js 22 LTS（Web のビルドのみ）
- Docker（本番デプロイ）
- ストレージ: 数十 MB 程度（法令 XML / SQLite）

## 技術スタック

| レイヤ | 採用 |
|---|---|
| サーバー | Go 1.27 + 標準 `net/http` |
| フロント | Vite + React 19 + TypeScript |
| ルーティング | TanStack Router |
| 状態管理 | TanStack Query + Zustand |
| UI | Tailwind v4 |
| 永続化 | SQLite (`modernc.org/sqlite`) |
| XML | `encoding/xml` |
| デプロイ | Docker + docker compose |

## セットアップ

```bash
# 依存（Web のビルド用）
pnpm install

# 認証情報
cp .env.example .env
printf '%s' 'your-password' | (cd server && go run ./cmd/elaws hash-password)
# 出力されたハッシュを .env の ELAWS_PASSWORD_HASH に貼る
```

開発サーバー（Go=3000, Vite=5173）:

```bash
pnpm dev
```

Web は `http://localhost:5173`、API は `http://localhost:3000/api/v1` です。
Vite が `/api` を Go サーバーへプロキシします。

テスト:

```bash
pnpm test          # Go + Web unit
pnpm typecheck     # Go vet + Web tsc
pnpm --filter @elaws/web run test:e2e
```

## 認証

`.env` の `ELAWS_USERNAME` と `ELAWS_PASSWORD_HASH` で単一ユーザー認証します。
Web は HttpOnly Cookie、Android などのネイティブクライアントは Bearer トークンを使います。

```bash
# ログイン
curl -sS -X POST http://localhost:3000/api/v1/auth/login \
  -H 'content-type: application/json' \
  -d '{"username":"me","password":"..."}'

# 認証付きリクエスト
curl -sS http://localhost:3000/api/v1/laws \
  -H "Authorization: Bearer <token>"
```

詳細は [docs/api/android.md](docs/api/android.md) と
[docs/api/openapi.yaml](docs/api/openapi.yaml) を参照してください。

## デプロイ

```bash
# storage をコンテナの UID 65532 から書き込めるようにする
sudo chown -R 65532:65532 storage

docker compose -f docker/docker-compose.yml up -d --build
tailscale serve --bg --https=443 http://localhost:3000
```

GHCR の事前ビルド済みイメージを使う場合 (`main` 追従 / linux/amd64):

```bash
docker pull ghcr.io/nananek/elaws-viewer:main
docker run -d --restart unless-stopped \
  -p 127.0.0.1:3000:3000 \
  -v "$PWD/storage:/app/storage" \
  --env-file .env \
  ghcr.io/nananek/elaws-viewer:main
```

## 旧 Realm データの移行

以前の Node 実装は `storage/annotations.realm` にアノテーションを保存していました。
現在は SQLite (`storage/cache.db`) を使います。既存データは一度だけ JSON に書き出して
取り込めます。

```bash
cd realm-reader
npm install
node export-all.js ../storage/annotations.realm ../storage/annotations.json
cd ..
(cd server && go run ./cmd/elaws import-json ../storage/annotations.json)
```

法令本文のキャッシュと開いているタブは `storage/cache.db` にそのまま残るため、
再ダウンロードは不要です。Realm の継続的な相互運用は行いません。

## Android / F-Droid

Android アプリは `android/` にあります。Kotlin + Jetpack Compose で、Web と同じ配色・余白・文字組みを使っています。

本文はネイティブ `TextView` で描画し、Web と同じ任意範囲のハイライト・下線・暗記隠しに対応します。長押しの選択メニューからハイライト・ブックマーク・タグを追加でき、フォルダ整理、タグ名変更、複数法令のタブ、JSON エクスポート / インポート、手動バックアップも Web と共通の API を使います。

F-Droid リポジトリ:

```
https://nananek.github.io/elaws-viewer/fdroid/repo
```

![F-Droid リポジトリ登録用 QR](docs/fdroid-repo-qr.png)

F-Droid の「リポジトリ」画面で QR コードを読み取るか、上の URL を追加してください。
ビルド、署名、Pages へのデプロイ手順は [docs/fdroid.md](docs/fdroid.md) にあります。

開発用ビルド:

```bash
cd android
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

debug ビルドの接続先初期値は `http://10.0.2.2:3000`（エミュレータからホスト）です。
実機ではログイン画面で Tailscale 経由の HTTPS URL を入力します。

## キーボードショートカット

| キー | 動作 |
|---|---|
| `?` | 法令名検索 |
| `/` | 法令内テキスト検索 |
| `g 数字 Enter` | 第N条にジャンプ (例 `g 400 Enter`) |
| `g 数字 の 数字 Enter` | 枝条にジャンプ (例 `g 2 の 7 Enter` → 第2条の7) |
| `j / k` | 次/前の最小単位へフォーカス移動 |
| `f / b` | 1ページ送り / 戻し |
| `Esc` | 入力解除 / モーダルを閉じる |

## バックアップ

サーバー起動中、毎日 03:00 JST に `storage/backups/elaws-YYYYMMDD.db` を
`VACUUM INTO` で生成し、直近 14 日分を保持します。
手動実行は `curl -X POST http://localhost:3000/api/v1/backup`（認証必要）。

## ライセンス

MIT
