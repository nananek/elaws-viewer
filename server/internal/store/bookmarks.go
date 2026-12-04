package store

import "github.com/nananek/elaws-viewer/server/internal/model"

type BookmarkInput struct {
	LawNo    string  `json:"lawNo"`
	Filepath string  `json:"filepath"`
	Anchor   string  `json:"anchor"`
	Row      int     `json:"row"`
	Title    string  `json:"title"`
	Notes    *string `json:"notes"`
	Order    int     `json:"order"`
}

func (s *Store) ListBookmarks() ([]model.Bookmark, error) {
	return s.queryBookmarks(`WHERE is_deleted = 0 ORDER BY law_no, order_index, row`, nil)
}

func (s *Store) ListBookmarksForLaw(lawNo string) ([]model.Bookmark, error) {
	return s.queryBookmarks(`WHERE law_no = ? AND is_deleted = 0 ORDER BY order_index, row`, []any{lawNo})
}

func (s *Store) queryBookmarks(where string, args []any) ([]model.Bookmark, error) {
	rows, err := s.db.Query(`
		SELECT uuid, law_no, filepath, anchor, row, title, notes, order_index, is_deleted,
		       created_at, updated_at
		FROM bookmarks `+where, args...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]model.Bookmark, 0)
	for rows.Next() {
		var b model.Bookmark
		var deleted int
		if err := rows.Scan(&b.UUID, &b.LawNo, &b.Filepath, &b.Anchor, &b.Row, &b.Title,
			&b.Notes, &b.Order, &deleted, &b.CreatedAt, &b.UpdatedAt); err != nil {
			return nil, err
		}
		b.IsDeleted = deleted != 0
		out = append(out, b)
	}
	return out, rows.Err()
}

func (s *Store) CreateBookmark(in BookmarkInput) (string, error) {
	if in.Filepath == "" {
		in.Filepath = "/"
	}
	if in.Order == 0 {
		in.Order = 50
	}
	uuid := newUUID()
	now := nowISO()
	_, err := s.db.Exec(`
		INSERT INTO bookmarks(uuid, law_no, filepath, anchor, row, title, notes, order_index,
			is_deleted, created_at, updated_at)
		VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?)`,
		uuid, in.LawNo, in.Filepath, in.Anchor, in.Row, in.Title, in.Notes, in.Order, now, now,
	)
	return uuid, err
}

func (s *Store) SoftDeleteBookmark(uuid string) (bool, error) {
	res, err := s.db.Exec(`UPDATE bookmarks SET is_deleted = 1, updated_at = ? WHERE uuid = ? AND is_deleted = 0`,
		nowISO(), uuid)
	if err != nil {
		return false, err
	}
	n, _ := res.RowsAffected()
	if n > 0 {
		return true, nil
	}
	var exists int
	err = s.db.QueryRow(`SELECT COUNT(*) FROM bookmarks WHERE uuid = ?`, uuid).Scan(&exists)
	return exists > 0, err
}
