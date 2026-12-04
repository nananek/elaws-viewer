package httpapi

import (
	"net/http"
)

func (s *Server) handleListFolders(w http.ResponseWriter, r *http.Request) {
	folders, err := s.store.ListFolders()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"count": len(folders), "folders": folders})
}

type createFolderRequest struct {
	Title      *string `json:"title"`
	ParentUUID *string `json:"parentUuid"`
	Order      *int    `json:"order"`
}

func (s *Server) handleCreateFolder(w http.ResponseWriter, r *http.Request) {
	req, err := decodeJSON[createFolderRequest](w, r)
	if err != nil || req.Title == nil || *req.Title == "" {
		writeError(w, http.StatusBadRequest, "invalid", "title required")
		return
	}
	order := 0
	if req.Order != nil {
		order = *req.Order
	}
	folder, err := s.store.CreateFolder(*req.Title, req.ParentUUID, order)
	if err != nil {
		writeError(w, http.StatusBadRequest, "invalid", err.Error())
		return
	}
	s.publish("folders", nil, clientID(r))
	writeJSON(w, http.StatusCreated, map[string]any{"folder": folder})
}

type renameFolderRequest struct {
	Title *string `json:"title"`
}

func (s *Server) handleRenameFolder(w http.ResponseWriter, r *http.Request) {
	req, err := decodeJSON[renameFolderRequest](w, r)
	if err != nil || req.Title == nil || *req.Title == "" {
		writeError(w, http.StatusBadRequest, "invalid", "title required")
		return
	}
	if err := s.store.RenameFolder(r.PathValue("uuid"), *req.Title); err != nil {
		writeError(w, http.StatusNotFound, "not_found", err.Error())
		return
	}
	s.publish("folders", nil, clientID(r))
	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}

func (s *Server) handleDeleteFolder(w http.ResponseWriter, r *http.Request) {
	if err := s.store.SoftDeleteFolder(r.PathValue("uuid")); err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	s.publish("folders", nil, clientID(r))
	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}
