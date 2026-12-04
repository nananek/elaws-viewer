package httpapi

import (
	"net/http"
	"strconv"
	"time"

	"github.com/nananek/elaws-viewer/server/internal/auth"
)

type loginRequest struct {
	Username string `json:"username"`
	Password string `json:"password"`
}

type userResponse struct {
	Username string `json:"username"`
}

func (s *Server) handleLogin(w http.ResponseWriter, r *http.Request) {
	if s.auth.Disabled {
		writeJSON(w, http.StatusOK, map[string]any{
			"token": "", "tokenType": "Bearer", "expiresAt": time.Now().UTC().Format(time.RFC3339),
			"user": userResponse{Username: "dev"},
		})
		return
	}
	ip := auth.RemoteIP(r, s.cfg.TrustedProxy)
	if ok, retry := s.auth.LoginAllowed(ip); !ok {
		w.Header().Set("Retry-After", strconv.Itoa(int(retry.Seconds())+1))
		writeError(w, http.StatusTooManyRequests, "rate_limited", "too many login attempts; try again later")
		return
	}
	req, err := decodeJSON[loginRequest](w, r)
	if err != nil {
		writeError(w, http.StatusBadRequest, "invalid_json", "invalid JSON body")
		return
	}
	if req.Username == "" || req.Password == "" {
		writeError(w, http.StatusBadRequest, "missing_credentials", "username and password are required")
		return
	}
	if !s.auth.CheckCredentials(req.Username, req.Password) {
		s.auth.RecordFailure(ip)
		writeError(w, http.StatusUnauthorized, "invalid_credentials", "invalid username or password")
		return
	}
	s.auth.RecordSuccess(ip)
	token, expires, err := s.auth.Tokens.Issue(req.Username)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "token_error", "could not create session")
		return
	}
	s.auth.SetCookie(w, r, token, expires)
	writeJSON(w, http.StatusOK, map[string]any{
		"token":     token,
		"tokenType": "Bearer",
		"expiresAt": expires.UTC().Format(time.RFC3339),
		"user":      userResponse{Username: req.Username},
	})
}

func (s *Server) handleMe(w http.ResponseWriter, r *http.Request) {
	name := principal(r)
	writeJSON(w, http.StatusOK, map[string]any{
		"user":         userResponse{Username: name},
		"authDisabled": s.auth.Disabled,
	})
}

func (s *Server) handleLogout(w http.ResponseWriter, r *http.Request) {
	if token := auth.TokenFromRequest(r); token != "" {
		s.auth.Tokens.Revoke(token)
	}
	s.auth.ClearCookie(w, r)
	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}
