# Android 向け API ガイド

Base URL: `https://<your-host>/api/v1`

`/api` も同じハンドラにマウントされていますが、Android アプリは **`/api/v1`** を使ってください。
バージョンはレスポンスヘッダ `X-API-Version: 1` でも確認できます。

## 認証

単一ユーザーです。`.env` の `ELAWS_USERNAME` / `ELAWS_PASSWORD_HASH` で認証します。

### ログイン

```http
POST /api/v1/auth/login
Content-Type: application/json

{ "username": "me", "password": "..." }
```

成功時:

```json
{
  "token": "<opaque signed token>",
  "tokenType": "Bearer",
  "expiresAt": "2027-01-03T12:00:00Z",
  "user": { "username": "me" }
}
```

以降は次のどちらかで認証します。

```http
Authorization: Bearer <token>
```

または、Web と同じ HttpOnly Cookie (`elaws_session`)。Android では Bearer を推奨します。

- トークンは HMAC-SHA256 署名付きで、サーバー再起動後も `.env` の設定が同じなら有効です。
- `POST /api/v1/auth/logout` でサーバー側の失効リストに追加されます。
- `GET /api/v1/auth/me` で現在のユーザーを確認できます。

### レート制限

ログイン失敗が同一 IP で 5 回を超えると 5 分間ロックされます。
`429` と `Retry-After` ヘッダを処理してください。

## エラー形式

```json
{ "error": "human readable message", "code": "invalid_credentials" }
```

| status | 意味 |
|---:|---|
| 400 | リクエスト不正 |
| 401 | 未認証 / トークン期限切れ |
| 404 | 対象なし |
| 429 | ログイン試行過多 |
| 500 | サーバー内部エラー |
| 502 | e-Gov API エラー |

## エンドポイント

### ヘルス / バージョン（認証不要）

| method | path | response |
|---|---|---|
| GET | `/health` | `{ok, service, version, time}` |
| GET | `/version` | `{version}` |

### 法令

| method | path | 説明 |
|---|---|---|
| GET | `/laws` | ダウンロード済み法令一覧 `{count, laws}` |
| GET | `/laws/search?q=&limit=30` | e-Gov 法令名検索 |
| GET | `/law-revisions/{lawNumOrId}` | 改正版一覧 |
| POST | `/laws/{lawId}/download?revisionId=` | e-Gov から取得・保存 |
| GET | `/laws/{lawId}/body` | 構造化本文（`nodeCount` 付き） |
| GET | `/laws/{lawId}/meta` | メタデータ |
| DELETE | `/laws/{lawId}` | 一覧から論理削除 |

`GET /laws/{lawId}/body` の `nodes` は次の形です。

```json
{
  "lawId": "129AC0000000089_20260401_506AC0000000033",
  "lawNum": "明治二十九年法律第八十九号",
  "lawTitle": "民法",
  "enforcementDate": "2026-04-01",
  "nodeCount": 1234,
  "nodes": [
    {
      "anchor": "条400",
      "row": 1,
      "kind": "article",
      "text": "",
      "children": [
        { "anchor": "条400/項1/文1", "row": 3, "kind": "sentence", "text": "..." }
      ]
    }
  ]
}
```

`kind` は `lawTitle`, `enactStatement`, `preamble`, `part`, `chapter`,
`section`, `subsection`, `division`, `article`, `articleCaption`,
`articleTitle`, `paragraph`, `paragraphNum`, `paragraphSentence`, `item`,
`itemTitle`, `itemSentence`, `sentence`, `text` のいずれかです。
`anchor` は `条400/項1/文1` のような安定キーで、ハイライト位置に使います。

### ハイライト（SelectionObject）

| method | path | 説明 |
|---|---|---|
| GET | `/laws/{lawId}/selections` | 法令内のハイライト `{lawNum, count, selections}` |
| POST | `/selections` | 作成 → `201 {uuid}` |
| PATCH | `/selections/{uuid}` | `{notes?, style?}` を更新 |
| DELETE | `/selections/{uuid}` | 論理削除 |

作成例:

```json
{
  "lawNo": "明治二十九年法律第八十九号",
  "style": 0,
  "row": 12,
  "startIndexInRow": 4,
  "startAnchor": "条400/項1/文1",
  "endAnchor": "条400/項1/文1",
  "startString": "善管注意義務",
  "startStringOccurrenceIndex": 0,
  "endString": null,
  "notes": null
}
```

`style` の色マッピングは [`AGENTS.md`](../../AGENTS.md) の表と同じです。

### ブックマーク

| method | path | 説明 |
|---|---|---|
| GET | `/bookmarks?lawNo=` | 一覧 |
| POST | `/bookmarks` | `{lawNo, anchor, title, row?, notes?, filepath?, order?}` |
| DELETE | `/bookmarks/{uuid}` | 論理削除 |

### タグ

| method | path | 説明 |
|---|---|---|
| GET | `/tags?lawNo=` | `{tagEntities, tags?}` |
| PATCH | `/tags/{tagNumber}` | `{title}` |
| POST | `/tags/applications` | `{lawNo, anchor, tagNumber}` |
| DELETE | `/tags/applications/{uuid}` | 論理削除 |

### フォルダ

| method | path | 説明 |
|---|---|---|
| GET | `/folders` | `{count, folders}` |
| POST | `/folders` | `{title, parentUuid?, order?}` |
| PATCH | `/folders/{uuid}` | `{title}` |
| DELETE | `/folders/{uuid}` | 論理削除 |
| PATCH | `/laws/{filename}/parent` | `{path}` で法令を移動 |

### 開いているタブ

| method | path | 説明 |
|---|---|---|
| GET | `/tabs` | `{tabs: [{lawId, title}]}` |
| PUT | `/tabs` | 全置換 `{tabs: [...]}`。重複 lawId は 400 |

### 検索

| method | path | 説明 |
|---|---|---|
| GET | `/search/global?q=&limit=50` | 全ダウンロード法令の横断検索 |
| GET | `/search/in-law/{lawId}?q=&limit=50` | 法令内検索 |

2 文字以上のクエリを受け付けます。レスポンスの `snippet` は `<mark>` を含む HTML です。
Android では `Html.fromHtml` などで描画してください。

### エクスポート / インポート

| method | path | 説明 |
|---|---|---|
| GET | `/export` | JSON バンドルをダウンロード |
| POST | `/import` | JSON バンドルをマージ |
| POST | `/backup` | SQLite スナップショットを即時作成 |

### 変更フィード (SSE)

```http
GET /api/v1/events
Accept: text/event-stream
Authorization: Bearer <token>
```

`EventSource` は独自ヘッダを付けられないため、その場合は
`/api/v1/events?token=<token>` を使えます。OkHttp の SSE など
ヘッダを設定できるクライアントでは `Authorization` を使ってください。

イベント:

```text
event: change
data: {"resource":"tabs","tabs":[{"lawId":"...","title":"民法"}]}

event: change
data: {"resource":"selections","lawNo":"明治二十九年法律第八十九号","clientId":null}
```

- `tabs`: 全タブ一覧。そのまま適用できます。
- `selections` / `bookmarks` / `tags` / `folders`: 再取得のトリガー。
- `clientId` が自分の `X-Client-Id` と一致する場合は自分の変更のエコーなので無視できます。

## Android 実装の推奨フロー

1. `POST /auth/login` でトークンを取得し、EncryptedSharedPreferences などに保存。
2. `GET /laws` で一覧、`GET /laws/{lawId}/body` で本文を取得してローカル DB にキャッシュ。
3. `GET /laws/{lawId}/selections` でハイライトを取得。
4. 変更は `X-Client-Id` を付けて POST/PATCH/DELETE。
5. `GET /events` を購読し、`tabs` は即時反映、それ以外は再取得。
6. 401 を受けたらログイン画面へ戻す。

## curl 例

```bash
BASE=https://your-host
TOKEN=$(curl -sS -X POST "$BASE/api/v1/auth/login" \
  -H 'content-type: application/json' \
  -d '{"username":"me","password":"..."}' | jq -r .token)

curl -sS "$BASE/api/v1/laws" -H "Authorization: Bearer $TOKEN"

curl -sS "$BASE/api/v1/laws/129AC0000000089_20260401_506AC0000000033/body" \
  -H "Authorization: Bearer $TOKEN"
```

## 注意

- `X-Client-Id` は端末ごとにランダムな UUID を一度生成して使い回してください。
- 本文は大きいので、`/body` は端末側でキャッシュし、`/meta` で更新有無を確認する運用が向いています。
- 現行の e-Gov 法令 ID は `<law_id>_<施行日>_<改正法ID>` 形式です。
