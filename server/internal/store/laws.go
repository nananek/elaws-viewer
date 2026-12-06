package store

import (
	"database/sql"
	"encoding/json"
	"errors"
	"html"
	"strings"

	"github.com/nananek/elaws-viewer/server/internal/model"
)

type LawMeta struct {
	LawID           string  `json:"law_id"`
	LawNum          string  `json:"law_num"`
	LawTitle        string  `json:"law_title"`
	LawType         *string `json:"law_type"`
	EnforcementDate *string `json:"enforcement_date"`
	FetchedAt       string  `json:"fetched_at"`
	ETag            *string `json:"etag"`
}

func (s *Store) UpsertLawMeta(m LawMeta) error {
	if m.FetchedAt == "" {
		m.FetchedAt = nowISO()
	}
	_, err := s.db.Exec(`
		INSERT INTO laws_meta(law_id, law_num, law_title, law_type, enforcement_date, fetched_at, etag)
		VALUES (?, ?, ?, ?, ?, ?, ?)
		ON CONFLICT(law_id) DO UPDATE SET
			law_num = excluded.law_num,
			law_title = excluded.law_title,
			law_type = excluded.law_type,
			enforcement_date = excluded.enforcement_date,
			fetched_at = excluded.fetched_at,
			etag = excluded.etag`,
		m.LawID, m.LawNum, m.LawTitle, m.LawType, m.EnforcementDate, m.FetchedAt, m.ETag,
	)
	return err
}

func (s *Store) GetLawMeta(lawID string) (*LawMeta, error) {
	row := s.db.QueryRow(`SELECT law_id, law_num, law_title, law_type, enforcement_date, fetched_at, etag
		FROM laws_meta WHERE law_id = ?`, lawID)
	var m LawMeta
	if err := row.Scan(&m.LawID, &m.LawNum, &m.LawTitle, &m.LawType, &m.EnforcementDate, &m.FetchedAt, &m.ETag); err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, nil
		}
		return nil, err
	}
	return &m, nil
}

func (s *Store) StoreLawXML(lawID string, xml []byte) error {
	_, err := s.db.Exec(`
		INSERT INTO laws_xml(law_id, xml, size) VALUES (?, ?, ?)
		ON CONFLICT(law_id) DO UPDATE SET xml = excluded.xml, size = excluded.size`,
		lawID, xml, len(xml),
	)
	return err
}

func (s *Store) LoadLawXML(lawID string) ([]byte, error) {
	var b []byte
	err := s.db.QueryRow(`SELECT xml FROM laws_xml WHERE law_id = ?`, lawID).Scan(&b)
	if errors.Is(err, sql.ErrNoRows) {
		return nil, nil
	}
	return b, err
}

func (s *Store) StoreLawBody(lawID string, body *model.LawBody, parserVersion int) error {
	raw, err := json.Marshal(body)
	if err != nil {
		return err
	}
	_, err = s.db.Exec(`
		INSERT INTO laws_body(law_id, body_json, parser_version) VALUES (?, ?, ?)
		ON CONFLICT(law_id) DO UPDATE SET
			body_json = excluded.body_json,
			parser_version = excluded.parser_version`,
		lawID, string(raw), parserVersion,
	)
	return err
}

func (s *Store) LoadLawBody(lawID string, parserVersion int) (*model.LawBody, error) {
	var raw string
	var version int
	err := s.db.QueryRow(`SELECT body_json, parser_version FROM laws_body WHERE law_id = ?`, lawID).
		Scan(&raw, &version)
	if errors.Is(err, sql.ErrNoRows) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	if version != parserVersion {
		return nil, nil
	}
	var body model.LawBody
	if err := json.Unmarshal([]byte(raw), &body); err != nil {
		return nil, err
	}
	return &body, nil
}

// ReindexLaw rebuilds the sentence table used by both search endpoints. The
// Node implementation used FTS5; LIKE on this table is fast enough for a
// personal library and works for 2-character Japanese queries, which trigram
// FTS cannot match.
func (s *Store) ReindexLaw(lawID string, body *model.LawBody) error {
	tx, err := s.db.Begin()
	if err != nil {
		return err
	}
	defer tx.Rollback()
	if _, err := tx.Exec(`DELETE FROM law_sentences WHERE law_id = ?`, lawID); err != nil {
		return err
	}
	stmt, err := tx.Prepare(`INSERT INTO law_sentences(law_id, anchor, row, title, body) VALUES (?, ?, ?, ?, ?)`)
	if err != nil {
		return err
	}
	defer stmt.Close()

	title := body.LawTitle
	var walk func(n *model.LawNode)
	walk = func(n *model.LawNode) {
		if n == nil {
			return
		}
		if n.Kind == "article" || n.Kind == "articleTitle" || n.Kind == "lawTitle" {
			if n.Text != "" {
				title = n.Text
			}
		}
		if n.Text != "" && (n.Kind == "sentence" || n.Kind == "paragraphSentence" ||
			n.Kind == "itemSentence" || n.Kind == "itemColumn" || n.Kind == "text" || n.Kind == "articleTitle") {
			_, _ = stmt.Exec(lawID, n.Anchor, n.Row, title, n.Text)
		}
		for _, c := range n.Children {
			walk(c)
		}
	}
	for _, n := range body.Nodes {
		walk(n)
	}
	return tx.Commit()
}

func (s *Store) ensureSentences(lawID string) error {
	var n int
	if err := s.db.QueryRow(`SELECT COUNT(*) FROM law_sentences WHERE law_id = ?`, lawID).Scan(&n); err != nil {
		return err
	}
	if n > 0 {
		return nil
	}
	var raw string
	if err := s.db.QueryRow(`SELECT body_json FROM laws_body WHERE law_id = ?`, lawID).Scan(&raw); err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil
		}
		return err
	}
	var body model.LawBody
	if err := json.Unmarshal([]byte(raw), &body); err != nil {
		return err
	}
	return s.ReindexLaw(lawID, &body)
}

func (s *Store) SearchInLaw(lawID, q string, limit int) ([]model.SearchHit, error) {
	if err := s.ensureSentences(lawID); err != nil {
		return nil, err
	}
	return s.search(`WHERE s.law_id = ? AND s.body LIKE ? ESCAPE '\'`, []any{lawID, likePattern(q)}, q, limit)
}

func (s *Store) SearchGlobal(q string, limit int) ([]model.SearchHit, error) {
	if err := s.ensureAllSentences(); err != nil {
		return nil, err
	}
	return s.search(`WHERE s.body LIKE ? ESCAPE '\'`, []any{likePattern(q)}, q, limit)
}

func (s *Store) ensureAllSentences() error {
	rows, err := s.db.Query(`SELECT law_id FROM laws_body`)
	if err != nil {
		return err
	}
	var ids []string
	for rows.Next() {
		var id string
		if err := rows.Scan(&id); err != nil {
			rows.Close()
			return err
		}
		ids = append(ids, id)
	}
	if err := rows.Close(); err != nil {
		return err
	}
	for _, id := range ids {
		if err := s.ensureSentences(id); err != nil {
			return err
		}
	}
	return nil
}

func (s *Store) search(where string, args []any, q string, limit int) ([]model.SearchHit, error) {
	if limit <= 0 || limit > 500 {
		limit = 50
	}
	args = append(args, limit)
	rows, err := s.db.Query(`
		SELECT s.law_id, COALESCE(m.law_title, s.title, s.law_id), s.anchor, s.row, s.body
		FROM law_sentences s
		LEFT JOIN laws_meta m ON m.law_id = s.law_id
		`+where+`
		ORDER BY s.law_id, s.row
		LIMIT ?`, args...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]model.SearchHit, 0)
	for rows.Next() {
		var h model.SearchHit
		var body string
		if err := rows.Scan(&h.LawID, &h.LawTitle, &h.Anchor, &h.Row, &body); err != nil {
			return nil, err
		}
		h.Snippet = snippet(body, q)
		out = append(out, h)
	}
	return out, rows.Err()
}

func likePattern(q string) string {
	q = strings.ReplaceAll(q, `\`, `\\`)
	q = strings.ReplaceAll(q, `%`, `\%`)
	q = strings.ReplaceAll(q, `_`, `\_`)
	return "%" + q + "%"
}

func snippet(text, q string) string {
	if q == "" {
		return html.EscapeString(text)
	}
	idx := strings.Index(text, q)
	if idx < 0 {
		return html.EscapeString(text)
	}
	const contextRunes = 16
	before := []rune(text[:idx])
	after := []rune(text[idx+len(q):])
	start := 0
	if len(before) > contextRunes {
		start = len(before) - contextRunes
	}
	end := len(after)
	if end > contextRunes {
		end = contextRunes
	}
	prefix := ""
	if start > 0 {
		prefix = "…"
	}
	suffix := ""
	if end < len(after) {
		suffix = "…"
	}
	return prefix + html.EscapeString(string(before[start:])) + `<mark>` + html.EscapeString(q) +
		`</mark>` + html.EscapeString(string(after[:end])) + suffix
}

func (s *Store) LawNumByFilename(filename string) (string, error) {
	var lawNum string
	err := s.db.QueryRow(`SELECT law_num FROM downloads WHERE filename = ? AND is_deleted = 0`, filename).Scan(&lawNum)
	if errors.Is(err, sql.ErrNoRows) {
		return "", nil
	}
	return lawNum, err
}

func (s *Store) ListDownloadedLaws() ([]model.DownloadedLaw, error) {
	rows, err := s.db.Query(`
		SELECT d.uuid, d.law_num, d.law_title, d.law_edition, d.filename, d.auto_latest, d.filepath,
		       d.order_index, d.title, d.added_date, d.mishiko_law_num, d.is_deleted,
		       d.created_at, d.updated_at
		FROM downloads d
		WHERE d.is_deleted = 0
		ORDER BY COALESCE((
			SELECT f.order_index FROM folders f
			WHERE f.is_deleted = 0 AND f.filepath || f.uuid || '/' = d.filepath
			LIMIT 1
		), d.order_index), d.law_title`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]model.DownloadedLaw, 0)
	for rows.Next() {
		var d model.DownloadedLaw
		var added sql.NullString
		var deleted, autoLatest int
		if err := rows.Scan(&d.UUID, &d.LawNum, &d.LawTitle, &d.LawEdition, &d.Filename,
			&autoLatest, &d.Filepath, &d.Order, &d.Title, &added, &d.Mishiko, &deleted,
			&d.CreatedAt, &d.UpdatedAt); err != nil {
			return nil, err
		}
		if added.Valid {
			d.AddedDate = &added.String
		}
		d.LawNo = d.LawNum
		d.AutoLatest = autoLatest != 0
		d.IsDeleted = deleted != 0
		out = append(out, d)
	}
	return out, rows.Err()
}

func (s *Store) UpsertDownloadedLaw(lawNum, lawTitle, lawEdition, filename string) (string, error) {
	now := nowISO()
	var uuid string
	err := s.db.QueryRow(`SELECT uuid FROM downloads WHERE filename = ?`, filename).Scan(&uuid)
	if errors.Is(err, sql.ErrNoRows) {
		uuid = newUUID()
		_, err = s.db.Exec(`
			INSERT INTO downloads(uuid, filepath, order_index, title, law_title, law_num, law_edition,
				mishiko_law_num, added_date, filename, is_deleted, created_at, updated_at)
			VALUES (?, '/', 50, '', ?, ?, ?, '', ?, ?, 0, ?, ?)`,
			uuid, lawTitle, lawNum, lawEdition, now, filename, now, now,
		)
		return uuid, err
	}
	if err != nil {
		return "", err
	}
	_, err = s.db.Exec(`
		UPDATE downloads SET law_title = ?, law_num = ?, law_edition = ?,
			is_deleted = 0, updated_at = ? WHERE uuid = ?`,
		lawTitle, lawNum, lawEdition, now, uuid,
	)
	return uuid, err
}

func (s *Store) SetDownloadedLawAutoLatest(filename string, autoLatest bool) error {
	_, err := s.db.Exec(
		`UPDATE downloads SET auto_latest = ?, updated_at = ? WHERE filename = ?`,
		boolInt(autoLatest), nowISO(), filename,
	)
	return err
}

func (s *Store) SoftDeleteDownloadedLaw(filename string) (bool, error) {
	res, err := s.db.Exec(`UPDATE downloads SET is_deleted = 1, updated_at = ? WHERE filename = ? AND is_deleted = 0`,
		nowISO(), filename)
	if err != nil {
		return false, err
	}
	n, _ := res.RowsAffected()
	return n > 0, nil
}
