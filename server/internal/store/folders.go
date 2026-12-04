package store

import (
	"database/sql"
	"errors"
	"fmt"
	"sort"
	"strings"

	"github.com/nananek/elaws-viewer/server/internal/model"
)

func parentUUIDFromFilepath(filepath string) *string {
	trimmed := strings.Trim(filepath, "/")
	if trimmed == "" {
		return nil
	}
	parts := strings.Split(trimmed, "/")
	last := parts[len(parts)-1]
	return &last
}

func absolutePath(filepath, uuid string) string {
	base := filepath
	if !strings.HasSuffix(base, "/") {
		base += "/"
	}
	return base + uuid + "/"
}

func (s *Store) ListFolders() ([]model.Folder, error) {
	rows, err := s.db.Query(`
		SELECT uuid, filepath, title, order_index, is_deleted, created_at, updated_at
		FROM folders WHERE is_deleted = 0`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]model.Folder, 0)
	for rows.Next() {
		var f model.Folder
		var deleted int
		if err := rows.Scan(&f.UUID, &f.Filepath, &f.Title, &f.Order, &deleted, &f.CreatedAt, &f.UpdatedAt); err != nil {
			return nil, err
		}
		f.ParentUUID = parentUUIDFromFilepath(f.Filepath)
		f.Path = absolutePath(f.Filepath, f.UUID)
		out = append(out, f)
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	sort.SliceStable(out, func(i, j int) bool {
		if out[i].Order != out[j].Order {
			return out[i].Order < out[j].Order
		}
		return out[i].Title < out[j].Title
	})
	return out, nil
}

func (s *Store) CreateFolder(title string, parentUUID *string, order int) (*model.Folder, error) {
	parentFilepath := "/"
	if parentUUID != nil && *parentUUID != "" {
		var filepath string
		err := s.db.QueryRow(`SELECT filepath FROM folders WHERE uuid = ? AND is_deleted = 0`, *parentUUID).Scan(&filepath)
		if errors.Is(err, sql.ErrNoRows) {
			return nil, fmt.Errorf("parent folder %s not found", *parentUUID)
		}
		if err != nil {
			return nil, err
		}
		parentFilepath = absolutePath(filepath, *parentUUID)
	}
	if strings.TrimSpace(title) == "" {
		title = "新規フォルダ"
	}
	if order == 0 {
		order = 50
	}
	uuid := newUUID()
	now := nowISO()
	if _, err := s.db.Exec(`
		INSERT INTO folders(uuid, filepath, title, order_index, is_deleted, created_at, updated_at)
		VALUES (?, ?, ?, ?, 0, ?, ?)`, uuid, parentFilepath, strings.TrimSpace(title), order, now, now); err != nil {
		return nil, err
	}
	parent := parentUUID
	return &model.Folder{
		UUID: uuid, Title: strings.TrimSpace(title), ParentUUID: parent,
		Order: order, Path: absolutePath(parentFilepath, uuid),
		CreatedAt: now, UpdatedAt: now,
	}, nil
}

func (s *Store) RenameFolder(uuid, title string) error {
	if strings.TrimSpace(title) == "" {
		return errors.New("title required")
	}
	res, err := s.db.Exec(`UPDATE folders SET title = ?, updated_at = ? WHERE uuid = ? AND is_deleted = 0`,
		strings.TrimSpace(title), nowISO(), uuid)
	if err != nil {
		return err
	}
	n, _ := res.RowsAffected()
	if n == 0 {
		return errors.New("folder not found")
	}
	return nil
}

func (s *Store) SoftDeleteFolder(uuid string) error {
	_, err := s.db.Exec(`UPDATE folders SET is_deleted = 1, updated_at = ? WHERE uuid = ?`, nowISO(), uuid)
	return err
}

func (s *Store) SetLawFolder(filename, folderPath string) error {
	if folderPath == "" {
		folderPath = "/"
	}
	if !strings.HasPrefix(folderPath, "/") {
		folderPath = "/" + folderPath
	}
	if !strings.HasSuffix(folderPath, "/") {
		folderPath += "/"
	}
	res, err := s.db.Exec(`UPDATE downloads SET filepath = ?, updated_at = ? WHERE filename = ? AND is_deleted = 0`,
		folderPath, nowISO(), filename)
	if err != nil {
		return err
	}
	n, _ := res.RowsAffected()
	if n == 0 {
		return errors.New("law not found")
	}
	return nil
}
