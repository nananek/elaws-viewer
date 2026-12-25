package httpapi

import (
	"bytes"
	"encoding/json"
	"io"
	"log"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"testing"
	"time"

	"github.com/nananek/elaws-viewer/server/internal/auth"
	"github.com/nananek/elaws-viewer/server/internal/backup"
	"github.com/nananek/elaws-viewer/server/internal/config"
	"github.com/nananek/elaws-viewer/server/internal/egov"
	"github.com/nananek/elaws-viewer/server/internal/events"
	"github.com/nananek/elaws-viewer/server/internal/store"
)

func newTestServer(t *testing.T, disabled bool) (*httptest.Server, *store.Store) {
	t.Helper()
	dir := t.TempDir()
	st, err := store.Open(filepath.Join(dir, "test.db"))
	if err != nil {
		t.Fatal(err)
	}
	hash, err := auth.HashPassword("pw")
	if err != nil {
		t.Fatal(err)
	}
	cfg := config.Config{
		AppVersion: "test", Username: "me", PasswordHash: hash,
		SessionSecret: "test-secret", TokenTTL: time.Hour,
		AuthDisabled: disabled, DataDir: dir, DBPath: filepath.Join(dir, "test.db"),
		WebDir: filepath.Join(dir, "web"), BackupKeepDays: 14,
	}
	tokens := auth.NewTokenManager(cfg.SessionSecret, cfg.PasswordHash, cfg.TokenTTL)
	svc := auth.NewService(cfg.Username, cfg.PasswordHash, tokens, cfg.AuthDisabled)
	svc.SetAPIKeys(st)
	srv := New(cfg, st, egov.NewClient(), svc, events.NewBus(), backup.New(st, dir, 14), log.New(io.Discard, "", 0))
	ts := httptest.NewServer(srv.Handler())
	t.Cleanup(func() { ts.Close(); _ = st.Close() })
	return ts, st
}

func TestHealthAndAuth(t *testing.T) {
	ts, _ := newTestServer(t, false)

	res, err := http.Get(ts.URL + "/api/v1/health")
	if err != nil {
		t.Fatal(err)
	}
	if res.StatusCode != 200 {
		t.Fatalf("health status %d", res.StatusCode)
	}
	res.Body.Close()

	// Protected route without credentials.
	res, err = http.Get(ts.URL + "/api/v1/laws")
	if err != nil {
		t.Fatal(err)
	}
	if res.StatusCode != http.StatusUnauthorized {
		t.Fatalf("laws without auth: %d", res.StatusCode)
	}
	res.Body.Close()

	// Wrong password.
	body, _ := json.Marshal(map[string]string{"username": "me", "password": "nope"})
	res, err = http.Post(ts.URL+"/api/v1/auth/login", "application/json", bytes.NewReader(body))
	if err != nil {
		t.Fatal(err)
	}
	if res.StatusCode != http.StatusUnauthorized {
		t.Fatalf("wrong password: %d", res.StatusCode)
	}
	res.Body.Close()

	// Correct password.
	body, _ = json.Marshal(map[string]string{"username": "me", "password": "pw"})
	res, err = http.Post(ts.URL+"/api/v1/auth/login", "application/json", bytes.NewReader(body))
	if err != nil {
		t.Fatal(err)
	}
	var login struct {
		Token string `json:"token"`
	}
	_ = json.NewDecoder(res.Body).Decode(&login)
	res.Body.Close()
	if res.StatusCode != 200 || login.Token == "" {
		t.Fatalf("login: status=%d token=%q", res.StatusCode, login.Token)
	}

	req, _ := http.NewRequest(http.MethodGet, ts.URL+"/api/v1/laws", nil)
	req.Header.Set("Authorization", "Bearer "+login.Token)
	res, err = http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	if res.StatusCode != 200 {
		t.Fatalf("laws with token: %d", res.StatusCode)
	}
	res.Body.Close()
}

func TestSelectionRoundTrip(t *testing.T) {
	ts, _ := newTestServer(t, true)

	payload := map[string]any{
		"lawNo": "L", "style": 0, "row": 1, "startIndexInRow": 0,
		"startAnchor": "条1/項1/文1", "endAnchor": "条1/項1/文1",
		"startString": "善管注意", "startStringOccurrenceIndex": 0,
	}
	body, _ := json.Marshal(payload)
	res, err := http.Post(ts.URL+"/api/v1/selections", "application/json", bytes.NewReader(body))
	if err != nil {
		t.Fatal(err)
	}
	if res.StatusCode != http.StatusCreated {
		raw, _ := io.ReadAll(res.Body)
		t.Fatalf("create selection: %d %s", res.StatusCode, raw)
	}
	var created struct {
		UUID string `json:"uuid"`
	}
	_ = json.NewDecoder(res.Body).Decode(&created)
	res.Body.Close()
	if created.UUID == "" {
		t.Fatal("missing uuid")
	}

	res, err = http.Get(ts.URL + "/api/v1/laws/DOES_NOT_EXIST/selections")
	if err != nil {
		t.Fatal(err)
	}
	if res.StatusCode != 200 {
		t.Fatalf("list selections: %d", res.StatusCode)
	}
	res.Body.Close()
}
