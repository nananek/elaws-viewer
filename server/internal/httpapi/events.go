package httpapi

import (
	"encoding/json"
	"net/http"
	"time"

	"github.com/nananek/elaws-viewer/server/internal/events"
)

func (s *Server) handleEvents(w http.ResponseWriter, r *http.Request) {
	flusher, ok := w.(http.Flusher)
	if !ok {
		writeError(w, http.StatusInternalServerError, "sse_unsupported", "streaming unsupported")
		return
	}
	w.Header().Set("Content-Type", "text/event-stream; charset=utf-8")
	w.Header().Set("Cache-Control", "no-cache, no-transform")
	w.Header().Set("Connection", "keep-alive")
	w.Header().Set("X-Accel-Buffering", "no")
	w.WriteHeader(http.StatusOK)

	tabs, err := s.store.ListTabs()
	if err != nil {
		return
	}
	initial := make([]events.Tab, len(tabs))
	for i, t := range tabs {
		initial[i] = events.Tab{LawID: t.LawID, Title: t.Title}
	}
	writeSSE(w, flusher, events.ChangeEvent{Resource: "tabs", Tabs: initial, ClientID: nil})

	ch, cancel := s.bus.Subscribe()
	defer cancel()
	ticker := time.NewTicker(30 * time.Second)
	defer ticker.Stop()

	for {
		select {
		case <-r.Context().Done():
			return
		case ev := <-ch:
			if !writeSSE(w, flusher, ev) {
				return
			}
		case <-ticker.C:
			_, _ = w.Write([]byte("event: ping\ndata: \n\n"))
			flusher.Flush()
		}
	}
}

func writeSSE(w http.ResponseWriter, flusher http.Flusher, ev events.ChangeEvent) bool {
	raw, err := json.Marshal(ev)
	if err != nil {
		return true
	}
	if _, err := w.Write([]byte("event: change\ndata: " + string(raw) + "\n\n")); err != nil {
		return false
	}
	flusher.Flush()
	return true
}
