# elaws-viewer — 法令ビューア & データ仕様

e-Gov 法令API から日本の法令本文を取得し、ハイライト/下線/タグ/ブックマーク/メモを
SQLite で管理する個人用アプリ。本ドキュメントは内部仕様書として、データモデル・
anchor 記法・style 番号と色の対応表を定義する。

## アーキテクチャ

- サーバー: Go 1.27、標準 `net/http`、`modernc.org/sqlite`。
- Web: Vite + React 19。`web/dist` を Go サーバーが配信する。
- 認証: 単一ユーザー。`.env` の `ELAWS_USERNAME` / `ELAWS_PASSWORD_HASH`。
  Web は HttpOnly Cookie、ネイティブクライアントは Bearer トークン。
- API: `/api/v1` が正式パス。`/api` も同じハンドラにマウントされる。
- 旧 Node/Realm 実装は削除済み。`storage/annotations.realm` は
  `realm-reader/export-all.js` で一度だけ JSON に移行する。

## ストレージ

`storage/cache.db`（SQLite, WAL）に以下を保存する。

| テーブル | 内容 |
|---|---|
| `laws_meta` / `laws_xml` / `laws_body` | e-Gov 法令のメタ・XML・構造化本文 |
| `law_sentences` | 検索用の文単位インデックス |
| `user_tabs` | 開いているタブ（全置換） |
| `selections` | ハイライト / 下線 |
| `bookmarks` | ブックマーク |
| `tags` / `tag_entities` | タグ適用 / タグ定義 |
| `folders` / `downloads` | フォルダ / ダウンロード済法令 |

バックアップは `storage/backups/elaws-YYYYMMDD.db`。毎日 03:00 JST、直近 14 日分。

## データモデル

### `Selection` — ハイライト/下線本体
| field | type | notes |
|---|---|---|
| `uuid` | string | UUID を URL-safe Base64 化（22文字） |
| `lawNo` | string | 例: `明治二十九年法律第八十九号` |
| `style` | int | **色＋種別を表す唯一のフィールド**。下記参照 |
| `row` | int | テキスト行番号 |
| `startIndexInRow` | int | 行内開始オフセット |
| `startAnchor` | string | 例: `条400/項1/文1`, `条555/頭`, `前0/項1/文` |
| `endAnchor` | string | 範囲終端アンカー |
| `startString` | string | 開始テキスト |
| `startStringOccurrenceIndex` | int | 同一文字列の何回目か |
| `endString` | string? | 終端テキスト |
| `notes` | string? | メモ |
| `isDeleted` | bool | 論理削除フラグ |
| `createdAt`, `updatedAt` | string (ISO) | |

`embeddedObject` / `attributedString`（旧 Realm の手描き・リッチテキスト）は
現行 API では読み書きしない。`hasEmbeddedObject` / `hasAttributedString` だけ返す。

### `Bookmark`
`lawNo`, `filepath`, `anchor`, `row`, `title`, `notes`, `order`, `isDeleted`,
`createdAt`, `updatedAt`

### `DownloadedLaw`
`lawNum`, `lawTitle`, `lawEdition`, `filename`（e-Gov の law_id）,
`mishikoLawNum`, `addedDate`, `filepath`, `order`, `title`, `isDeleted`

### `Folder`
`uuid`, `title`, `parentUuid`, `order`, `path`, `filepath`, `createdAt`, `updatedAt`

`filepath` は親フォルダの絶対パス（`/` または `/{uuid}/.../`）。
`path` は自分自身の絶対パス（`filepath + uuid + "/"`）。法令は `filepath` に
フォルダの `path` を保存して所属を表す。

### `Tag` / `TagEntity`
`Tag`: `uuid`, `lawNo`, `anchor`, `tagNumber`, `isDeleted`
`TagEntity`: `tagNumber` (0..7), `order`, `title`, `colorType`, `isDeleted`

## **`style` → 色マッピング**

色番号は連番ではなくアプリのバージョン追加順に飛び飛び。

| style | 種別 | 色 | hex (近似) |
|---:|---|---|---|
| 0 | マーカー | 黄 | `#f5ea84` |
| 1 | マーカー | 緑 | `#cded83` |
| 2 | マーカー | 青 | `#b5d3eb` |
| 3 | マーカー | 赤 | `#eaadbc` |
| 4 | マーカー | 紫 | `#cdb0e9` |
| 11 | マーカー | オレンジ | `#efc07b` |
| 104 | マーカー | グレー（暗記隠し用） | `#b4b2af` |
| 5 | 下線 | 赤 | `#c34235` |
| 6 | 下線 | 青 | `#2036b9` |
| 7 | 下線 | 緑 | `#71954e` |
| 8 | 下線 | 黄 | `#e1cd6e` |
| 9 | 下線 | 紫 | `#c761d1` |
| 10 | 下線 | オレンジ | `#d79553` |
| 12 | 下線 | グレー | `#e6e6db` |
| 13 | 特殊 | 手描き図形（現行 UI では非表示） | — |

### 設計上の特徴
- マーカーはパステル、下線は原色／鮮やか。
- グレーマーカー (style=104) は**暗記用の隠しオーバーレイ**で、通常マーカーとは別機能。
- スロット 11 はオレンジ・マーカーに使われたため、下線オレンジは 10、
  下線紫は 9、下線グレーは 12 と歯抜けになっている。

## アンカー記法

`startAnchor` / `endAnchor` は法令内位置の文字列キー。

- `条N/頭` — 第N条の冒頭（条文番号自体）
- `条N/項M/文K` — 第N条第M項第K文
- `条N_M` — 第N条のM（枝条）
- `前0/項M/文K` — 前文（憲法など）

例:
- `条400/項1/文1` — 民法400条1項1文（善管注意義務）
- `条576/頭` — 会社法576条の見出し
- `前0/項1/文` — 憲法前文1項

## 実装スコープ

- **旧 Realm の `PendingSyncTask`** — 読み書きしない。iCloud 同期は使わない。
- **`Selection.embeddedObject` / `attributedString`** — 作成時 null 固定。
  手描き図形 (style=13) は overlay 上にプレースホルダのみ。
- **Bookmark 作成 UI** — API は実装済み。Web UI からは呼ばない
  （既存ブックマークの閲覧用）。
- **Tag 付与 UI** — `TagEntity` の名前変更のみ。anchor へのタグ付与 API は
  揃っているが Web UI には無い。
- **`Selection.notes` / `Bookmark.notes` 編集 UI** — API は対応済みだが
  Web に編集画面は提供しない。

「実装してあるべきだが未着手」ではなく**仕様として割り切った機能群**。

## 法令ファイル名 (`DownloadedLaw.filename`)

e-Gov 法令API の `<law_id>_<施行日>_<改正法ID>` 形式。
例: `129AC0000000089_20260401_506AC0000000033`
- `129AC0000000089` = 民法 (明治29年法律第89号)
- `20260401` = 2026年4月1日施行版

## ユーザー作成法令 (e-Gov 非収録法令)

以前の Realm 実装では `lawNum` 先頭の 👤 で自作法令を判別していた。
現行 Go 実装は e-Gov 取得に一本化しており、`.lawxml` の直接取り込みは未実装。
必要になった場合は `internal/egov/parse.go` に生 `<Law>` ルートの分岐を追加する
（現行パーサは `<law_data_response>` と生 `<Law>` の両方を受け付けるが、
zlib 圧縮 `.lawxml` の展開は行わない）。

## デバッグ / 移行スクリプト

`realm-reader/` 配下に旧 Realm を読む Node.js スクリプト群が残っている。
ランタイムでは使わない。

- `realm-reader/export-all.js` — 旧 `annotations.realm` を
  `storage/annotations.json` に書き出す（一度きりの移行用）。
- `realm-reader/probe.js` — スキーマ全出力
- `realm-reader/dump.js` — 全クラスのカウントと各 lawNo の style 分布
- `realm-reader/styles.js` — 全 style の出現数、blob 存在チェック

開く時は **必ず `.realm` 拡張子の writable copy を作って読み込む**
（Realm SDK の要件）。

### 起動
```bash
cd realm-reader && node probe.js
```

## 注意点

- `attributedString` は実データではほぼ全件 null。色の復元は `style` 一本で行う。
- `row` の採番規則は外部アプリと完全一致を保証しにくいため、復元時は
  `startAnchor + startString + startStringOccurrenceIndex` を優先的に使う。
- 本文検索は `law_sentences` に対する `LIKE`。日本語 2 文字クエリも扱える。
- 旧 `cache.db` の `laws_body.parser_version` が現行パーサと一致しない場合は
  XML から再パースする。
