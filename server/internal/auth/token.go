package auth

import (
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"encoding/base64"
	"encoding/json"
	"errors"
	"strings"
	"sync"
	"time"
)

var (
	ErrInvalidToken = errors.New("invalid token")
	ErrExpiredToken = errors.New("expired token")
)

type tokenPayload struct {
	Sub string `json:"sub"`
	Iat int64  `json:"iat"`
	Exp int64  `json:"exp"`
	JTI string `json:"jti"`
}

// TokenManager issues and validates compact HMAC-signed bearer tokens.
// The payload is readable (it only contains the username and times); the
// signature prevents forgery. This is intentionally not a JWT library.
type TokenManager struct {
	secret  []byte
	ttl     time.Duration
	mu      sync.Mutex
	revoked map[string]int64 // jti -> expiry (unix)
}

func NewTokenManager(secret string, passwordHash string, ttl time.Duration) *TokenManager {
	if secret == "" {
		// Derive a stable secret from the password hash so tokens survive a
		// restart even when ELAWS_SESSION_SECRET is not set. Rotating the
		// password invalidates every existing token, which is desirable.
		sum := sha256.Sum256([]byte("elaws-session\x00" + passwordHash))
		secret = base64.RawURLEncoding.EncodeToString(sum[:])
	}
	return &TokenManager{
		secret:  []byte(secret),
		ttl:     ttl,
		revoked: make(map[string]int64),
	}
}

func (m *TokenManager) Issue(subject string) (string, time.Time, error) {
	now := time.Now()
	exp := now.Add(m.ttl)
	jti, err := randomID(16)
	if err != nil {
		return "", time.Time{}, err
	}
	payload := tokenPayload{
		Sub: subject,
		Iat: now.Unix(),
		Exp: exp.Unix(),
		JTI: jti,
	}
	raw, err := json.Marshal(payload)
	if err != nil {
		return "", time.Time{}, err
	}
	body := base64.RawURLEncoding.EncodeToString(raw)
	sig := m.sign(body)
	return body + "." + sig, exp, nil
}

func (m *TokenManager) Validate(token string) (string, error) {
	body, sig, ok := strings.Cut(token, ".")
	if !ok || body == "" || sig == "" {
		return "", ErrInvalidToken
	}
	if !hmac.Equal([]byte(sig), []byte(m.sign(body))) {
		return "", ErrInvalidToken
	}
	raw, err := base64.RawURLEncoding.DecodeString(body)
	if err != nil {
		return "", ErrInvalidToken
	}
	var payload tokenPayload
	if err := json.Unmarshal(raw, &payload); err != nil {
		return "", ErrInvalidToken
	}
	if payload.Sub == "" || payload.Exp == 0 {
		return "", ErrInvalidToken
	}
	if time.Now().Unix() >= payload.Exp {
		return "", ErrExpiredToken
	}
	m.mu.Lock()
	_, revoked := m.revoked[payload.JTI]
	m.mu.Unlock()
	if revoked {
		return "", ErrInvalidToken
	}
	return payload.Sub, nil
}

func (m *TokenManager) Revoke(token string) {
	body, _, ok := strings.Cut(token, ".")
	if !ok {
		return
	}
	raw, err := base64.RawURLEncoding.DecodeString(body)
	if err != nil {
		return
	}
	var payload tokenPayload
	if err := json.Unmarshal(raw, &payload); err != nil || payload.JTI == "" {
		return
	}
	m.mu.Lock()
	m.revoked[payload.JTI] = payload.Exp
	m.pruneLocked()
	m.mu.Unlock()
}

func (m *TokenManager) pruneLocked() {
	now := time.Now().Unix()
	for jti, exp := range m.revoked {
		if exp < now {
			delete(m.revoked, jti)
		}
	}
}

func (m *TokenManager) sign(body string) string {
	mac := hmac.New(sha256.New, m.secret)
	mac.Write([]byte(body))
	return base64.RawURLEncoding.EncodeToString(mac.Sum(nil))
}

func randomID(n int) (string, error) {
	b := make([]byte, n)
	if _, err := rand.Read(b); err != nil {
		return "", err
	}
	return base64.RawURLEncoding.EncodeToString(b), nil
}
