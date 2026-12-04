package httpapi

import (
	"net/http"
	"strconv"
)

func (s *Server) handleListTags(w http.ResponseWriter, r *http.Request) {
	entities, err := s.store.ListTagEntities()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	lawNo := r.URL.Query().Get("lawNo")
	if lawNo == "" {
		writeJSON(w, http.StatusOK, map[string]any{"tagEntities": entities})
		return
	}
	tags, err := s.store.ListTagsForLaw(lawNo)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"tagEntities": entities, "tags": tags})
}

type patchTagRequest struct {
	Title *string `json:"title"`
}

func (s *Server) handlePatchTagEntity(w http.ResponseWriter, r *http.Request) {
	tagNumber, err := strconv.Atoi(r.PathValue("tagNumber"))
	if err != nil {
		writeError(w, http.StatusBadRequest, "invalid", "tagNumber must be an integer")
		return
	}
	req, err := decodeJSON[patchTagRequest](w, r)
	if err != nil || req.Title == nil || *req.Title == "" {
		writeError(w, http.StatusBadRequest, "invalid", "title required")
		return
	}
	ok, err := s.store.UpdateTagEntityTitle(tagNumber, *req.Title)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	if !ok {
		writeError(w, http.StatusNotFound, "not_found", "tag not found")
		return
	}
	s.publish("tags", nil, clientID(r))
	writeJSON(w, http.StatusOK, map[string]any{"updated": true})
}

type createTagRequest struct {
	LawNo     *string `json:"lawNo"`
	Anchor    *string `json:"anchor"`
	TagNumber *int    `json:"tagNumber"`
}

func (s *Server) handleCreateTag(w http.ResponseWriter, r *http.Request) {
	req, err := decodeJSON[createTagRequest](w, r)
	if err != nil || req.LawNo == nil || req.Anchor == nil || req.TagNumber == nil {
		writeError(w, http.StatusBadRequest, "invalid", "lawNo, anchor and tagNumber are required")
		return
	}
	uuid, err := s.store.CreateTag(*req.LawNo, *req.Anchor, *req.TagNumber)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	s.publish("tags", nil, clientID(r))
	writeJSON(w, http.StatusCreated, map[string]string{"uuid": uuid})
}

func (s *Server) handleDeleteTag(w http.ResponseWriter, r *http.Request) {
	ok, err := s.store.SoftDeleteTag(r.PathValue("uuid"))
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	if !ok {
		writeError(w, http.StatusNotFound, "not_found", "tag not found")
		return
	}
	s.publish("tags", nil, clientID(r))
	writeJSON(w, http.StatusOK, map[string]any{"deleted": true})
}
