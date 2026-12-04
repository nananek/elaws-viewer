package httpapi

import (
	"net/http"

	"github.com/nananek/elaws-viewer/server/internal/events"
	"github.com/nananek/elaws-viewer/server/internal/model"
)

func (s *Server) handleGetTabs(w http.ResponseWriter, r *http.Request) {
	tabs, err := s.store.ListTabs()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"tabs": tabs})
}

type putTabsRequest struct {
	Tabs *[]model.UserTab `json:"tabs"`
}

func (s *Server) handlePutTabs(w http.ResponseWriter, r *http.Request) {
	req, err := decodeJSON[putTabsRequest](w, r)
	if err != nil || req.Tabs == nil {
		writeError(w, http.StatusBadRequest, "invalid", "tabs is required")
		return
	}
	tabs := *req.Tabs
	if len(tabs) > 200 {
		writeError(w, http.StatusBadRequest, "invalid", "too many tabs")
		return
	}
	seen := make(map[string]struct{}, len(tabs))
	for _, t := range tabs {
		if t.LawID == "" {
			writeError(w, http.StatusBadRequest, "invalid", "lawId is required")
			return
		}
		if _, ok := seen[t.LawID]; ok {
			writeError(w, http.StatusBadRequest, "invalid", "duplicate lawId: "+t.LawID)
			return
		}
		seen[t.LawID] = struct{}{}
	}
	if err := s.store.ReplaceTabs(tabs); err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	payload := make([]events.Tab, len(tabs))
	for i, t := range tabs {
		payload[i] = events.Tab{LawID: t.LawID, Title: t.Title}
	}
	cid := clientID(r)
	s.bus.Publish(events.ChangeEvent{Resource: "tabs", Tabs: payload, ClientID: cid})
	writeJSON(w, http.StatusOK, map[string]any{"ok": true, "count": len(tabs)})
}
