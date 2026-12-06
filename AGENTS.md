# elaws-viewer — 開発ガイドとデータ仕様

e-Gov 法令API v2 から日本の法令本文を取得し、ハイライト・下線・タグ・
ブックマーク・メモを SQLite で管理する個人用アプリ。Web / PWA と Android が
同じデータベースを使う。

## 作業ルール

変更前後に以下を実行する。

```bash
pnpm test
pnpm typecheck
pnpm --filter @elaws/web run test:e2e

cd android
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

守るべき前提:

- API の正式パスは `/api/v1`。`/api` も同じハンドラにマウントされる。
- `ParserVersion` は 3。本文ノードの形を変えたら値を上げ、キャッシュ済みの
  `laws_body` を XML から再パースさせる。
- 公式六法セットはサーバー側でも読み取り専用。構成は
  `shared/src/roppoSets.ts` の年度版を正とし、Web / Android の起動時に
  冪等投入する。六法は毎年4月に切り替える。
- 公式セットを開くときは、ダウンロード済みの古い版を優先せず、e-Gov の
  現行リビジョンを解決して開く。
- 改正履歴は e-Gov の `/law_revisions/{law_id_or_num}` を使う。`/laws` は
  現行リビジョンしか返さないため、過去版・未施行版の一覧には使わない。
- 公式セット項目の版バッジは、ダウンロード済みのうち最新の施行済み版を
  使う。開くときは e-Gov の現行リビジョンを解決する。
- 改正履歴は Web の条文ヘッダーの「改正履歴」、Android のその他メニュー
  から開く。取得済みの版は開き、未取得の版は取得して開く。
- 旧アンカー（`文main`、`文proviso`、`項N/頭`、`欄N/文M`、`本/` など）を
  現在のアンカーへ解決できる状態を保つ。
- 同一アンカーが別の条（別冊・附則など）に現れることがある。ハイライトと
  ジャンプは最初の出現を基準にする。
- `temporary=1` のダウンロードは本文だけキャッシュし、ライブラリへ登録しない。
- マイセレクト六法は `downloads` と `folders` から生成する。独立した
  ライブラリ画面は持たない。フォルダがグループ、ダウンロードが項目になる。
- 選択中の六法セットは Web / Android それぞれの端末に保存し、起動時に復元する。
- カスタムセットの項目は `lawId` にダウンロード済みのファイル名を保持し、
  同一タイトルの別リビジョンを並べられるようにする。
- セット項目は版を固定するか、`autoLatest` で e-Gov の現行版に追従させる。
  自動最新の項目はバッジを「自動最新」と表示する。
- セット項目の「開く」は長押しで改正履歴を開き、過去版・未施行版を選べる。
- `.env`、トークン、署名鍵、個人用メールアドレスはコミットしない。

## アーキテクチャ

- サーバー: Go 1.27、標準 `net/http`、`modernc.org/sqlite`。
- Web: Vite + React 19 + TanStack Router / Query / Zustand + Tailwind CSS。
- Android: Kotlin + Jetpack Compose + Material3。
- 配信: Go サーバーが `web/dist` を配信。認証は単一ユーザーで、Web は
  HttpOnly Cookie、ネイティブクライアントは Bearer トークンを使う。
- 旧 Node / Realm 実装は削除済み。`storage/annotations.realm` は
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
| `roppo_sets` | 六法セット |
| `roppo_set_groups` / `roppo_set_items` | セット内の科目グループ / 法令 |

バックアップは `storage/backups/elaws-YYYYMMDD.db`。毎日 03:00 JST に生成し、
直近 14 日分を保持する。

## データモデル

### `Selection` — ハイライト / 下線

| field | type | notes |
|---|---|---|
| `uuid` | string | UUID を URL-safe Base64 化（22文字） |
| `lawNo` | string | 例: `明治二十九年法律第八十九号` |
| `style` | int | 色と種別を表す唯一のフィールド |
| `row` | int | テキスト行番号 |
| `startIndexInRow` | int | 開始要素内の文字オフセット |
| `startAnchor` | string | 例: `条400/項1/文1`, `条555/頭` |
| `endAnchor` | string | 範囲終端アンカー |
| `startString` | string | 開始テキスト。範囲をまたぐ場合は選択全文 |
| `startStringOccurrenceIndex` | int | 同一文字列の何回目か |
| `endString` | string? | 範囲終端の文字列 |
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

`filepath` は親フォルダの絶対パス（`/` または `/{uuid}/.../`）。`path` は
自分自身の絶対パス（`filepath + uuid + "/"`）。法令は `filepath` にフォルダの
`path` を保存して所属を表す。

### `Tag` / `TagEntity`

`Tag`: `uuid`, `lawNo`, `anchor`, `tagNumber`, `isDeleted`

`TagEntity`: `tagNumber` (0..7), `order`, `title`, `colorType`, `isDeleted`

### `RoppoSet` / `RoppoGroup` / `RoppoItem`

- `RoppoSet`: `uuid`, `slug`, `name`, `builtin`, `readOnly`, `order`, `groups`
- `RoppoGroup`: `uuid`, `title`, `order`, `items`
- `RoppoItem`: `uuid`, `lawTitle`, `lawId?`, `order`

公式セットは `slug`（`shihou` / `yobi`）を持ち、`readOnly=true`。カスタムセットは
`slug=""`、`readOnly=false`。法令は複数のセットに所属できる。マイセレクト六法は
クライアントが `downloads` / `folders` から生成する特別なセットで、DB の
`roppo_sets` には保存しない。

公式セットの項目は `lawId` を持たず、開くときに現行リビジョンを解決する。
カスタムセットの項目は `lawId`（ダウンロード済みファイル名）を持ち、
同一法令の新旧リビジョンを別項目として保持できる。

API:

- `GET /api/v1/roppo-sets`
- `POST /api/v1/roppo-sets/ensure` — 公式セットの冪等投入
- `POST /api/v1/roppo-sets` — カスタムセット作成
- `PUT /api/v1/roppo-sets/{uuid}` — カスタムセット更新
- `DELETE /api/v1/roppo-sets/{uuid}` — カスタムセット削除

## `style` → 色マッピング

色番号は連番ではなく、アプリのバージョン追加順に飛び飛びになっている。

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

- マーカーはパステル、下線は原色／鮮やか。
- グレーマーカー (style=104) は暗記用の隠しオーバーレイで、通常マーカーとは
  別機能。非表示時は文字を透明にし、表示時は半透明の背景にする。
- スロット 11 はオレンジ・マーカーに使われたため、下線オレンジは 10、
  下線紫は 9、下線グレーは 12 と歯抜けになっている。

## アンカー記法

`startAnchor` / `endAnchor` は法令内位置の文字列キー。

現在のパーサ:

- `条N/頭` — 第N条の条文番号
- `条N/見出し` — 条文見出し
- `条N/項M/番号` — 項番号
- `条N/項M/文K` — 第N条第M項第K文
- `条N/項M/号K/番号` — 号番号
- `条N/項M/号K/文L` — 号の本文・欄
- `条N_M` — 第N条のM（枝条）
- `前0/項M/文K` — 前文
- `本/編N/...` は現行では `編N/...` を使う

旧データとの互換用に、以下を現行アンカーへ読み替える。

- `文main` → `文1`
- `文proviso` → 同項の末尾の文
- `項N/頭` → `項N/番号`、または項の範囲
- `号N/頭` → `号N/番号`
- `欄N/文M` → 号内の文M
- 先頭の `本/` を除去

例:

- `条400/項1/文1` — 民法400条1項1文（善管注意義務）
- `条899_2/項1` — 民法899条の2第1項
- `前0/項1/文` — 憲法前文1項（旧アンカー）

## 実装スコープ

- Web は六法セット、マイセレクト六法をライブラリとするファイルブラウザ、
  タブシート、法令名検索、条文ジャンプを備える。Android も同じ情報構成に追従する。
- 条文ジャンプは「条」「枝」「項」「号」で欄を選ぶ。`+` は「の」、`.` は
  次の項・号へ進む。
- 公式セットは六法の年度版（現在は令和8年）を表示し、4月の切り替えに備える。
- カスタムセットは法令ごとのリビジョンを持ち、現行最新 / 過去法のバッジを表示する。
- **旧 Realm の `PendingSyncTask`** — 読み書きしない。iCloud 同期は使わない。
- **`Selection.embeddedObject` / `attributedString`** — 作成時 null 固定。
  手描き図形 (style=13) は overlay 上にプレースホルダのみ。
- **Bookmark 作成 UI** — Web の選択メニューからは作成しない（API と Android の
  長押しメニューでは作成できる）。Web は既存ブックマークの閲覧用。
- **Tag 付与 UI** — Web は `TagEntity` の名前変更のみ。anchor へのタグ付与 API は
  揃っているが、Web UI には無い。
- **`Selection.notes` / `Bookmark.notes` 編集 UI** — API は対応済みだが、
  Web に編集画面は提供しない。

「実装してあるべきだが未着手」ではなく、仕様として割り切った機能群。

## 法令ファイル名

`DownloadedLaw.filename` は e-Gov 法令API の
`<law_id>_<施行日>_<改正法ID>` 形式。

例: `129AC0000000089_20260401_506AC0000000033`

- `129AC0000000089` = 民法（明治29年法律第89号）
- `20260401` = 2026年4月1日施行版

## ユーザー作成法令（e-Gov 非収録）

以前の Realm 実装では `lawNum` 先頭の 👤 で自作法令を判別していた。
現行 Go 実装は e-Gov 取得に一本化しており、`.lawxml` の直接取り込みは未実装。
必要になった場合は `server/internal/egov/parse.go` に生 `<Law>` ルートの分岐を追加する
（現行パーサは `<law_data_response>` と生 `<Law>` の両方を受け付けるが、
zlib 圧縮 `.lawxml` の展開は行わない）。

## デバッグ / 移行スクリプト

`realm-reader/` 配下に旧 Realm を読む Node.js スクリプト群が残っている。
ランタイムでは使わない。

- `realm-reader/export-all.js` — 旧 `annotations.realm` を
  `storage/annotations.json` に書き出す（一度きりの移行用）
- `realm-reader/probe.js` — スキーマ全出力
- `realm-reader/dump.js` — 全クラスのカウントと各 lawNo の style 分布
- `realm-reader/styles.js` — 全 style の出現数、blob 存在チェック

開くときは必ず `.realm` 拡張子の writable copy を作って読み込む
（Realm SDK の要件）。

```bash
cd realm-reader && node probe.js
```

## 配布と CI

- `main` へ push すると GitHub Actions が CI と Docker イメージを検証・ビルドする。
  Docker イメージは `ghcr.io/nananek/elaws-viewer`。F-Droid APK は手動実行または
  タグ push でビルドする。
- F-Droid APK は GitHub Pages の `fdroid/repo` に公開する。署名鍵は
  GitHub Actions secrets で扱い、リポジトリへコミットしない。
- Android の公式六法 JSON は `pnpm --filter @elaws/shared run export:roppo` で
  再生成し、CI で差分がないことを検査する。

## 注意点

- `attributedString` は実データではほぼ全件 null。色の復元は `style` 一本で行う。
- `row` の採番規則は外部アプリと完全一致を保証しにくいため、復元時は
  `startAnchor` + `startString` + `startStringOccurrenceIndex` を優先する。
- 本文検索は `law_sentences` に対する `LIKE`。日本語 2 文字クエリも扱える。
- 旧 `cache.db` の `laws_body.parser_version` が現行パーサと一致しない場合は
  XML から再パースする。
- 同一アンカーが別冊・附則などに複数存在する場合、ハイライトとジャンプは
  最初の出現を使う。範囲を全出現の union にしてはいけない。
