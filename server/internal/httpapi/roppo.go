package httpapi

import (
	"errors"
	"net/http"

	"github.com/nananek/elaws-viewer/server/internal/model"
	"github.com/nananek/elaws-viewer/server/internal/store"
)

type ensureRoppoSetsRequest struct {
	Sets []*model.RoppoSet `json:"sets"`
}

type createRoppoSetRequest struct {
	Name string `json:"name"`
}

type replaceRoppoSetRequest struct {
	Name   string              `json:"name"`
	Groups []*model.RoppoGroup `json:"groups"`
}

func (s *Server) handleListRoppoSets(w http.ResponseWriter, r *http.Request) {
	sets, err := s.store.ListRoppoSets()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"count": len(sets), "sets": sets})
}

// handleEnsureRoppoSets applies the built-in official lists. The request is
// idempotent and is sent by the client on startup so the exam-year list lives
// in one place (the official data file) rather than being duplicated in Go.
func (s *Server) handleEnsureRoppoSets(w http.ResponseWriter, r *http.Request) {
	req, err := decodeJSON[ensureRoppoSetsRequest](w, r)
	if err != nil || len(req.Sets) == 0 {
		writeError(w, http.StatusBadRequest, "invalid", "sets required")
		return
	}
	if err := s.store.EnsureRoppoSets(req.Sets); err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	s.publish("roppoSets", nil, clientID(r))
	sets, err := s.store.ListRoppoSets()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"count": len(sets), "sets": sets})
}

func (s *Server) handleCreateRoppoSet(w http.ResponseWriter, r *http.Request) {
	req, err := decodeJSON[createRoppoSetRequest](w, r)
	if err != nil || req.Name == "" {
		writeError(w, http.StatusBadRequest, "invalid", "name required")
		return
	}
	set, err := s.store.CreateRoppoSet(req.Name)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	s.publish("roppoSets", nil, clientID(r))
	writeJSON(w, http.StatusCreated, map[string]any{"set": set})
}

func (s *Server) handleReplaceRoppoSet(w http.ResponseWriter, r *http.Request) {
	req, err := decodeJSON[replaceRoppoSetRequest](w, r)
	if err != nil || req.Name == "" {
		writeError(w, http.StatusBadRequest, "invalid", "name required")
		return
	}
	set, err := s.store.ReplaceRoppoSet(r.PathValue("uuid"), req.Name, req.Groups)
	if err != nil {
		switch {
		case errors.Is(err, store.ErrRoppoReadOnly):
			writeError(w, http.StatusForbidden, "read_only", err.Error())
		case errors.Is(err, store.ErrRoppoNotFound):
			writeError(w, http.StatusNotFound, "not_found", err.Error())
		default:
			writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		}
		return
	}
	s.publish("roppoSets", nil, clientID(r))
	writeJSON(w, http.StatusOK, map[string]any{"set": set})
}

func (s *Server) handleDeleteRoppoSet(w http.ResponseWriter, r *http.Request) {
	err := s.store.DeleteRoppoSet(r.PathValue("uuid"))
	if err != nil {
		switch {
		case errors.Is(err, store.ErrRoppoReadOnly):
			writeError(w, http.StatusForbidden, "read_only", err.Error())
		case errors.Is(err, store.ErrRoppoNotFound):
			writeError(w, http.StatusNotFound, "not_found", err.Error())
		default:
			writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		}
		return
	}
	s.publish("roppoSets", nil, clientID(r))
	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}
