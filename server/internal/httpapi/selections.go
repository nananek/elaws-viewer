package httpapi

import (
	"encoding/json"
	"net/http"

	"github.com/nananek/elaws-viewer/server/internal/model"
	"github.com/nananek/elaws-viewer/server/internal/store"
)

func (s *Server) handleListSelections(w http.ResponseWriter, r *http.Request) {
	lawID := r.PathValue("lawId")
	lawNo, err := s.store.LawNumByFilename(lawID)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	if lawNo == "" {
		writeJSON(w, http.StatusOK, map[string]any{"lawNum": nil, "count": 0, "selections": []model.Selection{}})
		return
	}
	items, err := s.store.ListSelectionsForLaw(lawNo)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"lawNum": lawNo, "count": len(items), "selections": items})
}

type createSelectionRequest struct {
	LawNo                      *string `json:"lawNo"`
	Style                      *int    `json:"style"`
	Row                        *int    `json:"row"`
	StartIndexInRow            *int    `json:"startIndexInRow"`
	StartAnchor                *string `json:"startAnchor"`
	EndAnchor                  *string `json:"endAnchor"`
	StartString                *string `json:"startString"`
	StartStringOccurrenceIndex *int    `json:"startStringOccurrenceIndex"`
	EndString                  *string `json:"endString"`
	Notes                      *string `json:"notes"`
}

func (s *Server) handleCreateSelection(w http.ResponseWriter, r *http.Request) {
	req, err := decodeJSON[createSelectionRequest](w, r)
	if err != nil {
		writeError(w, http.StatusBadRequest, "invalid_json", "invalid JSON body")
		return
	}
	if req.LawNo == nil || *req.LawNo == "" || req.Style == nil || req.StartAnchor == nil ||
		req.EndAnchor == nil || req.StartString == nil {
		writeError(w, http.StatusBadRequest, "invalid", "lawNo, style, startAnchor, endAnchor and startString are required")
		return
	}
	in := store.SelectionInput{
		LawNo: *req.LawNo, Style: *req.Style,
		StartAnchor: *req.StartAnchor, EndAnchor: *req.EndAnchor, StartString: *req.StartString,
		EndString: req.EndString, Notes: req.Notes,
	}
	if req.Row != nil {
		in.Row = *req.Row
	}
	if req.StartIndexInRow != nil {
		in.StartIndexInRow = *req.StartIndexInRow
	}
	if req.StartStringOccurrenceIndex != nil {
		in.StartStringOccurrenceIndex = *req.StartStringOccurrenceIndex
	}
	uuid, err := s.store.CreateSelection(in)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	s.publish("selections", &in.LawNo, clientID(r))
	writeJSON(w, http.StatusCreated, map[string]string{"uuid": uuid})
}

type patchSelectionRequest struct {
	Notes json.RawMessage `json:"notes"`
	Style *int            `json:"style"`
}

func (s *Server) handlePatchSelection(w http.ResponseWriter, r *http.Request) {
	req, err := decodeJSON[patchSelectionRequest](w, r)
	if err != nil {
		writeError(w, http.StatusBadRequest, "invalid_json", "invalid JSON body")
		return
	}
	hasNotes := len(req.Notes) > 0
	if !hasNotes && req.Style == nil {
		writeError(w, http.StatusBadRequest, "invalid", "either notes or style required")
		return
	}
	uuid := r.PathValue("uuid")
	found := true
	if hasNotes {
		var notes *string
		if string(req.Notes) != "null" {
			var v string
			if err := json.Unmarshal(req.Notes, &v); err != nil {
				writeError(w, http.StatusBadRequest, "invalid", "notes must be a string or null")
				return
			}
			notes = &v
		}
		ok, err := s.store.UpdateSelectionNotes(uuid, notes)
		if err != nil {
			writeError(w, http.StatusInternalServerError, "store_error", err.Error())
			return
		}
		found = found && ok
	}
	if req.Style != nil {
		ok, err := s.store.UpdateSelectionStyle(uuid, *req.Style)
		if err != nil {
			writeError(w, http.StatusInternalServerError, "store_error", err.Error())
			return
		}
		found = found && ok
	}
	if !found {
		writeError(w, http.StatusNotFound, "not_found", "selection not found")
		return
	}
	s.publish("selections", nil, clientID(r))
	writeJSON(w, http.StatusOK, map[string]any{"uuid": uuid, "updated": true})
}

func (s *Server) handleDeleteSelection(w http.ResponseWriter, r *http.Request) {
	uuid := r.PathValue("uuid")
	ok, err := s.store.SoftDeleteSelection(uuid)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	if !ok {
		writeError(w, http.StatusNotFound, "not_found", "selection not found")
		return
	}
	s.publish("selections", nil, clientID(r))
	writeJSON(w, http.StatusOK, map[string]any{"uuid": uuid, "deleted": true})
}
