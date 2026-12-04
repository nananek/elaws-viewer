package store

import (
	"database/sql"
	"errors"
	"time"

	"github.com/nananek/elaws-viewer/server/internal/model"
)

type Bundle struct {
	Version     int                   `json:"version"`
	ExportedAt  string                `json:"exportedAt"`
	Selections  []model.Selection     `json:"selections"`
	Bookmarks   []model.Bookmark      `json:"bookmarks"`
	Tags        []model.Tag           `json:"tags"`
	TagEntities []model.TagEntity     `json:"tagEntities"`
	Folders     []model.Folder        `json:"folders"`
	Downloads   []model.DownloadedLaw `json:"downloads"`
	Tabs        []model.UserTab       `json:"tabs"`
}

type MergeBucket struct {
	Created int `json:"created"`
	Updated int `json:"updated"`
	Skipped int `json:"skipped"`
}

type MergeStats struct {
	Selections  MergeBucket `json:"selections"`
	Bookmarks   MergeBucket `json:"bookmarks"`
	Tags        MergeBucket `json:"tags"`
	TagEntities struct {
		Updated int `json:"updated"`
	} `json:"tagEntities"`
	Downloads    MergeBucket `json:"downloads"`
	Organizables MergeBucket `json:"organizables"`
	Tabs         struct {
		Updated int `json:"updated"`
	} `json:"tabs"`
	Errors []string `json:"errors"`
}

func (s *Store) ExportBundle() (*Bundle, error) {
	selections, err := s.allSelections()
	if err != nil {
		return nil, err
	}
	bookmarks, err := s.allBookmarks()
	if err != nil {
		return nil, err
	}
	tags, err := s.allTags()
	if err != nil {
		return nil, err
	}
	tagEntities, err := s.ListTagEntities()
	if err != nil {
		return nil, err
	}
	folders, err := s.allFolders()
	if err != nil {
		return nil, err
	}
	downloads, err := s.allDownloads()
	if err != nil {
		return nil, err
	}
	tabs, err := s.ListTabs()
	if err != nil {
		return nil, err
	}
	return &Bundle{
		Version:     1,
		ExportedAt:  time.Now().UTC().Format(time.RFC3339),
		Selections:  selections,
		Bookmarks:   bookmarks,
		Tags:        tags,
		TagEntities: tagEntities,
		Folders:     folders,
		Downloads:   downloads,
		Tabs:        tabs,
	}, nil
}

func (s *Store) ImportBundle(b *Bundle) (*MergeStats, error) {
	stats := &MergeStats{Errors: []string{}}
	tx, err := s.db.Begin()
	if err != nil {
		return nil, err
	}
	defer tx.Rollback()

	for _, in := range b.Selections {
		mergeDated(tx, "selections", in.UUID, in.UpdatedAt, &stats.Selections, map[string]any{
			"law_no": in.LawNo, "style": in.Style, "notes": in.Notes, "row": in.Row,
			"start_index_in_row": in.StartIndexInRow, "start_anchor": in.StartAnchor,
			"start_string": in.StartString, "start_string_occurrence_index": in.StartStringOccurrenceIndex,
			"end_anchor": in.EndAnchor, "end_string": in.EndString,
			"embedded_object_text_rep": in.EmbeddedObjectTextRep,
			"is_deleted":               boolInt(in.IsDeleted), "created_at": in.CreatedAt,
		})
	}
	for _, in := range b.Bookmarks {
		mergeDated(tx, "bookmarks", in.UUID, in.UpdatedAt, &stats.Bookmarks, map[string]any{
			"law_no": in.LawNo, "filepath": in.Filepath, "anchor": in.Anchor, "row": in.Row,
			"title": in.Title, "notes": in.Notes, "order_index": in.Order,
			"is_deleted": boolInt(in.IsDeleted), "created_at": in.CreatedAt,
		})
	}
	for _, in := range b.Tags {
		exists, err := existsBy(tx, "tags", "uuid", in.UUID)
		if err != nil {
			stats.Errors = append(stats.Errors, err.Error())
			continue
		}
		if exists {
			stats.Tags.Skipped++
			continue
		}
		if _, err := tx.Exec(`INSERT INTO tags(uuid, law_no, anchor, tag_number, is_deleted) VALUES (?, ?, ?, ?, ?)`,
			in.UUID, in.LawNo, in.Anchor, in.TagNumber, boolInt(in.IsDeleted)); err != nil {
			stats.Errors = append(stats.Errors, err.Error())
			continue
		}
		stats.Tags.Created++
	}
	for _, in := range b.TagEntities {
		res, err := tx.Exec(`UPDATE tag_entities SET title = ?, order_index = ?, color_type = ?, is_deleted = ?
			WHERE tag_number = ?`, in.Title, in.Order, in.ColorType, boolInt(in.IsDeleted), in.TagNumber)
		if err != nil {
			stats.Errors = append(stats.Errors, err.Error())
			continue
		}
		if n, _ := res.RowsAffected(); n > 0 {
			stats.TagEntities.Updated++
		}
	}
	for _, in := range b.Folders {
		mergeDated(tx, "folders", in.UUID, in.UpdatedAt, &stats.Organizables, map[string]any{
			"filepath": in.Filepath, "title": in.Title, "order_index": in.Order,
			"is_deleted": boolInt(in.IsDeleted), "created_at": in.CreatedAt,
		})
	}
	for _, in := range b.Downloads {
		mergeDated(tx, "downloads", in.UUID, in.UpdatedAt, &stats.Downloads, map[string]any{
			"filepath": in.Filepath, "order_index": in.Order, "title": in.Title,
			"law_title": in.LawTitle, "law_num": in.LawNum, "law_edition": in.LawEdition,
			"mishiko_law_num": in.Mishiko, "added_date": in.AddedDate, "filename": in.Filename,
			"is_deleted": boolInt(in.IsDeleted), "created_at": in.CreatedAt,
		})
	}
	if b.Tabs != nil {
		if _, err := tx.Exec(`DELETE FROM user_tabs`); err == nil {
			for i, t := range b.Tabs {
				_, _ = tx.Exec(`INSERT INTO user_tabs(law_id, title, order_index, updated_at) VALUES (?, ?, ?, ?)`,
					t.LawID, t.Title, i, nowISO())
			}
			stats.Tabs.Updated = len(b.Tabs)
		}
	}
	if err := tx.Commit(); err != nil {
		return nil, err
	}
	return stats, nil
}

func mergeDated(tx *sql.Tx, table, uuid, updatedAt string, bucket *MergeBucket, fields map[string]any) {
	var existing string
	err := tx.QueryRow(`SELECT updated_at FROM `+table+` WHERE uuid = ?`, uuid).Scan(&existing)
	if errors.Is(err, sql.ErrNoRows) {
		if err := insertFields(tx, table, uuid, updatedAt, fields); err != nil {
			bucket.Skipped++
			return
		}
		bucket.Created++
		return
	}
	if err != nil {
		bucket.Skipped++
		return
	}
	if existing >= updatedAt {
		bucket.Skipped++
		return
	}
	if err := updateFields(tx, table, uuid, updatedAt, fields); err != nil {
		bucket.Skipped++
		return
	}
	bucket.Updated++
}

func insertFields(tx *sql.Tx, table, uuid, updatedAt string, fields map[string]any) error {
	cols := []string{"uuid"}
	vals := []any{uuid}
	for k, v := range fields {
		cols = append(cols, k)
		vals = append(vals, v)
	}
	cols = append(cols, "updated_at")
	vals = append(vals, updatedAt)
	placeholders := ""
	for i := range cols {
		if i > 0 {
			placeholders += ", "
		}
		placeholders += "?"
	}
	_, err := tx.Exec(`INSERT INTO `+table+`(`+joinComma(cols)+`) VALUES (`+placeholders+`)`, vals...)
	return err
}

func updateFields(tx *sql.Tx, table, uuid, updatedAt string, fields map[string]any) error {
	keys := make([]string, 0, len(fields))
	vals := make([]any, 0, len(fields)+1)
	for k, v := range fields {
		keys = append(keys, k+" = ?")
		vals = append(vals, v)
	}
	vals = append(vals, updatedAt, uuid)
	_, err := tx.Exec(`UPDATE `+table+` SET `+joinComma(keys)+`, updated_at = ? WHERE uuid = ?`, vals...)
	return err
}

func joinComma(parts []string) string {
	out := ""
	for i, p := range parts {
		if i > 0 {
			out += ", "
		}
		out += p
	}
	return out
}

func existsBy(tx *sql.Tx, table, col, value string) (bool, error) {
	var n int
	err := tx.QueryRow(`SELECT COUNT(*) FROM `+table+` WHERE `+col+` = ?`, value).Scan(&n)
	return n > 0, err
}

func (s *Store) allSelections() ([]model.Selection, error) {
	return s.ListSelectionsForLawAll()
}

func (s *Store) ListSelectionsForLawAll() ([]model.Selection, error) {
	rows, err := s.db.Query(`SELECT law_no FROM selections WHERE is_deleted = 0 GROUP BY law_no`)
	if err != nil {
		return nil, err
	}
	var laws []string
	for rows.Next() {
		var law string
		if err := rows.Scan(&law); err != nil {
			rows.Close()
			return nil, err
		}
		laws = append(laws, law)
	}
	if err := rows.Close(); err != nil {
		return nil, err
	}
	out := make([]model.Selection, 0)
	for _, law := range laws {
		items, err := s.ListSelectionsForLaw(law)
		if err != nil {
			return nil, err
		}
		out = append(out, items...)
	}
	return out, nil
}

func (s *Store) allBookmarks() ([]model.Bookmark, error) { return s.ListBookmarks() }
func (s *Store) allTags() ([]model.Tag, error) {
	rows, err := s.db.Query(`SELECT uuid, law_no, anchor, tag_number, is_deleted FROM tags WHERE is_deleted = 0`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]model.Tag, 0)
	for rows.Next() {
		var t model.Tag
		var deleted int
		if err := rows.Scan(&t.UUID, &t.LawNo, &t.Anchor, &t.TagNumber, &deleted); err != nil {
			return nil, err
		}
		t.IsDeleted = deleted != 0
		out = append(out, t)
	}
	return out, rows.Err()
}
func (s *Store) allFolders() ([]model.Folder, error)          { return s.ListFolders() }
func (s *Store) allDownloads() ([]model.DownloadedLaw, error) { return s.ListDownloadedLaws() }
