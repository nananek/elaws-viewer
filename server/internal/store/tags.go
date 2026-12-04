package store

import "github.com/nananek/elaws-viewer/server/internal/model"

func (s *Store) ListTagEntities() ([]model.TagEntity, error) {
	rows, err := s.db.Query(`
		SELECT tag_number, order_index, title, color_type, is_deleted
		FROM tag_entities WHERE is_deleted = 0 ORDER BY order_index`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]model.TagEntity, 0)
	for rows.Next() {
		var t model.TagEntity
		var deleted int
		if err := rows.Scan(&t.TagNumber, &t.Order, &t.Title, &t.ColorType, &deleted); err != nil {
			return nil, err
		}
		t.IsDeleted = deleted != 0
		out = append(out, t)
	}
	return out, rows.Err()
}

func (s *Store) UpdateTagEntityTitle(tagNumber int, title string) (bool, error) {
	res, err := s.db.Exec(`UPDATE tag_entities SET title = ? WHERE tag_number = ? AND is_deleted = 0`, title, tagNumber)
	if err != nil {
		return false, err
	}
	n, _ := res.RowsAffected()
	return n > 0, nil
}

func (s *Store) ListTagsForLaw(lawNo string) ([]model.Tag, error) {
	rows, err := s.db.Query(`
		SELECT uuid, law_no, anchor, tag_number, is_deleted
		FROM tags WHERE law_no = ? AND is_deleted = 0 ORDER BY tag_number, anchor`, lawNo)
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

func (s *Store) CreateTag(lawNo, anchor string, tagNumber int) (string, error) {
	uuid := newUUID()
	_, err := s.db.Exec(`
		INSERT INTO tags(uuid, law_no, anchor, tag_number, is_deleted) VALUES (?, ?, ?, ?, 0)`,
		uuid, lawNo, anchor, tagNumber)
	return uuid, err
}

func (s *Store) SoftDeleteTag(uuid string) (bool, error) {
	res, err := s.db.Exec(`UPDATE tags SET is_deleted = 1 WHERE uuid = ? AND is_deleted = 0`, uuid)
	if err != nil {
		return false, err
	}
	n, _ := res.RowsAffected()
	if n > 0 {
		return true, nil
	}
	var exists int
	err = s.db.QueryRow(`SELECT COUNT(*) FROM tags WHERE uuid = ?`, uuid).Scan(&exists)
	return exists > 0, err
}
