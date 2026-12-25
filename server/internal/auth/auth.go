package auth

import (
	"crypto/subtle"
	"net"
	"net/http"
	"strings"
	"sync"
	"time"
)

const SessionCookie = "elaws_session"

type APIKeyValidator interface {
	ValidateAPIToken(raw string) (bool, error)
}

type Service struct {
	Username     string
	PasswordHash string
	Tokens       *TokenManager
	Disabled     bool
	APIKeys      APIKeyValidator
	limiter      *loginLimiter
}

func NewService(username, passwordHash string, tokens *TokenManager, disabled bool) *Service {
	return &Service{
		Username:     username,
		PasswordHash: passwordHash,
		Tokens:       tokens,
		Disabled:     disabled,
		limiter:      newLoginLimiter(5, 5*time.Minute),
	}
}

// SetAPIKeys enables long-lived API token validation for Bearer requests.
func (s *Service) SetAPIKeys(v APIKeyValidator) { s.APIKeys = v }

// ValidateBearerToken validates either a compact session token or a stored
// long-lived API token (recognized by its prefix).
func (s *Service) ValidateBearerToken(token string) (string, error) {
	if s.Disabled {
		return "dev", nil
	}
	if s.APIKeys != nil && strings.HasPrefix(token, "elaws_pat_") {
		ok, err := s.APIKeys.ValidateAPIToken(token)
		if err != nil {
			return "", err
		}
		if !ok {
			return "", ErrInvalidToken
		}
		return s.Username, nil
	}
	return s.Tokens.Validate(token)
}

// CheckCredentials compares both values in constant time. The username compare
// also avoids leaking whether only the password was wrong.
func (s *Service) CheckCredentials(username, password string) bool {
	userOK := subtle.ConstantTimeCompare([]byte(username), []byte(s.Username)) == 1
	passOK := VerifyPassword(s.PasswordHash, password)
	return userOK && passOK
}

func (s *Service) LoginAllowed(remote string) (bool, time.Duration) {
	return s.limiter.Allowed(remote)
}

func (s *Service) RecordFailure(remote string) { s.limiter.Failure(remote) }
func (s *Service) RecordSuccess(remote string) { s.limiter.Success(remote) }

// Principal resolves the caller from (in order) the Authorization header,
// the session cookie, or — for EventSource only — the `token` query parameter.
func (s *Service) Principal(r *http.Request, allowQueryToken bool) (string, error) {
	if s.Disabled {
		return "dev", nil
	}
	if h := r.Header.Get("Authorization"); h != "" {
		scheme, token, ok := strings.Cut(h, " ")
		if ok && strings.EqualFold(scheme, "Bearer") && token != "" {
			return s.ValidateBearerToken(strings.TrimSpace(token))
		}
	}
	if c, err := r.Cookie(SessionCookie); err == nil && c.Value != "" {
		return s.Tokens.Validate(c.Value)
	}
	if allowQueryToken {
		if token := r.URL.Query().Get("token"); token != "" {
			return s.ValidateBearerToken(token)
		}
	}
	return "", ErrInvalidToken
}

func (s *Service) SetCookie(w http.ResponseWriter, r *http.Request, token string, expires time.Time) {
	http.SetCookie(w, &http.Cookie{
		Name:     SessionCookie,
		Value:    token,
		Path:     "/",
		HttpOnly: true,
		Secure:   isSecure(r),
		SameSite: http.SameSiteLaxMode,
		Expires:  expires,
		MaxAge:   int(time.Until(expires).Seconds()),
	})
}

func (s *Service) ClearCookie(w http.ResponseWriter, r *http.Request) {
	http.SetCookie(w, &http.Cookie{
		Name:     SessionCookie,
		Value:    "",
		Path:     "/",
		HttpOnly: true,
		Secure:   isSecure(r),
		SameSite: http.SameSiteLaxMode,
		MaxAge:   -1,
		Expires:  time.Unix(0, 0),
	})
}

// TokenFromRequest returns the bearer/cookie token (used by logout revocation).
func TokenFromRequest(r *http.Request) string {
	if h := r.Header.Get("Authorization"); h != "" {
		_, token, ok := strings.Cut(h, " ")
		if ok {
			return strings.TrimSpace(token)
		}
	}
	if c, err := r.Cookie(SessionCookie); err == nil {
		return c.Value
	}
	return ""
}

func isSecure(r *http.Request) bool {
	if r.TLS != nil {
		return true
	}
	return strings.EqualFold(r.Header.Get("X-Forwarded-Proto"), "https")
}

// RemoteIP uses the direct peer by default. X-Forwarded-For is only trusted
// when the operator opts in (ELAWS_TRUST_PROXY=1), otherwise a client could
// spoof the login-rate-limit bucket.
func RemoteIP(r *http.Request, trustProxy bool) string {
	if trustProxy {
		if xff := r.Header.Get("X-Forwarded-For"); xff != "" {
			if first, _, ok := strings.Cut(xff, ","); ok {
				return strings.TrimSpace(first)
			}
			return strings.TrimSpace(xff)
		}
	}
	host, _, err := net.SplitHostPort(r.RemoteAddr)
	if err != nil {
		return r.RemoteAddr
	}
	return host
}

type loginLimiter struct {
	mu       sync.Mutex
	max      int
	window   time.Duration
	attempts map[string]*loginAttempt
}

type loginAttempt struct {
	failures int
	until    time.Time
}

func newLoginLimiter(max int, window time.Duration) *loginLimiter {
	return &loginLimiter{max: max, window: window, attempts: make(map[string]*loginAttempt)}
}

func (l *loginLimiter) Allowed(key string) (bool, time.Duration) {
	l.mu.Lock()
	defer l.mu.Unlock()
	a := l.attempts[key]
	if a == nil {
		return true, 0
	}
	if time.Now().Before(a.until) {
		return false, time.Until(a.until)
	}
	if time.Since(a.until) > l.window {
		delete(l.attempts, key)
	}
	return true, 0
}

func (l *loginLimiter) Failure(key string) {
	l.mu.Lock()
	defer l.mu.Unlock()
	a := l.attempts[key]
	if a == nil {
		a = &loginAttempt{}
		l.attempts[key] = a
	}
	a.failures++
	if a.failures >= l.max {
		a.until = time.Now().Add(l.window)
		a.failures = 0
	}
}

func (l *loginLimiter) Success(key string) {
	l.mu.Lock()
	defer l.mu.Unlock()
	delete(l.attempts, key)
}
