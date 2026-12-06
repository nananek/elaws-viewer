package store

import (
	"database/sql"
	"errors"
	"fmt"

	"github.com/nananek/elaws-viewer/server/internal/model"
)

var ErrRoppoReadOnly = errors.New("built-in 六法 sets are read-only")
var ErrRoppoNotFound = errors.New("六法 set not found")

// ListRoppoSets returns every set with its groups and items in display order.
func (s *Store) ListRoppoSets() ([]*model.RoppoSet, error) {
	rows, err := s.db.Query(`
		SELECT uuid, COALESCE(slug, ''), name, builtin, read_only, order_index, created_at, updated_at
		FROM roppo_sets ORDER BY order_index, name`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	sets := make([]*model.RoppoSet, 0)
	for rows.Next() {
		var set model.RoppoSet
		if err := rows.Scan(&set.UUID, &set.Slug, &set.Name, &set.Builtin, &set.ReadOnly,
			&set.Order, &set.CreatedAt, &set.UpdatedAt); err != nil {
			return nil, err
		}
		sets = append(sets, &set)
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	if err := rows.Close(); err != nil {
		return nil, err
	}
	for _, set := range sets {
		if err := s.loadRoppoGroups(set); err != nil {
			return nil, err
		}
	}
	return sets, nil
}

func (s *Store) loadRoppoGroups(set *model.RoppoSet) error {
	rows, err := s.db.Query(`
		SELECT uuid, title, order_index FROM roppo_set_groups
		WHERE set_uuid = ? ORDER BY order_index, title`, set.UUID)
	if err != nil {
		return err
	}
	groups := make([]*model.RoppoGroup, 0)
	for rows.Next() {
		var g model.RoppoGroup
		if err := rows.Scan(&g.UUID, &g.Title, &g.Order); err != nil {
			rows.Close()
			return err
		}
		groups = append(groups, &g)
	}
	if err := rows.Err(); err != nil {
		rows.Close()
		return err
	}
	if err := rows.Close(); err != nil {
		return err
	}
	set.Groups = groups
	for _, group := range set.Groups {
		group.Items = make([]*model.RoppoItem, 0)
		items, err := s.db.Query(`
			SELECT uuid, law_title, law_id, auto_latest, order_index FROM roppo_set_items
			WHERE group_uuid = ? ORDER BY order_index`, group.UUID)
		if err != nil {
			return err
		}
		for items.Next() {
			var item model.RoppoItem
			var lawID sql.NullString
			var autoLatest int
			if err := items.Scan(&item.UUID, &item.LawTitle, &lawID, &autoLatest, &item.Order); err != nil {
				items.Close()
				return err
			}
			if lawID.Valid {
				v := lawID.String
				item.LawID = &v
			}
			item.AutoLatest = autoLatest != 0
			group.Items = append(group.Items, &item)
		}
		if err := items.Err(); err != nil {
			items.Close()
			return err
		}
		items.Close()
	}
	return nil
}

// EnsureRoppoSets upserts the official built-in sets. The incoming definition
// replaces the stored groups/items so a new exam-year list can be applied.
func (s *Store) EnsureRoppoSets(sets []*model.RoppoSet) error {
	tx, err := s.db.Begin()
	if err != nil {
		return err
	}
	defer tx.Rollback()

	for _, in := range sets {
		if in.Slug == "" || in.Name == "" {
			continue
		}
		var uuid string
		err := tx.QueryRow(`SELECT uuid FROM roppo_sets WHERE slug = ?`, in.Slug).Scan(&uuid)
		now := nowISO()
		if errors.Is(err, sql.ErrNoRows) {
			uuid = newUUID()
			if _, err := tx.Exec(`
				INSERT INTO roppo_sets(uuid, slug, name, builtin, read_only, order_index, created_at, updated_at)
				VALUES (?, ?, ?, 1, 1, ?, ?, ?)`,
				uuid, in.Slug, in.Name, in.Order, now, now); err != nil {
				return err
			}
		} else if err != nil {
			return err
		} else {
			if _, err := tx.Exec(`
				UPDATE roppo_sets SET name = ?, builtin = 1, read_only = 1, order_index = ?, updated_at = ?
				WHERE uuid = ?`, in.Name, in.Order, now, uuid); err != nil {
				return err
			}
			if _, err := tx.Exec(`DELETE FROM roppo_set_groups WHERE set_uuid = ?`, uuid); err != nil {
				return err
			}
		}
		for _, group := range in.Groups {
			for _, item := range group.Items {
				if item != nil {
					item.AutoLatest = true
				}
			}
		}
		if err := insertRoppoGroups(tx, uuid, in.Groups); err != nil {
			return err
		}
	}
	return tx.Commit()
}

func (s *Store) CreateRoppoSet(name string) (*model.RoppoSet, error) {
	uuid := newUUID()
	now := nowISO()
	var next int
	_ = s.db.QueryRow(`SELECT COALESCE(MAX(order_index), 0) + 1 FROM roppo_sets`).Scan(&next)
	if _, err := s.db.Exec(`
		INSERT INTO roppo_sets(uuid, slug, name, builtin, read_only, order_index, created_at, updated_at)
		VALUES (?, '', ?, 0, 0, ?, ?, ?)`, uuid, name, next, now, now); err != nil {
		return nil, err
	}
	return s.getRoppoSet(uuid)
}

// ReplaceRoppoSet rewrites a custom set's name and contents. Built-ins reject.
func (s *Store) ReplaceRoppoSet(uuid, name string, groups []*model.RoppoGroup) (*model.RoppoSet, error) {
	var readOnly bool
	if err := s.db.QueryRow(`SELECT read_only FROM roppo_sets WHERE uuid = ?`, uuid).Scan(&readOnly); err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return nil, ErrRoppoNotFound
		}
		return nil, err
	}
	if readOnly {
		return nil, ErrRoppoReadOnly
	}
	tx, err := s.db.Begin()
	if err != nil {
		return nil, err
	}
	defer tx.Rollback()
	if _, err := tx.Exec(`UPDATE roppo_sets SET name = ?, updated_at = ? WHERE uuid = ?`, name, nowISO(), uuid); err != nil {
		return nil, err
	}
	if _, err := tx.Exec(`DELETE FROM roppo_set_groups WHERE set_uuid = ?`, uuid); err != nil {
		return nil, err
	}
	if err := insertRoppoGroups(tx, uuid, groups); err != nil {
		return nil, err
	}
	if err := tx.Commit(); err != nil {
		return nil, err
	}
	return s.getRoppoSet(uuid)
}

func (s *Store) DeleteRoppoSet(uuid string) error {
	var readOnly bool
	if err := s.db.QueryRow(`SELECT read_only FROM roppo_sets WHERE uuid = ?`, uuid).Scan(&readOnly); err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return ErrRoppoNotFound
		}
		return err
	}
	if readOnly {
		return ErrRoppoReadOnly
	}
	_, err := s.db.Exec(`DELETE FROM roppo_sets WHERE uuid = ?`, uuid)
	return err
}

func (s *Store) getRoppoSet(uuid string) (*model.RoppoSet, error) {
	var set model.RoppoSet
	err := s.db.QueryRow(`
		SELECT uuid, COALESCE(slug, ''), name, builtin, read_only, order_index, created_at, updated_at
		FROM roppo_sets WHERE uuid = ?`, uuid).
		Scan(&set.UUID, &set.Slug, &set.Name, &set.Builtin, &set.ReadOnly,
			&set.Order, &set.CreatedAt, &set.UpdatedAt)
	if errors.Is(err, sql.ErrNoRows) {
		return nil, ErrRoppoNotFound
	}
	if err != nil {
		return nil, err
	}
	if err := s.loadRoppoGroups(&set); err != nil {
		return nil, err
	}
	return &set, nil
}

func insertRoppoGroups(tx *sql.Tx, setUUID string, groups []*model.RoppoGroup) error {
	now := nowISO()
	for gi, g := range groups {
		if g == nil || g.Title == "" {
			continue
		}
		groupUUID := newUUID()
		if _, err := tx.Exec(`
			INSERT INTO roppo_set_groups(uuid, set_uuid, title, order_index, created_at, updated_at)
			VALUES (?, ?, ?, ?, ?, ?)`, groupUUID, setUUID, g.Title, gi, now, now); err != nil {
			return err
		}
		for ii, item := range g.Items {
			if item == nil || item.LawTitle == "" {
				continue
			}
			var lawID any
			if item.LawID != nil && *item.LawID != "" {
				lawID = *item.LawID
			}
			if _, err := tx.Exec(`
				INSERT INTO roppo_set_items(uuid, set_uuid, group_uuid, law_title, law_id, auto_latest, order_index, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
				newUUID(), setUUID, groupUUID, item.LawTitle, lawID, boolInt(item.AutoLatest), ii, now, now); err != nil {
				return fmt.Errorf("insert roppo item: %w", err)
			}
		}
	}
	return nil
}
