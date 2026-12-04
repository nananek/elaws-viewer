package store

import "github.com/nananek/elaws-viewer/server/internal/model"

func (s *Store) ListTabs() ([]model.UserTab, error) {
	rows, err := s.db.Query(`SELECT law_id, title FROM user_tabs ORDER BY order_index ASC`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]model.UserTab, 0)
	for rows.Next() {
		var t model.UserTab
		if err := rows.Scan(&t.LawID, &t.Title); err != nil {
			return nil, err
		}
		out = append(out, t)
	}
	return out, rows.Err()
}

func (s *Store) ReplaceTabs(tabs []model.UserTab) error {
	tx, err := s.db.Begin()
	if err != nil {
		return err
	}
	defer tx.Rollback()
	if _, err := tx.Exec(`DELETE FROM user_tabs`); err != nil {
		return err
	}
	stmt, err := tx.Prepare(`INSERT INTO user_tabs(law_id, title, order_index, updated_at) VALUES (?, ?, ?, ?)`)
	if err != nil {
		return err
	}
	defer stmt.Close()
	now := nowISO()
	for i, t := range tabs {
		if _, err := stmt.Exec(t.LawID, t.Title, i, now); err != nil {
			return err
		}
	}
	return tx.Commit()
}
