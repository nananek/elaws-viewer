package httpapi

import (
	"context"
	"crypto/rand"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"time"

	"github.com/nananek/elaws-viewer/server/internal/auth"
	"github.com/nananek/elaws-viewer/server/internal/backup"
	"github.com/nananek/elaws-viewer/server/internal/config"
	"github.com/nananek/elaws-viewer/server/internal/egov"
	"github.com/nananek/elaws-viewer/server/internal/events"
	"github.com/nananek/elaws-viewer/server/internal/store"
)

type Server struct {
	cfg    config.Config
	store  *store.Store
	egov   *egov.Client
	auth   *auth.Service
	bus    *events.Bus
	backup *backup.Manager
	logger *log.Logger
}

func New(cfg config.Config, st *store.Store, eg *egov.Client, svc *auth.Service, bus *events.Bus, bm *backup.Manager, logger *log.Logger) *Server {
	return &Server{cfg: cfg, store: st, egov: eg, auth: svc, bus: bus, backup: bm, logger: logger}
}

func (s *Server) Handler() http.Handler {
	api := http.NewServeMux()
	s.registerAPI(api, "/api")
	s.registerAPI(api, "/api/v1")

	root := http.NewServeMux()
	root.Handle("/api/", api)
	root.Handle("/api", api)
	root.Handle("/api/v1/", api)
	root.Handle("/api/v1", api)
	root.Handle("/mcp", s.requireMCPAuth(http.HandlerFunc(s.handleMCP)))
	root.HandleFunc("/", s.serveStatic)

	return s.withCommon(withGzip(root))
}

func (s *Server) withCommon(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		start := time.Now()
		reqID := r.Header.Get("X-Request-Id")
		if reqID == "" {
			reqID = newRequestID()
		}
		w.Header().Set("X-Request-Id", reqID)
		w.Header().Set("X-App-Version", s.cfg.AppVersion)
		w.Header().Set("X-API-Version", "1")
		w.Header().Set("X-Content-Type-Options", "nosniff")
		w.Header().Set("Referrer-Policy", "same-origin")
		w.Header().Set("X-Frame-Options", "DENY")
		w.Header().Set("Content-Security-Policy",
			"default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; "+
				"script-src 'self'; connect-src 'self'; worker-src 'self'; "+
				"base-uri 'self'; frame-ancestors 'none'")
		s.applyCORS(w, r)
		if r.Method == http.MethodOptions {
			w.WriteHeader(http.StatusNoContent)
			return
		}

		sw := &statusRecorder{ResponseWriter: w}
		defer func() {
			if rec := recover(); rec != nil {
				s.logger.Printf("[panic] %s %s: %v", r.Method, r.URL.Path, rec)
				writeError(sw, http.StatusInternalServerError, "internal", "internal server error")
			}
			s.logger.Printf("[http] %s %s %d %s", r.Method, r.URL.Path, statusOf(sw), time.Since(start).Round(time.Millisecond))
		}()
		next.ServeHTTP(sw, r)
	})
}

func (s *Server) applyCORS(w http.ResponseWriter, r *http.Request) {
	origin := r.Header.Get("Origin")
	if origin == "" {
		return
	}
	if len(s.cfg.AllowedOrigins) > 0 && !allowedOrigin(s.cfg.AllowedOrigins, origin) {
		return
	}
	w.Header().Set("Access-Control-Allow-Origin", origin)
	w.Header().Set("Access-Control-Allow-Credentials", "true")
	w.Header().Set("Access-Control-Allow-Methods", "GET, POST, PUT, PATCH, DELETE, OPTIONS")
	w.Header().Set("Access-Control-Allow-Headers", "Authorization, Content-Type, X-Client-Id, X-Request-Id, MCP-Protocol-Version, Mcp-Session-Id")
	w.Header().Set("Access-Control-Expose-Headers", "X-App-Version, X-API-Version, X-Request-Id")
	w.Header().Add("Vary", "Origin")
}

func allowedOrigin(allowed []string, origin string) bool {
	for _, a := range allowed {
		if a == "*" || a == origin {
			return true
		}
	}
	return false
}

func (s *Server) registerAPI(mux *http.ServeMux, prefix string) {
	pub := func(method, path string, h http.HandlerFunc) {
		mux.HandleFunc(method+" "+prefix+path, h)
	}
	pub(http.MethodGet, "/health", s.handleHealth)
	pub(http.MethodGet, "/version", s.handleVersion)
	pub(http.MethodPost, "/auth/login", s.handleLogin)

	protected := http.NewServeMux()
	s.registerProtected(protected, prefix)
	mux.Handle(prefix+"/", s.requireAuth(protected))
	mux.Handle(prefix, s.requireAuth(protected))
}

func (s *Server) registerProtected(mux *http.ServeMux, prefix string) {
	add := func(method, path string, h http.HandlerFunc) {
		mux.HandleFunc(method+" "+prefix+path, h)
	}
	add(http.MethodGet, "/auth/me", s.handleMe)
	add(http.MethodPost, "/auth/logout", s.handleLogout)

	add(http.MethodGet, "/tokens", s.handleListAPITokens)
	add(http.MethodPost, "/tokens", s.handleCreateAPIToken)
	add(http.MethodDelete, "/tokens/{id}", s.handleDeleteAPIToken)

	add(http.MethodGet, "/laws", s.handleListLaws)
	add(http.MethodGet, "/laws/search", s.handleSearchLaws)
	add(http.MethodGet, "/law-revisions/{key}", s.handleRevisions)
	add(http.MethodPost, "/laws/{lawId}/download", s.handleDownloadLaw)
	add(http.MethodGet, "/laws/{lawId}/body", s.handleLawBody)
	add(http.MethodGet, "/laws/{lawId}/meta", s.handleLawMeta)
	add(http.MethodDelete, "/laws/{lawId}", s.handleDeleteLaw)
	add(http.MethodPatch, "/laws/{filename}/parent", s.handleSetLawFolder)

	add(http.MethodGet, "/laws/{lawId}/selections", s.handleListSelections)
	add(http.MethodPost, "/selections", s.handleCreateSelection)
	add(http.MethodPatch, "/selections/{uuid}", s.handlePatchSelection)
	add(http.MethodDelete, "/selections/{uuid}", s.handleDeleteSelection)

	add(http.MethodGet, "/bookmarks", s.handleListBookmarks)
	add(http.MethodPost, "/bookmarks", s.handleCreateBookmark)
	add(http.MethodDelete, "/bookmarks/{uuid}", s.handleDeleteBookmark)

	add(http.MethodGet, "/tags", s.handleListTags)
	add(http.MethodPatch, "/tags/{tagNumber}", s.handlePatchTagEntity)
	add(http.MethodPost, "/tags/applications", s.handleCreateTag)
	add(http.MethodDelete, "/tags/applications/{uuid}", s.handleDeleteTag)

	add(http.MethodGet, "/folders", s.handleListFolders)
	add(http.MethodPost, "/folders", s.handleCreateFolder)
	add(http.MethodPatch, "/folders/{uuid}", s.handleRenameFolder)
	add(http.MethodDelete, "/folders/{uuid}", s.handleDeleteFolder)

	add(http.MethodGet, "/tabs", s.handleGetTabs)
	add(http.MethodPut, "/tabs", s.handlePutTabs)

	add(http.MethodGet, "/roppo-sets", s.handleListRoppoSets)
	add(http.MethodPost, "/roppo-sets/ensure", s.handleEnsureRoppoSets)
	add(http.MethodPost, "/roppo-sets", s.handleCreateRoppoSet)
	add(http.MethodPut, "/roppo-sets/{uuid}", s.handleReplaceRoppoSet)
	add(http.MethodDelete, "/roppo-sets/{uuid}", s.handleDeleteRoppoSet)

	add(http.MethodGet, "/events", s.handleEvents)
	add(http.MethodGet, "/search/global", s.handleSearchGlobal)
	add(http.MethodGet, "/search/in-law/{lawId}", s.handleSearchInLaw)
	add(http.MethodPost, "/backup", s.handleBackup)
	add(http.MethodGet, "/export", s.handleExport)
	add(http.MethodPost, "/import", s.handleImport)
}

type ctxKey string

const principalKey ctxKey = "principal"

func (s *Server) requireAuth(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if s.auth.Disabled {
			ctx := context.WithValue(r.Context(), principalKey, "dev")
			next.ServeHTTP(w, r.WithContext(ctx))
			return
		}
		allowQuery := strings.HasSuffix(r.URL.Path, "/events")
		principal, err := s.auth.Principal(r, allowQuery)
		if err != nil {
			writeError(w, http.StatusUnauthorized, "unauthorized", "authentication required")
			return
		}
		ctx := context.WithValue(r.Context(), principalKey, principal)
		next.ServeHTTP(w, r.WithContext(ctx))
	})
}

func principal(r *http.Request) string {
	v, _ := r.Context().Value(principalKey).(string)
	return v
}

func (s *Server) serveStatic(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodGet && r.Method != http.MethodHead {
		http.NotFound(w, r)
		return
	}
	clean := filepath.Clean(strings.TrimPrefix(r.URL.Path, "/"))
	if clean == "." {
		clean = "index.html"
	}
	full := filepath.Join(s.cfg.WebDir, clean)
	if !strings.HasPrefix(full, filepath.Clean(s.cfg.WebDir)+string(os.PathSeparator)) &&
		full != filepath.Join(s.cfg.WebDir, "index.html") {
		http.NotFound(w, r)
		return
	}
	if info, err := os.Stat(full); err == nil && !info.IsDir() {
		switch {
		case strings.HasPrefix(clean, "assets/"):
			w.Header().Set("Cache-Control", "public, max-age=31536000, immutable")
		case clean == "sw.js", clean == "registerSW.js", clean == "manifest.webmanifest":
			w.Header().Set("Cache-Control", "no-cache")
		}
		http.ServeFile(w, r, full)
		return
	}
	index := filepath.Join(s.cfg.WebDir, "index.html")
	if _, err := os.Stat(index); err != nil {
		writeError(w, http.StatusNotFound, "not_found", "web assets not built; run the Go API directly or build web/dist")
		return
	}
	w.Header().Set("Cache-Control", "no-cache")
	http.ServeFile(w, r, index)
}

func (s *Server) handleHealth(w http.ResponseWriter, r *http.Request) {
	writeJSON(w, http.StatusOK, map[string]any{
		"ok": true, "service": "elaws-viewer", "version": s.cfg.AppVersion,
		"time": time.Now().UTC().Format(time.RFC3339),
	})
}

func (s *Server) handleVersion(w http.ResponseWriter, r *http.Request) {
	writeJSON(w, http.StatusOK, map[string]string{"version": s.cfg.AppVersion})
}

func writeJSON(w http.ResponseWriter, status int, v any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(status)
	if err := json.NewEncoder(w).Encode(v); err != nil {
		log.Printf("[http] json encode: %v", err)
	}
}

func writeError(w http.ResponseWriter, status int, code, message string) {
	writeJSON(w, status, map[string]string{"error": message, "code": code})
}

func decodeJSON[T any](w http.ResponseWriter, r *http.Request) (T, error) {
	var zero T
	r.Body = http.MaxBytesReader(w, r.Body, 32<<20)
	dec := json.NewDecoder(r.Body)
	if err := dec.Decode(&zero); err != nil {
		return zero, err
	}
	if err := dec.Decode(&struct{}{}); err != io.EOF {
		return zero, errors.New("unexpected trailing JSON")
	}
	return zero, nil
}

func queryInt(r *http.Request, key string, fallback int) int {
	v := r.URL.Query().Get(key)
	if v == "" {
		return fallback
	}
	var n int
	if _, err := fmt.Sscanf(v, "%d", &n); err != nil {
		return fallback
	}
	return n
}

func newRequestID() string {
	var b [8]byte
	if _, err := rand.Read(b[:]); err != nil {
		return fmt.Sprintf("%d", time.Now().UnixNano())
	}
	return hex.EncodeToString(b[:])
}

// statusRecorder is used only for the request log.
type statusRecorder struct {
	http.ResponseWriter
	status int
}

func (r *statusRecorder) WriteHeader(status int) {
	r.status = status
	r.ResponseWriter.WriteHeader(status)
}

// Flush forwards to the underlying writer so SSE handlers keep working
// through the logging wrapper. Without this, the wrapper hides
// http.Flusher and handleEvents rejects the connection.
func (r *statusRecorder) Flush() {
	if f, ok := r.ResponseWriter.(http.Flusher); ok {
		f.Flush()
	}
}

// Unwrap lets http.ResponseController reach the original writer.
func (r *statusRecorder) Unwrap() http.ResponseWriter { return r.ResponseWriter }

func statusOf(w http.ResponseWriter) int {
	if sr, ok := w.(*statusRecorder); ok && sr.status != 0 {
		return sr.status
	}
	return http.StatusOK
}
