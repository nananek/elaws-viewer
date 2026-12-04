package httpapi

import (
	"net/http"

	"github.com/nananek/elaws-viewer/server/internal/store"
)

func (s *Server) handleListBookmarks(w http.ResponseWriter, r *http.Request) {
	lawNo := r.URL.Query().Get("lawNo")
	var (
		items []any
		err   error
	)
	if lawNo != "" {
		list, e := s.store.ListBookmarksForLaw(lawNo)
		err = e
		items = make([]any, len(list))
		for i := range list {
			items[i] = list[i]
		}
	} else {
		list, e := s.store.ListBookmarks()
		err = e
		items = make([]any, len(list))
		for i := range list {
			items[i] = list[i]
		}
	}
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"count": len(items), "bookmarks": items})
}

type createBookmarkRequest struct {
	LawNo    *string `json:"lawNo"`
	Filepath *string `json:"filepath"`
	Anchor   *string `json:"anchor"`
	Row      *int    `json:"row"`
	Title    *string `json:"title"`
	Notes    *string `json:"notes"`
	Order    *int    `json:"order"`
}

func (s *Server) handleCreateBookmark(w http.ResponseWriter, r *http.Request) {
	req, err := decodeJSON[createBookmarkRequest](w, r)
	if err != nil {
		writeError(w, http.StatusBadRequest, "invalid_json", "invalid JSON body")
		return
	}
	if req.LawNo == nil || *req.LawNo == "" || req.Anchor == nil || req.Title == nil {
		writeError(w, http.StatusBadRequest, "invalid", "lawNo, anchor and title are required")
		return
	}
	in := store.BookmarkInput{LawNo: *req.LawNo, Anchor: *req.Anchor, Title: *req.Title, Notes: req.Notes}
	if req.Filepath != nil {
		in.Filepath = *req.Filepath
	}
	if req.Row != nil {
		in.Row = *req.Row
	}
	if req.Order != nil {
		in.Order = *req.Order
	}
	uuid, err := s.store.CreateBookmark(in)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	s.publish("bookmarks", nil, clientID(r))
	writeJSON(w, http.StatusCreated, map[string]string{"uuid": uuid})
}

func (s *Server) handleDeleteBookmark(w http.ResponseWriter, r *http.Request) {
	uuid := r.PathValue("uuid")
	ok, err := s.store.SoftDeleteBookmark(uuid)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	if !ok {
		writeError(w, http.StatusNotFound, "not_found", "bookmark not found")
		return
	}
	s.publish("bookmarks", nil, clientID(r))
	writeJSON(w, http.StatusOK, map[string]any{"deleted": true})
}
