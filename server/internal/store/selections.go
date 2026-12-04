package store

import (
	"database/sql"
	"time"

	"github.com/nananek/elaws-viewer/server/internal/model"
)

type SelectionInput struct {
	LawNo                      string  `json:"lawNo"`
	Style                      int     `json:"style"`
	Row                        int     `json:"row"`
	StartIndexInRow            int     `json:"startIndexInRow"`
	StartAnchor                string  `json:"startAnchor"`
	EndAnchor                  string  `json:"endAnchor"`
	StartString                string  `json:"startString"`
	StartStringOccurrenceIndex int     `json:"startStringOccurrenceIndex"`
	EndString                  *string `json:"endString"`
	Notes                      *string `json:"notes"`
}

func (s *Store) ListSelectionsForLaw(lawNo string) ([]model.Selection, error) {
	rows, err := s.db.Query(`
		SELECT uuid, law_no, style, notes, row, start_index_in_row, start_anchor,
		       start_string, start_string_occurrence_index, end_anchor, end_string,
		       embedded_object_text_rep, embedded_object IS NOT NULL, attributed_string IS NOT NULL,
		       is_deleted, created_at, updated_at
		FROM selections
		WHERE law_no = ? AND is_deleted = 0
		ORDER BY row, start_index_in_row`, lawNo)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]model.Selection, 0)
	for rows.Next() {
		var m model.Selection
		var deleted, hasEmb, hasAttr int
		if err := rows.Scan(&m.UUID, &m.LawNo, &m.Style, &m.Notes, &m.Row, &m.StartIndexInRow,
			&m.StartAnchor, &m.StartString, &m.StartStringOccurrenceIndex, &m.EndAnchor,
			&m.EndString, &m.EmbeddedObjectTextRep, &hasEmb, &hasAttr, &deleted, &m.CreatedAt, &m.UpdatedAt); err != nil {
			return nil, err
		}
		m.HasEmbeddedObject = hasEmb != 0
		m.HasAttributedString = hasAttr != 0
		m.IsDeleted = deleted != 0
		out = append(out, m)
	}
	return out, rows.Err()
}

func (s *Store) CreateSelection(in SelectionInput) (string, error) {
	now := time.Now().UTC()
	uuid := newUUID()
	tx, err := s.db.Begin()
	if err != nil {
		return "", err
	}
	defer tx.Rollback()
	_, err = tx.Exec(`
		INSERT INTO selections(uuid, law_no, style, notes, row, start_index_in_row, start_anchor,
			start_string, start_string_occurrence_index, end_anchor, end_string,
			embedded_object_text_rep, embedded_object, attributed_string, is_deleted,
			created_at, updated_at)
		VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, NULL, NULL, 0, ?, ?)`,
		uuid, in.LawNo, in.Style, in.Notes, in.Row, in.StartIndexInRow, in.StartAnchor,
		in.StartString, in.StartStringOccurrenceIndex, in.EndAnchor, in.EndString,
		now.Format("2006-01-02T15:04:05.000Z07:00"), now.Format("2006-01-02T15:04:05.000Z07:00"),
	)
	if err != nil {
		return "", err
	}
	if err := pruneOverlaps(tx, uuid, in, now); err != nil {
		return "", err
	}
	if err := tx.Commit(); err != nil {
		return "", err
	}
	return uuid, nil
}

func pruneOverlaps(tx *sql.Tx, uuid string, in SelectionInput, now time.Time) error {
	kind := styleKind(in.Style)
	if kind == "" {
		return nil
	}
	rows, err := tx.Query(`
		SELECT uuid, style, start_index_in_row, start_string, updated_at
		FROM selections
		WHERE law_no = ? AND start_anchor = ? AND row = ? AND is_deleted = 0 AND uuid != ?`,
		in.LawNo, in.StartAnchor, in.Row, uuid)
	if err != nil {
		return err
	}
	type candidate struct {
		uuid    string
		style   int
		start   int
		length  int
		updated time.Time
	}
	var candidates []candidate
	for rows.Next() {
		var c candidate
		var startString, updated string
		if err := rows.Scan(&c.uuid, &c.style, &c.start, &startString, &updated); err != nil {
			rows.Close()
			return err
		}
		c.length = len([]rune(startString))
		c.updated, _ = time.Parse(time.RFC3339Nano, updated)
		candidates = append(candidates, c)
	}
	if err := rows.Close(); err != nil {
		return err
	}
	incStart := in.StartIndexInRow
	incEnd := incStart + len([]rune(in.StartString))
	for _, c := range candidates {
		if styleKind(c.style) != kind {
			continue
		}
		cEnd := c.start + c.length
		if c.start < incEnd && incStart < cEnd && c.updated.Before(now) {
			if _, err := tx.Exec(`UPDATE selections SET is_deleted = 1, updated_at = ? WHERE uuid = ?`,
				now.Format("2006-01-02T15:04:05.000Z07:00"), c.uuid); err != nil {
				return err
			}
		}
	}
	return nil
}

func (s *Store) SoftDeleteSelection(uuid string) (bool, error) {
	res, err := s.db.Exec(`UPDATE selections SET is_deleted = 1, updated_at = ? WHERE uuid = ? AND is_deleted = 0`,
		nowISO(), uuid)
	if err != nil {
		return false, err
	}
	n, _ := res.RowsAffected()
	if n == 0 {
		// Existing row that was already deleted still counts as found? The
		// Node route pruned rows and returned true; treat a present row as
		// success so repeated deletes stay idempotent.
		var exists int
		err := s.db.QueryRow(`SELECT COUNT(*) FROM selections WHERE uuid = ?`, uuid).Scan(&exists)
		return exists > 0, err
	}
	return true, nil
}

func (s *Store) UpdateSelectionNotes(uuid string, notes *string) (bool, error) {
	res, err := s.db.Exec(`UPDATE selections SET notes = ?, updated_at = ? WHERE uuid = ?`, notes, nowISO(), uuid)
	if err != nil {
		return false, err
	}
	n, _ := res.RowsAffected()
	return n > 0, nil
}

func (s *Store) UpdateSelectionStyle(uuid string, style int) (bool, error) {
	res, err := s.db.Exec(`UPDATE selections SET style = ?, updated_at = ? WHERE uuid = ?`, style, nowISO(), uuid)
	if err != nil {
		return false, err
	}
	n, _ := res.RowsAffected()
	return n > 0, nil
}

func styleKind(style int) string {
	switch style {
	case 0, 1, 2, 3, 4, 11, 104:
		return "marker"
	case 5, 6, 7, 8, 9, 10, 12:
		return "underline"
	case 13:
		return "special"
	default:
		return ""
	}
}
