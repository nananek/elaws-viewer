package store

import (
	"crypto/rand"
	"database/sql"
	"encoding/base64"
	"fmt"
	"os"
	"path/filepath"
	"time"

	_ "modernc.org/sqlite"
)

type Store struct {
	db   *sql.DB
	path string
}

func Open(path string) (*Store, error) {
	if dir := filepath.Dir(path); dir != "" && dir != "." {
		if err := os.MkdirAll(dir, 0o755); err != nil {
			return nil, err
		}
	}
	db, err := sql.Open("sqlite", path)
	if err != nil {
		return nil, err
	}
	db.SetMaxOpenConns(1)
	db.SetMaxIdleConns(1)
	s := &Store{db: db, path: path}
	if err := s.configure(); err != nil {
		_ = db.Close()
		return nil, err
	}
	if err := s.migrate(); err != nil {
		_ = db.Close()
		return nil, err
	}
	return s, nil
}

func (s *Store) Close() error { return s.db.Close() }
func (s *Store) DB() *sql.DB  { return s.db }
func (s *Store) Path() string { return s.path }

func (s *Store) configure() error {
	stmts := []string{
		`PRAGMA journal_mode = WAL`,
		`PRAGMA synchronous = NORMAL`,
		`PRAGMA foreign_keys = ON`,
		`PRAGMA busy_timeout = 5000`,
	}
	for _, stmt := range stmts {
		if _, err := s.db.Exec(stmt); err != nil {
			return fmt.Errorf("%s: %w", stmt, err)
		}
	}
	return nil
}

func (s *Store) migrate() error {
	if _, err := s.db.Exec(`
		CREATE TABLE IF NOT EXISTS schema_version (version INTEGER PRIMARY KEY);
		CREATE TABLE IF NOT EXISTS laws_meta (
			law_id TEXT PRIMARY KEY,
			law_num TEXT NOT NULL,
			law_title TEXT NOT NULL,
			law_type TEXT,
			enforcement_date TEXT,
			fetched_at TEXT NOT NULL,
			etag TEXT
		);
		CREATE TABLE IF NOT EXISTS laws_xml (
			law_id TEXT PRIMARY KEY,
			xml BLOB NOT NULL,
			size INTEGER NOT NULL,
			FOREIGN KEY (law_id) REFERENCES laws_meta(law_id) ON DELETE CASCADE
		);
		CREATE TABLE IF NOT EXISTS laws_body (
			law_id TEXT PRIMARY KEY,
			body_json TEXT NOT NULL,
			parser_version INTEGER NOT NULL DEFAULT 0,
			FOREIGN KEY (law_id) REFERENCES laws_meta(law_id) ON DELETE CASCADE
		);
		CREATE TABLE IF NOT EXISTS xml_anchor_index (
			law_id TEXT NOT NULL,
			anchor TEXT NOT NULL,
			row INTEGER NOT NULL,
			char_offset INTEGER NOT NULL,
			text TEXT,
			PRIMARY KEY (law_id, anchor),
			FOREIGN KEY (law_id) REFERENCES laws_meta(law_id) ON DELETE CASCADE
		);
		CREATE TABLE IF NOT EXISTS user_tabs (
			law_id TEXT PRIMARY KEY,
			title TEXT NOT NULL,
			order_index INTEGER NOT NULL,
			updated_at TEXT NOT NULL
		);
		CREATE INDEX IF NOT EXISTS idx_user_tabs_order ON user_tabs(order_index);
	`); err != nil {
		return err
	}

	// The Node-era v1 schema lacked parser_version. Add it when opening an
	// old cache.db so the body cache keeps working.
	if ok, err := s.hasColumn("laws_body", "parser_version"); err != nil {
		return err
	} else if !ok {
		if _, err := s.db.Exec(`ALTER TABLE laws_body ADD COLUMN parser_version INTEGER NOT NULL DEFAULT 0`); err != nil {
			return err
		}
	}

	if _, err := s.db.Exec(`
		CREATE TABLE IF NOT EXISTS selections (
			uuid TEXT PRIMARY KEY,
			law_no TEXT NOT NULL,
			style INTEGER NOT NULL,
			notes TEXT,
			row INTEGER NOT NULL,
			start_index_in_row INTEGER NOT NULL,
			start_anchor TEXT NOT NULL,
			start_string TEXT NOT NULL,
			start_string_occurrence_index INTEGER NOT NULL,
			end_anchor TEXT NOT NULL,
			end_string TEXT,
			embedded_object_text_rep TEXT,
			embedded_object BLOB,
			attributed_string BLOB,
			is_deleted INTEGER NOT NULL DEFAULT 0,
			created_at TEXT NOT NULL,
			updated_at TEXT NOT NULL
		);
		CREATE INDEX IF NOT EXISTS idx_selections_law ON selections(law_no, is_deleted, row, start_index_in_row);
		CREATE INDEX IF NOT EXISTS idx_selections_anchor ON selections(law_no, start_anchor, row, is_deleted);

		CREATE TABLE IF NOT EXISTS bookmarks (
			uuid TEXT PRIMARY KEY,
			law_no TEXT NOT NULL,
			filepath TEXT NOT NULL DEFAULT '/',
			anchor TEXT NOT NULL,
			row INTEGER NOT NULL DEFAULT 0,
			title TEXT NOT NULL,
			notes TEXT,
			order_index INTEGER NOT NULL DEFAULT 50,
			is_deleted INTEGER NOT NULL DEFAULT 0,
			created_at TEXT NOT NULL,
			updated_at TEXT NOT NULL
		);
		CREATE INDEX IF NOT EXISTS idx_bookmarks_law ON bookmarks(law_no, is_deleted, order_index, row);

		CREATE TABLE IF NOT EXISTS folders (
			uuid TEXT PRIMARY KEY,
			filepath TEXT NOT NULL DEFAULT '/',
			title TEXT NOT NULL,
			order_index INTEGER NOT NULL DEFAULT 50,
			is_deleted INTEGER NOT NULL DEFAULT 0,
			created_at TEXT NOT NULL,
			updated_at TEXT NOT NULL
		);

		CREATE TABLE IF NOT EXISTS downloads (
			uuid TEXT PRIMARY KEY,
			filepath TEXT NOT NULL DEFAULT '/',
			order_index INTEGER NOT NULL DEFAULT 50,
			title TEXT NOT NULL DEFAULT '',
			law_title TEXT NOT NULL,
			law_num TEXT NOT NULL,
			law_edition TEXT NOT NULL DEFAULT '',
			mishiko_law_num TEXT NOT NULL DEFAULT '',
			added_date TEXT,
			filename TEXT NOT NULL,
			auto_latest INTEGER NOT NULL DEFAULT 0,
			is_deleted INTEGER NOT NULL DEFAULT 0,
			created_at TEXT NOT NULL,
			updated_at TEXT NOT NULL
		);
		CREATE UNIQUE INDEX IF NOT EXISTS idx_downloads_filename ON downloads(filename);
		CREATE INDEX IF NOT EXISTS idx_downloads_law_num ON downloads(law_num);

		CREATE TABLE IF NOT EXISTS tag_entities (
			tag_number INTEGER PRIMARY KEY,
			order_index INTEGER NOT NULL,
			title TEXT NOT NULL,
			color_type INTEGER NOT NULL,
			is_deleted INTEGER NOT NULL DEFAULT 0
		);

		CREATE TABLE IF NOT EXISTS tags (
			uuid TEXT PRIMARY KEY,
			law_no TEXT NOT NULL,
			anchor TEXT NOT NULL,
			tag_number INTEGER NOT NULL,
			is_deleted INTEGER NOT NULL DEFAULT 0
		);
		CREATE INDEX IF NOT EXISTS idx_tags_law ON tags(law_no, is_deleted);

		CREATE TABLE IF NOT EXISTS law_sentences (
			id INTEGER PRIMARY KEY AUTOINCREMENT,
			law_id TEXT NOT NULL,
			anchor TEXT NOT NULL,
			row INTEGER NOT NULL,
			title TEXT NOT NULL DEFAULT '',
			body TEXT NOT NULL,
			UNIQUE(law_id, anchor)
		);
		CREATE INDEX IF NOT EXISTS idx_law_sentences_law ON law_sentences(law_id);
		CREATE INDEX IF NOT EXISTS idx_law_sentences_body ON law_sentences(body);

		INSERT OR IGNORE INTO schema_version(version) VALUES (4);
		DELETE FROM schema_version WHERE version <> 4;
	`); err != nil {
		return err
	}

	// 六法セット: named reading lists independent of the downloaded-law
	// folders. Built-in sets are seeded by the client from the official
	// Ministry of Justice lists and are read-only.
	if _, err := s.db.Exec(`
		CREATE TABLE IF NOT EXISTS roppo_sets (
			uuid TEXT PRIMARY KEY,
			slug TEXT NOT NULL DEFAULT '',
			name TEXT NOT NULL,
			builtin INTEGER NOT NULL DEFAULT 0,
			read_only INTEGER NOT NULL DEFAULT 0,
			order_index INTEGER NOT NULL DEFAULT 0,
			created_at TEXT NOT NULL,
			updated_at TEXT NOT NULL
		);
		CREATE UNIQUE INDEX IF NOT EXISTS idx_roppo_sets_slug
			ON roppo_sets(slug) WHERE slug <> '';
		CREATE TABLE IF NOT EXISTS roppo_set_groups (
			uuid TEXT PRIMARY KEY,
			set_uuid TEXT NOT NULL,
			title TEXT NOT NULL,
			order_index INTEGER NOT NULL DEFAULT 0,
			created_at TEXT NOT NULL,
			updated_at TEXT NOT NULL,
			FOREIGN KEY (set_uuid) REFERENCES roppo_sets(uuid) ON DELETE CASCADE
		);
		CREATE INDEX IF NOT EXISTS idx_roppo_groups_set ON roppo_set_groups(set_uuid, order_index);
		CREATE TABLE IF NOT EXISTS roppo_set_items (
			uuid TEXT PRIMARY KEY,
			set_uuid TEXT NOT NULL,
			group_uuid TEXT NOT NULL,
			law_title TEXT NOT NULL,
			law_id TEXT,
			order_index INTEGER NOT NULL DEFAULT 0,
			created_at TEXT NOT NULL,
			updated_at TEXT NOT NULL,
			FOREIGN KEY (set_uuid) REFERENCES roppo_sets(uuid) ON DELETE CASCADE,
			FOREIGN KEY (group_uuid) REFERENCES roppo_set_groups(uuid) ON DELETE CASCADE
		);
		CREATE INDEX IF NOT EXISTS idx_roppo_items_group ON roppo_set_items(group_uuid, order_index);
		CREATE INDEX IF NOT EXISTS idx_roppo_items_set ON roppo_set_items(set_uuid);
	`); err != nil {
		return err
	}

	if ok, err := s.hasColumn("roppo_set_items", "auto_latest"); err != nil {
		return err
	} else if !ok {
		if _, err := s.db.Exec(`ALTER TABLE roppo_set_items ADD COLUMN auto_latest INTEGER NOT NULL DEFAULT 0`); err != nil {
			return err
		}
	}
	// Built-in sets always follow e-Gov's current revision. Keep existing rows
	// consistent even before the next client-side ensure call.
	if _, err := s.db.Exec(`
		UPDATE roppo_set_items SET auto_latest = 1
		WHERE set_uuid IN (SELECT uuid FROM roppo_sets WHERE read_only = 1)`); err != nil {
		return err
	}

	// The library started as pinned downloads. On the first deploy that adds
	// this column, switch the existing library rows to auto-latest. Downloads
	// added later keep the default (pinned) until the user switches them.
	if ok, err := s.hasColumn("downloads", "auto_latest"); err != nil {
		return err
	} else if !ok {
		if _, err := s.db.Exec(`ALTER TABLE downloads ADD COLUMN auto_latest INTEGER NOT NULL DEFAULT 0`); err != nil {
			return err
		}
		if _, err := s.db.Exec(`UPDATE downloads SET auto_latest = 1`); err != nil {
			return err
		}
	}

	// Default tag slots. Titles are user-editable from the タグ page.
	for i := 0; i < 8; i++ {
		if _, err := s.db.Exec(
			`INSERT OR IGNORE INTO tag_entities(tag_number, order_index, title, color_type, is_deleted)
			 VALUES (?, ?, ?, ?, 0)`,
			i, i, fmt.Sprintf("タグ%d", i+1), i,
		); err != nil {
			return err
		}
	}

	// Long-lived API tokens used by MCP clients and other Bearer-authenticated
	// integrations. Only the SHA-256 hash is stored; the plaintext is shown
	// once on creation.
	if _, err := s.db.Exec(`
		CREATE TABLE IF NOT EXISTS api_tokens (
			id TEXT PRIMARY KEY,
			name TEXT NOT NULL,
			token_hash TEXT NOT NULL UNIQUE,
			token_prefix TEXT NOT NULL,
			created_at TEXT NOT NULL,
			last_used_at TEXT,
			expires_at TEXT
		);
		CREATE INDEX IF NOT EXISTS idx_api_tokens_hash ON api_tokens(token_hash);
	`); err != nil {
		return err
	}
	return nil
}

func (s *Store) hasColumn(table, column string) (bool, error) {
	rows, err := s.db.Query(`PRAGMA table_info(` + table + `)`)
	if err != nil {
		return false, err
	}
	defer rows.Close()
	for rows.Next() {
		var cid int
		var name, typ string
		var notNull, pk int
		var dflt any
		if err := rows.Scan(&cid, &name, &typ, &notNull, &dflt, &pk); err != nil {
			return false, err
		}
		if name == column {
			return true, nil
		}
	}
	return false, rows.Err()
}

func nowISO() string { return time.Now().UTC().Format("2006-01-02T15:04:05.000Z07:00") }

func newUUID() string {
	var b [16]byte
	if _, err := rand.Read(b[:]); err != nil {
		panic(err)
	}
	return base64.RawURLEncoding.EncodeToString(b[:])
}

func boolInt(v bool) int {
	if v {
		return 1
	}
	return 0
}
