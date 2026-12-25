package httpapi

import (
	"net/http"
	"strings"
	"time"
)

type createAPITokenRequest struct {
	Name          string `json:"name"`
	ExpiresInDays *int   `json:"expiresInDays"`
}

func (s *Server) handleListAPITokens(w http.ResponseWriter, r *http.Request) {
	tokens, err := s.store.ListAPITokens()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"count": len(tokens), "tokens": tokens})
}

func (s *Server) handleCreateAPIToken(w http.ResponseWriter, r *http.Request) {
	req, err := decodeJSON[createAPITokenRequest](w, r)
	if err != nil {
		writeError(w, http.StatusBadRequest, "invalid_json", "invalid JSON body")
		return
	}
	name := strings.TrimSpace(req.Name)
	if name == "" {
		writeError(w, http.StatusBadRequest, "invalid", "name is required")
		return
	}
	if len([]rune(name)) > 100 {
		writeError(w, http.StatusBadRequest, "invalid", "name is too long")
		return
	}
	var expiresAt *time.Time
	if req.ExpiresInDays != nil {
		days := *req.ExpiresInDays
		if days < 1 || days > 3650 {
			writeError(w, http.StatusBadRequest, "invalid", "expiresInDays must be between 1 and 3650")
			return
		}
		t := time.Now().UTC().Add(time.Duration(days) * 24 * time.Hour)
		expiresAt = &t
	}
	raw, token, err := s.store.CreateAPIToken(name, expiresAt)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	writeJSON(w, http.StatusCreated, map[string]any{
		"token":    raw,
		"apiToken": token,
	})
}

func (s *Server) handleDeleteAPIToken(w http.ResponseWriter, r *http.Request) {
	ok, err := s.store.DeleteAPIToken(r.PathValue("id"))
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	if !ok {
		writeError(w, http.StatusNotFound, "not_found", "token not found")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"deleted": true})
}
