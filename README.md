# elaws-viewer

e-Gov 法令API v2 の法令本文を取得し、条文の閲覧と注釈を管理する個人用ビューアです。
Web / PWA と Android で同じ SQLite データを使います。Tailscale 内の LAN に置いて、
PC・スマートフォンから常時利用する構成を想定しています。

## 主な機能

- 司法試験六法・予備試験六法・マイセレクト六法・自作セットの切り替え
  - 公式セットは六法の年度版（令和8年）に合わせ、法令は現行最新を開く
  - 選択中のセットを端末に保存し、次回起動時に復元
- マイセレクト六法をライブラリとして使うファイルブラウザ
  - 科目グループ、フォルダ、パンくず、リスト / グリッド表示
  - フォルダの作成・改名・削除、法令の移動・削除
  - 同一法令の複数リビジョンを保持し、現行最新 / 過去法を表示
- e-Gov マークアップに沿った六法組版
- マーカー、下線、暗記隠し、ブックマーク、タグ、メモ
- 条文番号ジャンプ（条・枝・項・号 / PC テンキー対応）
- 改正履歴（現行・過去・未施行）から版を選んで追加・閲覧
- セット項目の長押しで版を選択、自動最新（e-Gov 現行版）にも設定
- 法令内検索、横断全文検索、法令名検索
- 現在の六法セットを中心にしたタブ一覧と一時タブ
- 最後に開いた法令をホームから再開
- PWA、Android アプリ、自前 F-Droid リポジトリ
- JSON エクスポート / インポート、自動バックアップ

## 構成

| ディレクトリ | 内容 |
|---|---|
| `server/` | Go 1.27 の HTTP サーバーと SQLite 永続化 |
| `web/` | Vite + React 19 の Web / PWA |
| `shared/` | Web と生成スクリプトで共有する型・六法リスト・組版定義 |
| `android/` | Kotlin + Jetpack Compose の Android クライアント |
| `docker/` | Dockerfile と compose の雛形 |
| `docs/` | API 仕様、設計判断、F-Droid 手順 |
| `realm-reader/` | 旧 Realm データの一度きりの移行用スクリプト |

技術スタックは Go + `net/http`、SQLite (`modernc.org/sqlite`)、
Vite + React 19 + TanStack Router / Query / Zustand、Tailwind CSS です。

## 必要なもの

- Go 1.27
- Node.js 22 LTS と pnpm 11
- Docker（デプロイする場合）
- Android SDK 35 と JDK 17（Android をビルドする場合）

## セットアップ

```bash
pnpm install

# pnpm dev は server/ で Go を起動するため、server/.env を読みます。
cp .env.example server/.env

# パスワードハッシュを生成して server/.env に設定
printf '%s' 'your-password' | (cd server && go run ./cmd/elaws hash-password)
```

`server/.env` の `ELAWS_DATA_DIR` / `ELAWS_WEB_DIR` は、実行するディレクトリ
から見た相対パスです。リポジトリ直下の `storage/` を使う場合は
`ELAWS_DATA_DIR=../storage`、`ELAWS_WEB_DIR=../web/dist` にします。
Docker では `--env-file` または compose の `env_file` で別の `.env` を渡します。

開発サーバーを起動します。

```bash
pnpm dev
```

- Web: `http://localhost:5173`
- API: `http://localhost:3000/api/v1`

Vite が `/api` を Go サーバーへプロキシします。本番では Go サーバーが
`web/dist` を配信します。

## テスト

```bash
pnpm test
pnpm typecheck
pnpm --filter @elaws/web run test:e2e

cd android
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

公式六法リストの Android アセットは `shared/src/roppoSets.ts` から生成します。
変更した場合は次を実行し、生成物もコミットしてください。CI で差分を検査します。

```bash
pnpm --filter @elaws/shared run export:roppo
```

## ログインと API

`.env` の `ELAWS_USERNAME` と `ELAWS_PASSWORD_HASH` で単一ユーザー認証します。
Web は HttpOnly Cookie、Android などのネイティブクライアントは Bearer トークンを
使います。

```bash
curl -sS -X POST http://localhost:3000/api/v1/auth/login \
  -H 'content-type: application/json' \
  -d '{"username":"me","password":"..."}'

curl -sS http://localhost:3000/api/v1/laws \
  -H "Authorization: Bearer <token>"
```

API の詳細は [docs/api/openapi.yaml](docs/api/openapi.yaml) と
[docs/api/android.md](docs/api/android.md) を参照してください。

## MCP

`/mcp` に MCP (Model Context Protocol) の Streamable HTTP エンドポイントを用意しています。
`Authorization: Bearer <token>` で認証します。トークンは Web の「設定」→
「API トークン / MCP」で作成・削除できます。生のトークンは作成時に一度だけ表示されます。

```json
POST /mcp
Content-Type: application/json
Authorization: Bearer elaws_pat_...

{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25","capabilities":{},"clientInfo":{"name":"example","version":"1"}}}
```

利用できるツールは、法令一覧・法令名検索・改正履歴・法令取得・本文取得
（アンカー指定可）・法令内検索・横断検索、ハイライト / ブックマーク / タグの
参照、フォルダ・六法セット・タブ一覧です。ハイライト・ブックマーク・タグは
参照のみで、更新はできません。POST の JSON-RPC 応答は
`application/json` で返し、通知のみの POST は `202 Accepted` を返します。
GET による SSE ストリームは提供していません（`405`）。

## デプロイ

GitHub Actions で `ghcr.io/nananek/elaws-viewer` のイメージをビルドします。
`main` へ push すると `latest` と `main`、`v*` タグではバージョンタグが付きます。

```bash
sudo mkdir -p /srv/elaws/storage
sudo chown -R 65532:65532 /srv/elaws/storage

# /srv/elaws/.env を用意してから
docker pull ghcr.io/nananek/elaws-viewer:latest
docker rm -f elaws-viewer 2>/dev/null || true
docker run -d --name elaws-viewer --restart unless-stopped \
  -p 127.0.0.1:3000:3000 \
  -v /srv/elaws/storage:/app/storage \
  --env-file /srv/elaws/.env \
  ghcr.io/nananek/elaws-viewer:latest
```

`docker/docker-compose.yml` は compose 用の雛形です。配置先に合わせて
`env_file` と `volumes` のパスを調整してください。

Tailscale で公開する場合は、ホスト側で `tailscale serve` を設定するか、
compose の tailscale sidecar と同じ network namespace で動かします。
ヘルスチェックは `http://127.0.0.1:3000/api/health` です。

## Android / F-Droid

Android アプリは `android/` にあります。Web と同じ六法セット、ファイルブラウザ、
タブシート、ハイライト、条文ジャンプを使えます。

F-Droid リポジトリ:

```
https://nananek.github.io/elaws-viewer/fdroid/repo
```

![F-Droid リポジトリ登録用 QR](docs/fdroid-repo-qr.png)

F-Droid の「リポジトリ」画面で QR コードを読み取るか、上の URL を追加してください。
ビルド、署名、Pages へのデプロイは [docs/fdroid.md](docs/fdroid.md) を参照してください。

debug ビルドの接続先初期値は `http://10.0.2.2:3000`（エミュレータからホスト）です。
実機ではログイン画面で Tailscale 経由の HTTPS URL を入力します。

## キーボードショートカット

| キー | 動作 |
|---|---|
| `g /` | ショートカットヘルプを開く / 閉じる |
| `?` | 法令名検索を開く |
| `/` | 表示中の法令をテキスト検索 |
| `=` | 条文番号ジャンプを開く |
| `0–9` | ジャンプの数字入力 |
| `+` | 条の枝番（の）へ |
| `.` | 次の欄（項・号）へ |
| `Enter` | ジャンプ / 検索の決定 |
| `j / k` | 次 / 前の最小単位へフォーカス移動 |
| `f / b` | 1ページ送り / 戻し |
| `Esc` | モーダルや入力欄を閉じる |

## データとバックアップ

- データベース: `storage/cache.db`（SQLite, WAL）
- 自動バックアップ: 毎日 03:00 JST に `storage/backups/elaws-YYYYMMDD.db` を生成し、
  直近 14 日分を保持
- 手動バックアップ: `POST /api/v1/backup`（認証が必要）

法令本文、タブ、六法セット、注釈はすべて同じデータベースに入ります。

## 旧 Realm データ

以前の Node 実装は `storage/annotations.realm` に注釈を保存していました。
現在は SQLite を使います。移行は一度だけ行います。

```bash
cd realm-reader
npm install
node export-all.js ../storage/annotations.realm ../storage/annotations.json
cd ..
(cd server && go run ./cmd/elaws import-json ../storage/annotations.json)
```

Realm との継続的な相互運用は行いません。

## ライセンス

MIT
