package httpapi

import (
	"errors"
	"net/http"
	"strings"

	"github.com/nananek/elaws-viewer/server/internal/egov"
	"github.com/nananek/elaws-viewer/server/internal/events"
	"github.com/nananek/elaws-viewer/server/internal/model"
	"github.com/nananek/elaws-viewer/server/internal/store"
)

var errLawNotDownloaded = errors.New("not downloaded")

func (s *Server) handleListLaws(w http.ResponseWriter, r *http.Request) {
	laws, err := s.store.ListDownloadedLaws()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"count": len(laws), "laws": laws})
}

func (s *Server) handleSearchLaws(w http.ResponseWriter, r *http.Request) {
	q := strings.TrimSpace(r.URL.Query().Get("q"))
	if q == "" {
		writeJSON(w, http.StatusOK, &egov.LawList{TotalCount: 0, Count: 0, Laws: []egov.LawListItem{}})
		return
	}
	data, err := s.egov.SearchLaws(r.Context(), egov.SearchParams{
		LawTitle: q,
		Limit:    queryInt(r, "limit", 30),
	})
	if err != nil {
		writeError(w, http.StatusBadGateway, "egov_error", err.Error())
		return
	}
	writeJSON(w, http.StatusOK, data)
}

func (s *Server) handleRevisions(w http.ResponseWriter, r *http.Request) {
	key := r.PathValue("key")
	data, err := s.egov.SearchLawRevisions(r.Context(), key)
	if err != nil {
		writeError(w, http.StatusBadGateway, "egov_error", err.Error())
		return
	}
	writeJSON(w, http.StatusOK, data)
}

func (s *Server) handleDownloadLaw(w http.ResponseWriter, r *http.Request) {
	temporary := r.URL.Query().Get("temporary") == "1"
	autoLatestValues, hasAutoLatest := r.URL.Query()["autoLatest"]
	autoLatest := hasAutoLatest && len(autoLatestValues) > 0 && autoLatestValues[0] == "1"
	lawID := r.PathValue("lawId")
	revisionID := r.URL.Query().Get("revisionId")
	target := lawID
	if revisionID != "" {
		target = revisionID
	}
	xmlData, err := s.egov.FetchLawXML(r.Context(), target)
	if err != nil {
		writeError(w, http.StatusBadGateway, "egov_error", err.Error())
		return
	}
	body, err := egov.ParseLawXML(xmlData)
	if err != nil {
		writeError(w, http.StatusBadGateway, "parse_error", err.Error())
		return
	}
	resolved := body.LawID
	if resolved == "" {
		resolved = lawID
	}
	var enforcement *string
	if body.EnforcementDate != "" {
		v := body.EnforcementDate
		enforcement = &v
	}
	if err := s.store.UpsertLawMeta(store.LawMeta{
		LawID: resolved, LawNum: body.LawNum, LawTitle: body.LawTitle, EnforcementDate: enforcement,
	}); err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	if err := s.store.StoreLawXML(resolved, []byte(xmlData)); err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	if err := s.store.StoreLawBody(resolved, body, egov.ParserVersion); err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	if err := s.store.ReindexLaw(resolved, body); err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	var uuid string
	if !temporary {
		uuid, err = s.store.UpsertDownloadedLaw(body.LawNum, body.LawTitle, "", resolved)
		if err != nil {
			writeError(w, http.StatusInternalServerError, "store_error", err.Error())
			return
		}
		if hasAutoLatest {
			if err := s.store.SetDownloadedLawAutoLatest(resolved, autoLatest); err != nil {
				writeError(w, http.StatusInternalServerError, "store_error", err.Error())
				return
			}
		}
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"lawId": resolved, "lawNum": body.LawNum, "lawTitle": body.LawTitle,
		"nodes": len(body.Nodes), "uuid": uuid, "temporary": temporary,
	})
}

type lawBodyResponse struct {
	*model.LawBody
	NodeCount int `json:"nodeCount"`
}

func (s *Server) handleLawBody(w http.ResponseWriter, r *http.Request) {
	lawID := r.PathValue("lawId")
	body, err := s.loadLawBody(lawID)
	if errors.Is(err, errLawNotDownloaded) {
		writeError(w, http.StatusNotFound, "not_downloaded", "not downloaded")
		return
	}
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	writeJSON(w, http.StatusOK, lawBodyResponse{LawBody: body, NodeCount: len(body.Nodes)})
}

// loadLawBody returns the cached parsed body, re-parsing from stored XML when
// the cache is missing or was produced by an older parser.
func (s *Server) loadLawBody(lawID string) (*model.LawBody, error) {
	body, err := s.store.LoadLawBody(lawID, egov.ParserVersion)
	if err != nil {
		return nil, err
	}
	if body != nil {
		return body, nil
	}
	xmlData, err := s.store.LoadLawXML(lawID)
	if err != nil {
		return nil, err
	}
	if len(xmlData) == 0 {
		return nil, errLawNotDownloaded
	}
	body, err = egov.ParseLawXML(string(xmlData))
	if err != nil {
		return nil, err
	}
	if err := s.store.StoreLawBody(lawID, body, egov.ParserVersion); err != nil {
		return nil, err
	}
	if err := s.store.ReindexLaw(lawID, body); err != nil {
		return nil, err
	}
	return body, nil
}

func (s *Server) handleLawMeta(w http.ResponseWriter, r *http.Request) {
	meta, err := s.store.GetLawMeta(r.PathValue("lawId"))
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	if meta == nil {
		writeError(w, http.StatusNotFound, "not_downloaded", "not downloaded")
		return
	}
	writeJSON(w, http.StatusOK, meta)
}

func (s *Server) handleDeleteLaw(w http.ResponseWriter, r *http.Request) {
	lawID := r.PathValue("lawId")
	ok, err := s.store.SoftDeleteDownloadedLaw(lawID)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "store_error", err.Error())
		return
	}
	if !ok {
		writeError(w, http.StatusNotFound, "not_found", "not found")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"ok": true, "lawId": lawID})
}

type setFolderRequest struct {
	Path *string `json:"path"`
}

func (s *Server) handleSetLawFolder(w http.ResponseWriter, r *http.Request) {
	req, err := decodeJSON[setFolderRequest](w, r)
	if err != nil || req.Path == nil {
		writeError(w, http.StatusBadRequest, "invalid", "path required")
		return
	}
	if err := s.store.SetLawFolder(r.PathValue("filename"), *req.Path); err != nil {
		writeError(w, http.StatusNotFound, "not_found", err.Error())
		return
	}
	s.publish("folders", nil, clientID(r))
	writeJSON(w, http.StatusOK, map[string]bool{"ok": true})
}

func clientID(r *http.Request) *string {
	v := r.Header.Get("X-Client-Id")
	if v == "" {
		return nil
	}
	return &v
}

func (s *Server) publish(resource string, lawNo *string, client *string) {
	s.bus.Publish(events.ChangeEvent{Resource: resource, LawNo: lawNo, ClientID: client})
}
