package httpapi

import (
	"encoding/json"
	"net/http"
	"time"

	"github.com/nananek/elaws-viewer/server/internal/store"
)

func (s *Server) handleBackup(w http.ResponseWriter, r *http.Request) {
	path, err := s.backup.Run()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "backup_error", err.Error())
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"ok": true, "path": path})
}

func (s *Server) handleExport(w http.ResponseWriter, r *http.Request) {
	bundle, err := s.store.ExportBundle()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "export_error", err.Error())
		return
	}
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.Header().Set("Content-Disposition", `attachment; filename="elaws-annotations-`+time.Now().Format("20060102")+`.json"`)
	writeJSON(w, http.StatusOK, bundle)
}

func (s *Server) handleImport(w http.ResponseWriter, r *http.Request) {
	var bundle store.Bundle
	r.Body = http.MaxBytesReader(w, r.Body, 64<<20)
	dec := json.NewDecoder(r.Body)
	if err := dec.Decode(&bundle); err != nil {
		writeError(w, http.StatusBadRequest, "invalid_json", "invalid JSON bundle")
		return
	}
	stats, err := s.store.ImportBundle(&bundle)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "import_error", err.Error())
		return
	}
	s.publish("selections", nil, clientID(r))
	s.publish("bookmarks", nil, clientID(r))
	s.publish("tags", nil, clientID(r))
	s.publish("folders", nil, clientID(r))
	writeJSON(w, http.StatusOK, map[string]any{"ok": true, "stats": stats})
}
