package httpapi

import (
	"net/http"
	"strings"
	"unicode/utf8"
)

func (s *Server) handleSearchGlobal(w http.ResponseWriter, r *http.Request) {
	q := strings.TrimSpace(r.URL.Query().Get("q"))
	if utf8.RuneCountInString(q) < 2 {
		writeJSON(w, http.StatusOK, map[string]any{"q": q, "count": 0, "hits": []any{}})
		return
	}
	hits, err := s.store.SearchGlobal(q, queryInt(r, "limit", 50))
	if err != nil {
		writeError(w, http.StatusInternalServerError, "search_error", err.Error())
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"q": q, "count": len(hits), "hits": hits})
}

func (s *Server) handleSearchInLaw(w http.ResponseWriter, r *http.Request) {
	q := strings.TrimSpace(r.URL.Query().Get("q"))
	if utf8.RuneCountInString(q) < 2 {
		writeJSON(w, http.StatusOK, map[string]any{"q": q, "count": 0, "hits": []any{}})
		return
	}
	hits, err := s.store.SearchInLaw(r.PathValue("lawId"), q, queryInt(r, "limit", 50))
	if err != nil {
		writeError(w, http.StatusInternalServerError, "search_error", err.Error())
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"q": q, "count": len(hits), "hits": hits})
}
