package store

import (
	"crypto/rand"
	"crypto/sha256"
	"database/sql"
	"encoding/base64"
	"encoding/hex"
	"errors"
	"strings"
	"time"
)

// APITokenPrefix identifies long-lived API tokens so the auth layer can route
// them away from the compact HMAC session tokens.
const APITokenPrefix = "elaws_pat_"

// APIToken is the public metadata of a stored token. The raw token and its
// hash are never returned after creation.
type APIToken struct {
	ID         string  `json:"id"`
	Name       string  `json:"name"`
	Prefix     string  `json:"prefix"`
	CreatedAt  string  `json:"createdAt"`
	LastUsedAt *string `json:"lastUsedAt"`
	ExpiresAt  *string `json:"expiresAt"`
}

func hashAPIToken(raw string) string {
	sum := sha256.Sum256([]byte(raw))
	return hex.EncodeToString(sum[:])
}

// CreateAPIToken generates a new random token and stores only its hash. The
// returned plaintext is shown to the user once and cannot be recovered.
func (s *Store) CreateAPIToken(name string, expiresAt *time.Time) (string, *APIToken, error) {
	name = strings.TrimSpace(name)
	if name == "" {
		return "", nil, errors.New("name required")
	}
	var buf [32]byte
	if _, err := rand.Read(buf[:]); err != nil {
		return "", nil, err
	}
	raw := APITokenPrefix + base64.RawURLEncoding.EncodeToString(buf[:])
	prefix := raw[:len(APITokenPrefix)+4]
	hash := hashAPIToken(raw)
	id := newUUID()
	now := nowISO()

	var exp any
	var expStr *string
	if expiresAt != nil {
		v := expiresAt.UTC().Format(time.RFC3339)
		exp = v
		expStr = &v
	}
	if _, err := s.db.Exec(`
		INSERT INTO api_tokens(id, name, token_hash, token_prefix, created_at, expires_at)
		VALUES (?, ?, ?, ?, ?, ?)`, id, name, hash, prefix, now, exp); err != nil {
		return "", nil, err
	}
	return raw, &APIToken{
		ID:        id,
		Name:      name,
		Prefix:    prefix,
		CreatedAt: now,
		ExpiresAt: expStr,
	}, nil
}

func (s *Store) ListAPITokens() ([]APIToken, error) {
	rows, err := s.db.Query(`
		SELECT id, name, token_prefix, created_at, last_used_at, expires_at
		FROM api_tokens ORDER BY created_at DESC, id DESC`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := make([]APIToken, 0)
	for rows.Next() {
		var t APIToken
		var lastUsed, expires sql.NullString
		if err := rows.Scan(&t.ID, &t.Name, &t.Prefix, &t.CreatedAt, &lastUsed, &expires); err != nil {
			return nil, err
		}
		if lastUsed.Valid {
			v := lastUsed.String
			t.LastUsedAt = &v
		}
		if expires.Valid {
			v := expires.String
			t.ExpiresAt = &v
		}
		out = append(out, t)
	}
	return out, rows.Err()
}

func (s *Store) DeleteAPIToken(id string) (bool, error) {
	res, err := s.db.Exec(`DELETE FROM api_tokens WHERE id = ?`, id)
	if err != nil {
		return false, err
	}
	n, _ := res.RowsAffected()
	return n > 0, nil
}

// ValidateAPIToken checks the raw bearer token against the stored hash and
// records last_used_at (at most once per minute to keep writes rare).
func (s *Store) ValidateAPIToken(raw string) (bool, error) {
	if !strings.HasPrefix(raw, APITokenPrefix) {
		return false, nil
	}
	var id string
	var lastUsed, expires sql.NullString
	err := s.db.QueryRow(`
		SELECT id, last_used_at, expires_at FROM api_tokens WHERE token_hash = ?`,
		hashAPIToken(raw)).Scan(&id, &lastUsed, &expires)
	if errors.Is(err, sql.ErrNoRows) {
		return false, nil
	}
	if err != nil {
		return false, err
	}
	now := time.Now().UTC()
	if expires.Valid {
		if t, err := time.Parse(time.RFC3339, expires.String); err == nil && !now.Before(t) {
			return false, nil
		}
	}
	touch := true
	if lastUsed.Valid {
		if t, err := time.Parse(time.RFC3339, lastUsed.String); err == nil && now.Sub(t) < time.Minute {
			touch = false
		}
	}
	if touch {
		_, _ = s.db.Exec(`UPDATE api_tokens SET last_used_at = ? WHERE id = ?`,
			now.Format(time.RFC3339), id)
	}
	return true, nil
}
