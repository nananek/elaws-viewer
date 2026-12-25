package httpapi

import (
	"bytes"
	"encoding/json"
	"io"
	"net/http"
	"strings"
	"testing"

	"github.com/nananek/elaws-viewer/server/internal/egov"
	"github.com/nananek/elaws-viewer/server/internal/model"
	"github.com/nananek/elaws-viewer/server/internal/store"
)

func loginAndToken(t *testing.T, baseURL string) string {
	t.Helper()
	body, _ := json.Marshal(map[string]string{"username": "me", "password": "pw"})
	res, err := http.Post(baseURL+"/api/v1/auth/login", "application/json", bytes.NewReader(body))
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	if res.StatusCode != http.StatusOK {
		t.Fatalf("login: %d", res.StatusCode)
	}
	var login struct {
		Token string `json:"token"`
	}
	if err := json.NewDecoder(res.Body).Decode(&login); err != nil {
		t.Fatal(err)
	}
	if login.Token == "" {
		t.Fatal("empty login token")
	}
	return login.Token
}

func postJSON(t *testing.T, url, bearer string, payload any) (*http.Response, []byte) {
	t.Helper()
	raw, err := json.Marshal(payload)
	if err != nil {
		t.Fatal(err)
	}
	req, err := http.NewRequest(http.MethodPost, url, bytes.NewReader(raw))
	if err != nil {
		t.Fatal(err)
	}
	req.Header.Set("Content-Type", "application/json")
	if bearer != "" {
		req.Header.Set("Authorization", "Bearer "+bearer)
	}
	res, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	body, _ := io.ReadAll(res.Body)
	return res, body
}

func TestAPITokenManagementAndMCPAuth(t *testing.T) {
	ts, st := newTestServer(t, false)
	login := loginAndToken(t, ts.URL)

	// Creating a token requires the normal session auth and returns plaintext once.
	res, body := postJSON(t, ts.URL+"/api/v1/tokens", login, map[string]any{"name": "MCP client"})
	if res.StatusCode != http.StatusCreated {
		t.Fatalf("create token: %d %s", res.StatusCode, body)
	}
	var created struct {
		Token    string         `json:"token"`
		APIToken store.APIToken `json:"apiToken"`
	}
	if err := json.Unmarshal(body, &created); err != nil {
		t.Fatal(err)
	}
	if !strings.HasPrefix(created.Token, store.APITokenPrefix) || created.APIToken.ID == "" {
		t.Fatalf("unexpected create response: %s", body)
	}

	// Listing must not expose the raw token.
	req, _ := http.NewRequest(http.MethodGet, ts.URL+"/api/v1/tokens", nil)
	req.Header.Set("Authorization", "Bearer "+login)
	res, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	listBody, _ := io.ReadAll(res.Body)
	res.Body.Close()
	if res.StatusCode != http.StatusOK {
		t.Fatalf("list tokens: %d", res.StatusCode)
	}
	if strings.Contains(string(listBody), created.Token) {
		t.Fatal("token list leaked the raw token")
	}
	if !strings.Contains(string(listBody), `"name":"MCP client"`) {
		t.Fatalf("token list missing name: %s", listBody)
	}

	// The API token works as a normal Bearer token.
	req, _ = http.NewRequest(http.MethodGet, ts.URL+"/api/v1/laws", nil)
	req.Header.Set("Authorization", "Bearer "+created.Token)
	res, err = http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	res.Body.Close()
	if res.StatusCode != http.StatusOK {
		t.Fatalf("laws with API token: %d", res.StatusCode)
	}

	// /mcp requires a Bearer token.
	res, _ = postJSON(t, ts.URL+"/mcp", "", map[string]any{"jsonrpc": "2.0", "id": 1, "method": "ping"})
	if res.StatusCode != http.StatusUnauthorized {
		t.Fatalf("/mcp without token: %d", res.StatusCode)
	}

	// initialize negotiates the client's requested protocol version.
	res, body = postJSON(t, ts.URL+"/mcp", created.Token, map[string]any{
		"jsonrpc": "2.0", "id": 1, "method": "initialize",
		"params": map[string]any{"protocolVersion": "2025-03-26", "capabilities": map[string]any{}, "clientInfo": map[string]any{"name": "test", "version": "1"}},
	})
	if res.StatusCode != http.StatusOK {
		t.Fatalf("mcp initialize: %d %s", res.StatusCode, body)
	}
	// initialize advertises read-only MCP tools.
	var initResp struct {
		Result struct {
			ProtocolVersion string `json:"protocolVersion"`
			Instructions    string `json:"instructions"`
			ServerInfo      struct {
				Name string `json:"name"`
			} `json:"serverInfo"`
		} `json:"result"`
	}
	if err := json.Unmarshal(body, &initResp); err != nil {
		t.Fatal(err)
	}
	if initResp.Result.ProtocolVersion != "2025-03-26" || initResp.Result.ServerInfo.Name != "elaws-viewer" {
		t.Fatalf("unexpected initialize result: %s", body)
	}
	if !strings.Contains(initResp.Result.Instructions, "参照を行う") || strings.Contains(initResp.Result.Instructions, "参照/更新") {
		t.Fatalf("unexpected initialize instructions: %s", body)
	}

	// Notifications are acknowledged with 202 and no body.
	res, body = postJSON(t, ts.URL+"/mcp", created.Token, map[string]any{
		"jsonrpc": "2.0", "method": "notifications/initialized",
	})
	if res.StatusCode != http.StatusAccepted || len(body) != 0 {
		t.Fatalf("notification: status=%d body=%q", res.StatusCode, body)
	}

	// tools/list advertises only read/law-fetch tools; write tools are hidden.
	res, body = postJSON(t, ts.URL+"/mcp", created.Token, map[string]any{
		"jsonrpc": "2.0", "id": 2, "method": "tools/list",
	})
	if res.StatusCode != http.StatusOK {
		t.Fatalf("tools/list: %d", res.StatusCode)
	}
	var listResp struct {
		Result struct {
			Tools []struct {
				Name string `json:"name"`
			} `json:"tools"`
		} `json:"result"`
	}
	if err := json.Unmarshal(body, &listResp); err != nil {
		t.Fatal(err)
	}
	gotTools := make(map[string]bool, len(listResp.Result.Tools))
	for _, tool := range listResp.Result.Tools {
		gotTools[tool.Name] = true
	}
	retainedTools := []string{
		"list_laws", "search_laws", "list_law_revisions", "download_law", "get_law",
		"search_in_law", "search_global", "list_selections", "list_bookmarks", "list_tags",
		"list_folders", "list_roppo_sets", "list_tabs",
	}
	for _, name := range retainedTools {
		if !gotTools[name] {
			t.Fatalf("tools/list missing retained tool %q: %s", name, body)
		}
	}
	removedTools := []string{
		"create_selection", "delete_selection", "create_bookmark", "delete_bookmark",
		"apply_tag", "remove_tag", "rename_tag",
	}
	for _, name := range removedTools {
		if gotTools[name] {
			t.Fatalf("tools/list advertises removed write tool %q: %s", name, body)
		}
	}
	if len(gotTools) != len(retainedTools) {
		t.Fatalf("tools/list returned unexpected tools: %s", body)
	}

	// Removed write tools are rejected as unknown tools.
	for i, name := range removedTools {
		res, body = postJSON(t, ts.URL+"/mcp", created.Token, map[string]any{
			"jsonrpc": "2.0", "id": 300 + i, "method": "tools/call",
			"params": map[string]any{"name": name, "arguments": map[string]any{}},
		})
		if res.StatusCode != http.StatusOK {
			t.Fatalf("tools/call %s: %d %s", name, res.StatusCode, body)
		}
		var callResp struct {
			Error *struct {
				Code    int    `json:"code"`
				Message string `json:"message"`
			} `json:"error"`
		}
		if err := json.Unmarshal(body, &callResp); err != nil {
			t.Fatal(err)
		}
		if callResp.Error == nil || callResp.Error.Message != "Unknown tool" {
			t.Fatalf("tools/call %s should be Unknown tool: %s", name, body)
		}
	}

	// download_law remains callable (no network needed for argument validation).
	res, body = postJSON(t, ts.URL+"/mcp", created.Token, map[string]any{
		"jsonrpc": "2.0", "id": 350, "method": "tools/call",
		"params": map[string]any{"name": "download_law", "arguments": map[string]any{}},
	})
	if res.StatusCode != http.StatusOK || !strings.Contains(string(body), "lawId は必須です") ||
		strings.Contains(string(body), "Unknown tool") {
		t.Fatalf("tools/call download_law: %d %s", res.StatusCode, body)
	}

	// Seed a law and exercise tools/call end to end.
	lawBody := &model.LawBody{
		LawID: "LAW1", LawNum: "テスト法律第一号", LawTitle: "テスト法",
		Nodes: []*model.LawNode{{
			Anchor: "条1", Row: 1, Kind: "article",
			Children: []*model.LawNode{{
				Anchor: "条1/項1", Row: 2, Kind: "paragraph",
				Children: []*model.LawNode{{
					Anchor: "条1/項1/文1", Row: 3, Kind: "sentence", Text: "善管注意義務を負う。",
				}},
			}},
		}},
	}
	if err := st.UpsertLawMeta(store.LawMeta{LawID: "LAW1", LawNum: lawBody.LawNum, LawTitle: lawBody.LawTitle}); err != nil {
		t.Fatal(err)
	}
	if err := st.StoreLawBody("LAW1", lawBody, egov.ParserVersion); err != nil {
		t.Fatal(err)
	}
	if err := st.ReindexLaw("LAW1", lawBody); err != nil {
		t.Fatal(err)
	}
	if _, err := st.UpsertDownloadedLaw(lawBody.LawNum, lawBody.LawTitle, "", "LAW1"); err != nil {
		t.Fatal(err)
	}

	res, body = postJSON(t, ts.URL+"/mcp", created.Token, map[string]any{
		"jsonrpc": "2.0", "id": 3, "method": "tools/call",
		"params": map[string]any{"name": "get_law", "arguments": map[string]any{"lawId": "LAW1", "anchor": "条1"}},
	})
	if res.StatusCode != http.StatusOK {
		t.Fatalf("tools/call get_law: %d %s", res.StatusCode, body)
	}
	if !strings.Contains(string(body), "第一条") && !strings.Contains(string(body), "善管注意義務を負う。") {
		t.Fatalf("get_law result missing text: %s", body)
	}

	// list_selections remains readable; seed one case through the store.
	if _, err := st.CreateSelection(store.SelectionInput{
		LawNo: lawBody.LawNum, Style: 0, Row: 3,
		StartAnchor: "条1/項1/文1", EndAnchor: "条1/項1/文1",
		StartString: "善管注意義務", StartStringOccurrenceIndex: 0,
	}); err != nil {
		t.Fatal(err)
	}
	res, body = postJSON(t, ts.URL+"/mcp", created.Token, map[string]any{
		"jsonrpc": "2.0", "id": 5, "method": "tools/call",
		"params": map[string]any{"name": "list_selections", "arguments": map[string]any{"lawId": "LAW1"}},
	})
	if res.StatusCode != http.StatusOK || !strings.Contains(string(body), "善管注意義務") {
		t.Fatalf("tools/call list_selections: %d %s", res.StatusCode, body)
	}

	// GET /mcp is not an SSE stream endpoint.
	req, _ = http.NewRequest(http.MethodGet, ts.URL+"/mcp", nil)
	req.Header.Set("Authorization", "Bearer "+created.Token)
	res, err = http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	res.Body.Close()
	if res.StatusCode != http.StatusMethodNotAllowed {
		t.Fatalf("GET /mcp: %d", res.StatusCode)
	}

	// Deleting the token revokes it for both /api and /mcp.
	req, _ = http.NewRequest(http.MethodDelete, ts.URL+"/api/v1/tokens/"+created.APIToken.ID, nil)
	req.Header.Set("Authorization", "Bearer "+login)
	res, err = http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	res.Body.Close()
	if res.StatusCode != http.StatusOK {
		t.Fatalf("delete token: %d", res.StatusCode)
	}

	req, _ = http.NewRequest(http.MethodGet, ts.URL+"/api/v1/laws", nil)
	req.Header.Set("Authorization", "Bearer "+created.Token)
	res, err = http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	res.Body.Close()
	if res.StatusCode != http.StatusUnauthorized {
		t.Fatalf("laws with deleted token: %d", res.StatusCode)
	}

	res, _ = postJSON(t, ts.URL+"/mcp", created.Token, map[string]any{
		"jsonrpc": "2.0", "id": 6, "method": "ping",
	})
	if res.StatusCode != http.StatusUnauthorized {
		t.Fatalf("/mcp with deleted token: %d", res.StatusCode)
	}
}
