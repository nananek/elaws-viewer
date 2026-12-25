package httpapi

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"strings"
	"unicode/utf8"

	"github.com/nananek/elaws-viewer/server/internal/egov"
	"github.com/nananek/elaws-viewer/server/internal/model"
	"github.com/nananek/elaws-viewer/server/internal/store"
)

// This file implements a small stateless Model Context Protocol (MCP)
// Streamable HTTP endpoint at /mcp. It supports JSON-RPC 2.0 requests over
// POST and returns application/json (the standalone SSE stream is not
// offered; GET returns 405 as the spec allows).

const mcpDefaultProtocolVersion = "2025-11-25"

var mcpSupportedProtocolVersions = []string{"2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05"}

type mcpRequest struct {
	JSONRPC string          `json:"jsonrpc"`
	ID      json.RawMessage `json:"id,omitempty"`
	Method  string          `json:"method"`
	Params  json.RawMessage `json:"params,omitempty"`
}

type mcpError struct {
	Code    int    `json:"code"`
	Message string `json:"message"`
	Data    any    `json:"data,omitempty"`
}

type mcpResponse struct {
	JSONRPC string          `json:"jsonrpc"`
	ID      json.RawMessage `json:"id"`
	Result  any             `json:"result,omitempty"`
	Error   *mcpError       `json:"error,omitempty"`
}

func (s *Server) requireMCPAuth(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if s.auth.Disabled {
			next.ServeHTTP(w, r)
			return
		}
		token := bearerTokenFromHeader(r)
		if token == "" {
			w.Header().Set("WWW-Authenticate", `Bearer realm="elaws-viewer-mcp"`)
			writeError(w, http.StatusUnauthorized, "unauthorized", "Bearer token required")
			return
		}
		if _, err := s.auth.ValidateBearerToken(token); err != nil {
			w.Header().Set("WWW-Authenticate", `Bearer realm="elaws-viewer-mcp", error="invalid_token"`)
			writeError(w, http.StatusUnauthorized, "unauthorized", "invalid or expired token")
			return
		}
		next.ServeHTTP(w, r)
	})
}

func bearerTokenFromHeader(r *http.Request) string {
	h := r.Header.Get("Authorization")
	if h == "" {
		return ""
	}
	scheme, token, ok := strings.Cut(h, " ")
	if !ok || !strings.EqualFold(scheme, "Bearer") {
		return ""
	}
	return strings.TrimSpace(token)
}

func (s *Server) handleMCP(w http.ResponseWriter, r *http.Request) {
	switch r.Method {
	case http.MethodPost:
		s.handleMCPPost(w, r)
	case http.MethodGet:
		w.Header().Set("Allow", "POST")
		writeError(w, http.StatusMethodNotAllowed, "method_not_allowed", "MCP GET stream is not supported; use POST")
	default:
		w.Header().Set("Allow", "POST")
		writeError(w, http.StatusMethodNotAllowed, "method_not_allowed", "method not allowed")
	}
}

func (s *Server) handleMCPPost(w http.ResponseWriter, r *http.Request) {
	if ct := r.Header.Get("Content-Type"); ct != "" &&
		!strings.HasPrefix(strings.ToLower(strings.TrimSpace(ct)), "application/json") {
		writeError(w, http.StatusUnsupportedMediaType, "unsupported_media_type", "Content-Type must be application/json")
		return
	}
	r.Body = http.MaxBytesReader(w, r.Body, 4<<20)
	raw, err := io.ReadAll(r.Body)
	if err != nil {
		writeMCPError(w, http.StatusBadRequest, nil, -32700, "Parse error", err.Error())
		return
	}
	trimmed := bytes.TrimSpace(raw)
	if len(trimmed) == 0 {
		writeMCPError(w, http.StatusBadRequest, nil, -32700, "Parse error", "empty request body")
		return
	}

	if trimmed[0] == '[' {
		var items []json.RawMessage
		if err := json.Unmarshal(trimmed, &items); err != nil {
			writeMCPError(w, http.StatusBadRequest, nil, -32700, "Parse error", err.Error())
			return
		}
		if len(items) == 0 {
			writeMCPError(w, http.StatusBadRequest, nil, -32600, "Invalid Request", "empty batch")
			return
		}
		responses := make([]mcpResponse, 0, len(items))
		for _, item := range items {
			if resp, ok := s.processMCPRaw(r.Context(), item); ok {
				responses = append(responses, resp)
			}
		}
		if len(responses) == 0 {
			w.WriteHeader(http.StatusAccepted)
			return
		}
		writeJSON(w, http.StatusOK, responses)
		return
	}

	resp, ok := s.processMCPRaw(r.Context(), trimmed)
	if !ok {
		w.WriteHeader(http.StatusAccepted)
		return
	}
	writeJSON(w, http.StatusOK, resp)
}

func writeMCPError(w http.ResponseWriter, status int, id json.RawMessage, code int, message, data string) {
	if len(id) == 0 {
		id = json.RawMessage("null")
	}
	resp := mcpResponse{
		JSONRPC: "2.0",
		ID:      id,
		Error:   &mcpError{Code: code, Message: message, Data: data},
	}
	writeJSON(w, status, resp)
}

func (s *Server) processMCPRaw(ctx context.Context, raw json.RawMessage) (mcpResponse, bool) {
	var req mcpRequest
	if err := json.Unmarshal(raw, &req); err != nil {
		return mcpResponse{
			JSONRPC: "2.0",
			ID:      json.RawMessage("null"),
			Error:   &mcpError{Code: -32700, Message: "Parse error", Data: err.Error()},
		}, true
	}
	return s.processMCPRequest(ctx, req)
}

func (s *Server) processMCPRequest(ctx context.Context, req mcpRequest) (mcpResponse, bool) {
	hasID := len(bytes.TrimSpace(req.ID)) > 0
	respond := func(result any, errObj *mcpError) (mcpResponse, bool) {
		if !hasID {
			return mcpResponse{}, false
		}
		resp := mcpResponse{JSONRPC: "2.0", ID: req.ID, Result: result}
		if errObj != nil {
			resp.Result = nil
			resp.Error = errObj
		}
		return resp, true
	}

	// Notifications never receive a response body.
	if strings.HasPrefix(req.Method, "notifications/") {
		return mcpResponse{}, false
	}
	if !hasID {
		return mcpResponse{}, false
	}
	if req.JSONRPC != "2.0" {
		return respond(nil, &mcpError{Code: -32600, Message: "Invalid Request", Data: "jsonrpc must be 2.0"})
	}

	switch req.Method {
	case "initialize":
		var p struct {
			ProtocolVersion string `json:"protocolVersion"`
		}
		_ = json.Unmarshal(req.Params, &p)
		return respond(map[string]any{
			"protocolVersion": negotiateMCPVersion(p.ProtocolVersion),
			"capabilities": map[string]any{
				"tools": map[string]any{"listChanged": false},
			},
			"serverInfo": map[string]any{
				"name":    "elaws-viewer",
				"version": s.cfg.AppVersion,
			},
			"instructions": "e-Gov 法令本文の閲覧・検索と、ハイライト・ブックマーク・タグの参照/更新を行う personal law viewer の MCP サーバーです。法令は lawId（例: 129AC0000000089_20260401_506AC0000000033）で指定します。未取得の法令は search_laws で lawId を調べ、download_law で取得できます。",
		}, nil)

	case "ping":
		return respond(map[string]any{}, nil)

	case "tools/list":
		tools := make([]mcpTool, 0)
		for _, def := range s.mcpToolDefs() {
			tools = append(tools, def.Tool)
		}
		return respond(map[string]any{"tools": tools}, nil)

	case "tools/call":
		var p struct {
			Name      string          `json:"name"`
			Arguments json.RawMessage `json:"arguments"`
		}
		if err := unmarshalMCPParams(req.Params, &p); err != nil {
			return respond(nil, &mcpError{Code: -32602, Message: "Invalid params", Data: err.Error()})
		}
		if p.Name == "" {
			return respond(nil, &mcpError{Code: -32602, Message: "Invalid params", Data: "tool name is required"})
		}
		var def *mcpToolDef
		for _, d := range s.mcpToolDefs() {
			if d.Tool.Name == p.Name {
				copied := d
				def = &copied
				break
			}
		}
		if def == nil {
			return respond(nil, &mcpError{Code: -32602, Message: "Unknown tool", Data: p.Name})
		}
		text, isError := def.Run(ctx, p.Arguments)
		return respond(map[string]any{
			"content": []map[string]any{{"type": "text", "text": text}},
			"isError": isError,
		}, nil)

	case "resources/list":
		return respond(map[string]any{"resources": []any{}}, nil)
	case "resources/templates/list":
		return respond(map[string]any{"resourceTemplates": []any{}}, nil)
	case "prompts/list":
		return respond(map[string]any{"prompts": []any{}}, nil)
	case "logging/setLevel":
		return respond(map[string]any{}, nil)
	default:
		return respond(nil, &mcpError{Code: -32601, Message: "Method not found", Data: req.Method})
	}
}

func negotiateMCPVersion(requested string) string {
	for _, v := range mcpSupportedProtocolVersions {
		if requested == v {
			return v
		}
	}
	return mcpDefaultProtocolVersion
}

func unmarshalMCPParams(raw json.RawMessage, dst any) error {
	t := bytes.TrimSpace(raw)
	if len(t) == 0 || bytes.Equal(t, []byte("null")) {
		t = []byte("{}")
	}
	return json.Unmarshal(t, dst)
}

type mcpTool struct {
	Name        string         `json:"name"`
	Description string         `json:"description"`
	InputSchema map[string]any `json:"inputSchema"`
}

type mcpToolDef struct {
	Tool mcpTool
	Run  func(ctx context.Context, args json.RawMessage) (string, bool)
}

func objSchema(props map[string]any, required ...string) map[string]any {
	schema := map[string]any{"type": "object", "properties": props}
	if len(required) > 0 {
		schema["required"] = required
	}
	return schema
}

func strProp(desc string) map[string]any {
	return map[string]any{"type": "string", "description": desc}
}

func intProp(desc string, min, max int) map[string]any {
	return map[string]any{
		"type": "integer", "description": desc, "minimum": min, "maximum": max,
	}
}

func boolProp(desc string) map[string]any {
	return map[string]any{"type": "boolean", "description": desc}
}

func (s *Server) mcpToolDefs() []mcpToolDef {
	return []mcpToolDef{
		{
			Tool: mcpTool{
				Name:        "list_laws",
				Description: "ダウンロード済み（ライブラリに保存済み）の法令一覧を返します。lawId（e-Gov リビジョン ID）とタイトルを含みます。",
				InputSchema: objSchema(map[string]any{}),
			},
			Run: s.toolListLaws,
		},
		{
			Tool: mcpTool{
				Name:        "search_laws",
				Description: "e-Gov の法令名検索を行い、候補の lawId と改正履歴 ID を返します。未取得の法令を探すときに使います。",
				InputSchema: objSchema(map[string]any{
					"query": strProp("法令名の一部（例: 民法、会社法）"),
					"limit": intProp("最大件数（既定 10、最大 50）", 1, 50),
				}, "query"),
			},
			Run: s.toolSearchLaws,
		},
		{
			Tool: mcpTool{
				Name:        "list_law_revisions",
				Description: "指定した法令の改正履歴一覧（現行・過去・未施行）を e-Gov から取得します。",
				InputSchema: objSchema(map[string]any{
					"key": strProp("法令 ID または法令番号（例: 129AC0000000089、明治二十九年法律第八十九号）"),
				}, "key"),
			},
			Run: s.toolListLawRevisions,
		},
		{
			Tool: mcpTool{
				Name:        "download_law",
				Description: "e-Gov から法令本文を取得して保存します。temporary=true の場合は本文だけをキャッシュし、ライブラリには登録しません。",
				InputSchema: objSchema(map[string]any{
					"lawId":      strProp("法令 ID（例: 129AC0000000089）"),
					"revisionId": strProp("任意: 特定の改正履歴 ID（例: 129AC0000000089_20260401_506AC0000000033）"),
					"temporary":  boolProp("true ならライブラリ登録しない"),
					"autoLatest": boolProp("任意: 自動最新（e-Gov 現行版に追従）にするか"),
				}, "lawId"),
			},
			Run: s.toolDownloadLaw,
		},
		{
			Tool: mcpTool{
				Name:        "get_law",
				Description: "保存済み法令の本文をアンカー付きのテキストで返します。anchor を指定すると、その条文・項・号などの範囲だけを返します（例: 条400、条400/項1、前0）。大量の本文は maxChars で切り詰められます。",
				InputSchema: objSchema(map[string]any{
					"lawId":    strProp("法令 ID（ダウンロード済みファイル名）"),
					"anchor":   strProp("任意: 取得範囲のアンカー接頭辞（例: 条400、条400/項1、条899_2）"),
					"maxChars": intProp("最大文字数（既定 20000、最大 100000）", 500, 100000),
				}, "lawId"),
			},
			Run: s.toolGetLaw,
		},
		{
			Tool: mcpTool{
				Name:        "search_in_law",
				Description: "保存済みの単一法令の本文を部分一致で検索し、アンカーとスニペットを返します。",
				InputSchema: objSchema(map[string]any{
					"lawId": strProp("法令 ID（ダウンロード済みファイル名）"),
					"query": strProp("検索文字列（2 文字以上）"),
					"limit": intProp("最大件数（既定 50、最大 500）", 1, 500),
				}, "lawId", "query"),
			},
			Run: s.toolSearchInLaw,
		},
		{
			Tool: mcpTool{
				Name:        "search_global",
				Description: "保存済みの全法令を横断して本文を部分一致検索します。",
				InputSchema: objSchema(map[string]any{
					"query": strProp("検索文字列（2 文字以上）"),
					"limit": intProp("最大件数（既定 50、最大 500）", 1, 500),
				}, "query"),
			},
			Run: s.toolSearchGlobal,
		},
		{
			Tool: mcpTool{
				Name:        "list_selections",
				Description: "指定した法令のハイライト・下線（Selection）一覧を返します。",
				InputSchema: objSchema(map[string]any{
					"lawId": strProp("法令 ID（ダウンロード済みファイル名）"),
				}, "lawId"),
			},
			Run: s.toolListSelections,
		},
		{
			Tool: mcpTool{
				Name:        "create_selection",
				Description: "法令のハイライト・下線を作成します。style は 0=黄,1=緑,2=青,3=赤,4=紫,11=橙,104=グレー（暗記隠し）、5〜10,12=下線です。",
				InputSchema: objSchema(map[string]any{
					"lawNo":                      strProp("法令番号（例: 明治二十九年法律第八十九号）"),
					"style":                      intProp("スタイル番号", 0, 104),
					"row":                        intProp("行番号（既定 0）", 0, 1_000_000),
					"startIndexInRow":            intProp("行内の開始文字オフセット（既定 0）", 0, 1_000_000),
					"startAnchor":                strProp("開始アンカー（例: 条400/項1/文1）"),
					"endAnchor":                  strProp("終了アンカー"),
					"startString":                strProp("開始テキスト（範囲選択時は選択全文）"),
					"startStringOccurrenceIndex": intProp("同一文字列の出現番号（既定 0）", 0, 1_000_000),
					"endString":                  strProp("任意: 終了テキスト"),
					"notes":                      strProp("任意: メモ"),
				}, "lawNo", "style", "startAnchor", "endAnchor", "startString"),
			},
			Run: s.toolCreateSelection,
		},
		{
			Tool: mcpTool{
				Name:        "delete_selection",
				Description: "ハイライト・下線を削除します。",
				InputSchema: objSchema(map[string]any{
					"uuid": strProp("Selection の UUID"),
				}, "uuid"),
			},
			Run: s.toolDeleteSelection,
		},
		{
			Tool: mcpTool{
				Name:        "list_bookmarks",
				Description: "ブックマーク一覧を返します。lawNo を指定するとその法令のみに絞ります。",
				InputSchema: objSchema(map[string]any{
					"lawNo": strProp("任意: 法令番号"),
				}),
			},
			Run: s.toolListBookmarks,
		},
		{
			Tool: mcpTool{
				Name:        "create_bookmark",
				Description: "ブックマークを作成します。",
				InputSchema: objSchema(map[string]any{
					"lawNo":    strProp("法令番号"),
					"anchor":   strProp("アンカー（例: 条400/項1/文1）"),
					"title":    strProp("タイトル"),
					"filepath": strProp("任意: フォルダのパス（既定 /）"),
					"row":      intProp("任意: 行番号", 0, 1_000_000),
					"notes":    strProp("任意: メモ"),
					"order":    intProp("任意: 並び順", 0, 1_000_000),
				}, "lawNo", "anchor", "title"),
			},
			Run: s.toolCreateBookmark,
		},
		{
			Tool: mcpTool{
				Name:        "delete_bookmark",
				Description: "ブックマークを削除します。",
				InputSchema: objSchema(map[string]any{
					"uuid": strProp("ブックマークの UUID"),
				}, "uuid"),
			},
			Run: s.toolDeleteBookmark,
		},
		{
			Tool: mcpTool{
				Name:        "list_tags",
				Description: "タグ定義一覧を返します。lawNo を指定するとその法令に付与されたタグも返します。",
				InputSchema: objSchema(map[string]any{
					"lawNo": strProp("任意: 法令番号"),
				}),
			},
			Run: s.toolListTags,
		},
		{
			Tool: mcpTool{
				Name:        "apply_tag",
				Description: "法令のアンカーにタグを付与します。",
				InputSchema: objSchema(map[string]any{
					"lawNo":     strProp("法令番号"),
					"anchor":    strProp("アンカー"),
					"tagNumber": intProp("タグ番号（0〜7）", 0, 7),
				}, "lawNo", "anchor", "tagNumber"),
			},
			Run: s.toolApplyTag,
		},
		{
			Tool: mcpTool{
				Name:        "remove_tag",
				Description: "付与済みタグを削除します。",
				InputSchema: objSchema(map[string]any{
					"uuid": strProp("タグ付与の UUID"),
				}, "uuid"),
			},
			Run: s.toolRemoveTag,
		},
		{
			Tool: mcpTool{
				Name:        "rename_tag",
				Description: "タグ定義（スロット）の名前を変更します。",
				InputSchema: objSchema(map[string]any{
					"tagNumber": intProp("タグ番号（0〜7）", 0, 7),
					"title":     strProp("新しいタグ名"),
				}, "tagNumber", "title"),
			},
			Run: s.toolRenameTag,
		},
		{
			Tool: mcpTool{
				Name:        "list_folders",
				Description: "ライブラリのフォルダ一覧を返します。",
				InputSchema: objSchema(map[string]any{}),
			},
			Run: s.toolListFolders,
		},
		{
			Tool: mcpTool{
				Name:        "list_roppo_sets",
				Description: "公式六法セットとカスタムセットの一覧を返します。",
				InputSchema: objSchema(map[string]any{}),
			},
			Run: s.toolListRoppoSets,
		},
		{
			Tool: mcpTool{
				Name:        "list_tabs",
				Description: "現在開いているタブ（法令 ID とタイトル）を返します。",
				InputSchema: objSchema(map[string]any{}),
			},
			Run: s.toolListTabs,
		},
	}
}

func decodeMCPArgs(raw json.RawMessage, dst any) error {
	t := bytes.TrimSpace(raw)
	if len(t) == 0 || bytes.Equal(t, []byte("null")) {
		t = []byte("{}")
	}
	if err := json.Unmarshal(t, dst); err != nil {
		return fmt.Errorf("引数の形式が不正です: %w", err)
	}
	return nil
}

func mcpToolError(err error) (string, bool) {
	return "エラー: " + err.Error(), true
}

func mcpToolJSON(v any) (string, bool) {
	b, err := json.MarshalIndent(v, "", "  ")
	if err != nil {
		return mcpToolError(err)
	}
	return string(b), false
}

func clampLimit(limit, fallback, max int) int {
	if limit <= 0 {
		return fallback
	}
	if limit > max {
		return max
	}
	return limit
}

type mcpLawCandidate struct {
	LawID                 string  `json:"lawId"`
	LawRevisionID         string  `json:"lawRevisionId"`
	LawNum                string  `json:"lawNum"`
	LawTitle              string  `json:"lawTitle"`
	EnforcementDate       *string `json:"enforcementDate,omitempty"`
	CurrentRevisionStatus string  `json:"currentRevisionStatus"`
}

func lawCandidates(list *egov.LawList) []mcpLawCandidate {
	out := make([]mcpLawCandidate, 0, len(list.Laws))
	for _, item := range list.Laws {
		out = append(out, mcpLawCandidate{
			LawID:                 item.LawInfo.LawID,
			LawRevisionID:         item.RevisionInfo.LawRevisionID,
			LawNum:                item.LawInfo.LawNum,
			LawTitle:              item.RevisionInfo.LawTitle,
			EnforcementDate:       item.RevisionInfo.AmendmentEnforcementDate,
			CurrentRevisionStatus: item.RevisionInfo.CurrentRevisionStatus,
		})
	}
	return out
}

func (s *Server) toolListLaws(_ context.Context, raw json.RawMessage) (string, bool) {
	var args struct{}
	if err := decodeMCPArgs(raw, &args); err != nil {
		return mcpToolError(err)
	}
	laws, err := s.store.ListDownloadedLaws()
	if err != nil {
		return mcpToolError(err)
	}
	return mcpToolJSON(map[string]any{"count": len(laws), "laws": laws})
}

func (s *Server) toolSearchLaws(ctx context.Context, raw json.RawMessage) (string, bool) {
	var args struct {
		Query string `json:"query"`
		Limit int    `json:"limit"`
	}
	if err := decodeMCPArgs(raw, &args); err != nil {
		return mcpToolError(err)
	}
	q := strings.TrimSpace(args.Query)
	if q == "" {
		return "query は必須です", true
	}
	list, err := s.egov.SearchLaws(ctx, egov.SearchParams{
		LawTitle: q,
		Limit:    clampLimit(args.Limit, 10, 50),
	})
	if err != nil {
		return mcpToolError(err)
	}
	candidates := lawCandidates(list)
	return mcpToolJSON(map[string]any{
		"query": q, "totalCount": list.TotalCount, "count": len(candidates),
		"nextOffset": list.NextOffset, "laws": candidates,
	})
}

func (s *Server) toolListLawRevisions(ctx context.Context, raw json.RawMessage) (string, bool) {
	var args struct {
		Key string `json:"key"`
	}
	if err := decodeMCPArgs(raw, &args); err != nil {
		return mcpToolError(err)
	}
	key := strings.TrimSpace(args.Key)
	if key == "" {
		return "key は必須です", true
	}
	list, err := s.egov.SearchLawRevisions(ctx, key)
	if err != nil {
		return mcpToolError(err)
	}
	candidates := lawCandidates(list)
	return mcpToolJSON(map[string]any{"key": key, "count": len(candidates), "revisions": candidates})
}

func (s *Server) toolDownloadLaw(ctx context.Context, raw json.RawMessage) (string, bool) {
	var args struct {
		LawID      string `json:"lawId"`
		RevisionID string `json:"revisionId"`
		Temporary  bool   `json:"temporary"`
		AutoLatest *bool  `json:"autoLatest"`
	}
	if err := decodeMCPArgs(raw, &args); err != nil {
		return mcpToolError(err)
	}
	lawID := strings.TrimSpace(args.LawID)
	if lawID == "" {
		return "lawId は必須です", true
	}
	target := lawID
	if rev := strings.TrimSpace(args.RevisionID); rev != "" {
		target = rev
	}
	xmlData, err := s.egov.FetchLawXML(ctx, target)
	if err != nil {
		return mcpToolError(err)
	}
	body, err := egov.ParseLawXML(xmlData)
	if err != nil {
		return mcpToolError(err)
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
		return mcpToolError(err)
	}
	if err := s.store.StoreLawXML(resolved, []byte(xmlData)); err != nil {
		return mcpToolError(err)
	}
	if err := s.store.StoreLawBody(resolved, body, egov.ParserVersion); err != nil {
		return mcpToolError(err)
	}
	if err := s.store.ReindexLaw(resolved, body); err != nil {
		return mcpToolError(err)
	}
	var uuid string
	if !args.Temporary {
		uuid, err = s.store.UpsertDownloadedLaw(body.LawNum, body.LawTitle, "", resolved)
		if err != nil {
			return mcpToolError(err)
		}
		if args.AutoLatest != nil {
			if err := s.store.SetDownloadedLawAutoLatest(resolved, *args.AutoLatest); err != nil {
				return mcpToolError(err)
			}
		}
	}
	return mcpToolJSON(map[string]any{
		"lawId": resolved, "lawNum": body.LawNum, "lawTitle": body.LawTitle,
		"nodes": len(body.Nodes), "uuid": uuid, "temporary": args.Temporary,
	})
}

func (s *Server) toolGetLaw(_ context.Context, raw json.RawMessage) (string, bool) {
	var args struct {
		LawID    string `json:"lawId"`
		Anchor   string `json:"anchor"`
		MaxChars int    `json:"maxChars"`
	}
	if err := decodeMCPArgs(raw, &args); err != nil {
		return mcpToolError(err)
	}
	lawID := strings.TrimSpace(args.LawID)
	if lawID == "" {
		return "lawId は必須です", true
	}
	body, err := s.loadLawBody(lawID)
	if errors.Is(err, errLawNotDownloaded) {
		return fmt.Sprintf("法令 %s は保存されていません。download_law で取得するか、search_laws で lawId を確認してください。", lawID), true
	}
	if err != nil {
		return mcpToolError(err)
	}
	maxChars := args.MaxChars
	if maxChars <= 0 {
		maxChars = 20000
	} else if maxChars < 500 {
		maxChars = 500
	} else if maxChars > 100000 {
		maxChars = 100000
	}
	text, err := formatLawText(body, strings.TrimSpace(args.Anchor), maxChars)
	if err != nil {
		return mcpToolError(err)
	}
	return text, false
}

func formatLawText(body *model.LawBody, anchor string, maxChars int) (string, error) {
	type line struct {
		anchor string
		text   string
	}
	var lines []line
	var walk func(n *model.LawNode)
	walk = func(n *model.LawNode) {
		if n == nil {
			return
		}
		if n.Text != "" && (anchor == "" || n.Anchor == anchor || strings.HasPrefix(n.Anchor, anchor+"/")) {
			lines = append(lines, line{anchor: n.Anchor, text: n.Text})
		}
		for _, c := range n.Children {
			walk(c)
		}
	}
	for _, n := range body.Nodes {
		walk(n)
	}
	if anchor != "" && len(lines) == 0 {
		return "", fmt.Errorf("anchor %q に一致する条文が見つかりません", anchor)
	}

	var b strings.Builder
	title := body.LawTitle
	if title == "" {
		title = body.LawID
	}
	fmt.Fprintf(&b, "%s (%s)\n", title, body.LawNum)
	if body.LawID != "" {
		fmt.Fprintf(&b, "lawId: %s\n", body.LawID)
	}
	if body.EnforcementDate != "" {
		fmt.Fprintf(&b, "施行日: %s\n", body.EnforcementDate)
	}
	if anchor != "" {
		fmt.Fprintf(&b, "anchor: %s\n", anchor)
	}
	b.WriteString("---\n")
	for i, l := range lines {
		entry := "[" + l.anchor + "] " + l.text + "\n"
		if b.Len()+len(entry) > maxChars {
			fmt.Fprintf(&b, "…（%d 行中 %d 行目以降を省略。maxChars=%d）\n", len(lines), i, maxChars)
			break
		}
		b.WriteString(entry)
	}
	return b.String(), nil
}

func (s *Server) toolSearchInLaw(_ context.Context, raw json.RawMessage) (string, bool) {
	var args struct {
		LawID string `json:"lawId"`
		Query string `json:"query"`
		Limit int    `json:"limit"`
	}
	if err := decodeMCPArgs(raw, &args); err != nil {
		return mcpToolError(err)
	}
	lawID := strings.TrimSpace(args.LawID)
	q := strings.TrimSpace(args.Query)
	if lawID == "" || q == "" {
		return "lawId と query は必須です", true
	}
	if utf8.RuneCountInString(q) < 2 {
		return "query は 2 文字以上で指定してください", true
	}
	hits, err := s.store.SearchInLaw(lawID, q, clampLimit(args.Limit, 50, 500))
	if err != nil {
		return mcpToolError(err)
	}
	return mcpToolJSON(map[string]any{"lawId": lawID, "query": q, "count": len(hits), "hits": hits})
}

func (s *Server) toolSearchGlobal(_ context.Context, raw json.RawMessage) (string, bool) {
	var args struct {
		Query string `json:"query"`
		Limit int    `json:"limit"`
	}
	if err := decodeMCPArgs(raw, &args); err != nil {
		return mcpToolError(err)
	}
	q := strings.TrimSpace(args.Query)
	if q == "" {
		return "query は必須です", true
	}
	if utf8.RuneCountInString(q) < 2 {
		return "query は 2 文字以上で指定してください", true
	}
	hits, err := s.store.SearchGlobal(q, clampLimit(args.Limit, 50, 500))
	if err != nil {
		return mcpToolError(err)
	}
	return mcpToolJSON(map[string]any{"query": q, "count": len(hits), "hits": hits})
}

func (s *Server) toolListSelections(_ context.Context, raw json.RawMessage) (string, bool) {
	var args struct {
		LawID string `json:"lawId"`
	}
	if err := decodeMCPArgs(raw, &args); err != nil {
		return mcpToolError(err)
	}
	lawID := strings.TrimSpace(args.LawID)
	if lawID == "" {
		return "lawId は必須です", true
	}
	lawNo, err := s.store.LawNumByFilename(lawID)
	if err != nil {
		return mcpToolError(err)
	}
	if lawNo == "" {
		return mcpToolJSON(map[string]any{"lawNum": nil, "count": 0, "selections": []model.Selection{}})
	}
	items, err := s.store.ListSelectionsForLaw(lawNo)
	if err != nil {
		return mcpToolError(err)
	}
	return mcpToolJSON(map[string]any{"lawNum": lawNo, "count": len(items), "selections": items})
}

func (s *Server) toolCreateSelection(_ context.Context, raw json.RawMessage) (string, bool) {
	var req struct {
		LawNo                      *string `json:"lawNo"`
		Style                      *int    `json:"style"`
		Row                        *int    `json:"row"`
		StartIndexInRow            *int    `json:"startIndexInRow"`
		StartAnchor                *string `json:"startAnchor"`
		EndAnchor                  *string `json:"endAnchor"`
		StartString                *string `json:"startString"`
		StartStringOccurrenceIndex *int    `json:"startStringOccurrenceIndex"`
		EndString                  *string `json:"endString"`
		Notes                      *string `json:"notes"`
	}
	if err := decodeMCPArgs(raw, &req); err != nil {
		return mcpToolError(err)
	}
	if req.LawNo == nil || *req.LawNo == "" || req.Style == nil || req.StartAnchor == nil ||
		req.EndAnchor == nil || req.StartString == nil {
		return "lawNo, style, startAnchor, endAnchor, startString は必須です", true
	}
	in := store.SelectionInput{
		LawNo: *req.LawNo, Style: *req.Style,
		StartAnchor: *req.StartAnchor, EndAnchor: *req.EndAnchor, StartString: *req.StartString,
		EndString: req.EndString, Notes: req.Notes,
	}
	if req.Row != nil {
		in.Row = *req.Row
	}
	if req.StartIndexInRow != nil {
		in.StartIndexInRow = *req.StartIndexInRow
	}
	if req.StartStringOccurrenceIndex != nil {
		in.StartStringOccurrenceIndex = *req.StartStringOccurrenceIndex
	}
	uuid, err := s.store.CreateSelection(in)
	if err != nil {
		return mcpToolError(err)
	}
	s.publish("selections", &in.LawNo, nil)
	return mcpToolJSON(map[string]any{"uuid": uuid})
}

func (s *Server) toolDeleteSelection(_ context.Context, raw json.RawMessage) (string, bool) {
	var args struct {
		UUID string `json:"uuid"`
	}
	if err := decodeMCPArgs(raw, &args); err != nil {
		return mcpToolError(err)
	}
	if args.UUID == "" {
		return "uuid は必須です", true
	}
	ok, err := s.store.SoftDeleteSelection(args.UUID)
	if err != nil {
		return mcpToolError(err)
	}
	if !ok {
		return "指定されたハイライトが見つかりません", true
	}
	s.publish("selections", nil, nil)
	return mcpToolJSON(map[string]any{"uuid": args.UUID, "deleted": true})
}

func (s *Server) toolListBookmarks(_ context.Context, raw json.RawMessage) (string, bool) {
	var args struct {
		LawNo string `json:"lawNo"`
	}
	if err := decodeMCPArgs(raw, &args); err != nil {
		return mcpToolError(err)
	}
	var (
		items []model.Bookmark
		err   error
	)
	if lawNo := strings.TrimSpace(args.LawNo); lawNo != "" {
		items, err = s.store.ListBookmarksForLaw(lawNo)
	} else {
		items, err = s.store.ListBookmarks()
	}
	if err != nil {
		return mcpToolError(err)
	}
	return mcpToolJSON(map[string]any{"count": len(items), "bookmarks": items})
}

func (s *Server) toolCreateBookmark(_ context.Context, raw json.RawMessage) (string, bool) {
	var req struct {
		LawNo    *string `json:"lawNo"`
		Filepath *string `json:"filepath"`
		Anchor   *string `json:"anchor"`
		Row      *int    `json:"row"`
		Title    *string `json:"title"`
		Notes    *string `json:"notes"`
		Order    *int    `json:"order"`
	}
	if err := decodeMCPArgs(raw, &req); err != nil {
		return mcpToolError(err)
	}
	if req.LawNo == nil || *req.LawNo == "" || req.Anchor == nil || req.Title == nil {
		return "lawNo, anchor, title は必須です", true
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
		return mcpToolError(err)
	}
	s.publish("bookmarks", nil, nil)
	return mcpToolJSON(map[string]any{"uuid": uuid})
}

func (s *Server) toolDeleteBookmark(_ context.Context, raw json.RawMessage) (string, bool) {
	var args struct {
		UUID string `json:"uuid"`
	}
	if err := decodeMCPArgs(raw, &args); err != nil {
		return mcpToolError(err)
	}
	if args.UUID == "" {
		return "uuid は必須です", true
	}
	ok, err := s.store.SoftDeleteBookmark(args.UUID)
	if err != nil {
		return mcpToolError(err)
	}
	if !ok {
		return "指定されたブックマークが見つかりません", true
	}
	s.publish("bookmarks", nil, nil)
	return mcpToolJSON(map[string]any{"uuid": args.UUID, "deleted": true})
}

func (s *Server) toolListTags(_ context.Context, raw json.RawMessage) (string, bool) {
	var args struct {
		LawNo string `json:"lawNo"`
	}
	if err := decodeMCPArgs(raw, &args); err != nil {
		return mcpToolError(err)
	}
	entities, err := s.store.ListTagEntities()
	if err != nil {
		return mcpToolError(err)
	}
	result := map[string]any{"tagEntities": entities}
	if lawNo := strings.TrimSpace(args.LawNo); lawNo != "" {
		tags, err := s.store.ListTagsForLaw(lawNo)
		if err != nil {
			return mcpToolError(err)
		}
		result["tags"] = tags
	}
	return mcpToolJSON(result)
}

func (s *Server) toolApplyTag(_ context.Context, raw json.RawMessage) (string, bool) {
	var req struct {
		LawNo     *string `json:"lawNo"`
		Anchor    *string `json:"anchor"`
		TagNumber *int    `json:"tagNumber"`
	}
	if err := decodeMCPArgs(raw, &req); err != nil {
		return mcpToolError(err)
	}
	if req.LawNo == nil || *req.LawNo == "" || req.Anchor == nil || *req.Anchor == "" || req.TagNumber == nil {
		return "lawNo, anchor, tagNumber は必須です", true
	}
	if *req.TagNumber < 0 || *req.TagNumber > 7 {
		return "tagNumber は 0〜7 で指定してください", true
	}
	uuid, err := s.store.CreateTag(*req.LawNo, *req.Anchor, *req.TagNumber)
	if err != nil {
		return mcpToolError(err)
	}
	s.publish("tags", nil, nil)
	return mcpToolJSON(map[string]any{"uuid": uuid})
}

func (s *Server) toolRemoveTag(_ context.Context, raw json.RawMessage) (string, bool) {
	var args struct {
		UUID string `json:"uuid"`
	}
	if err := decodeMCPArgs(raw, &args); err != nil {
		return mcpToolError(err)
	}
	if args.UUID == "" {
		return "uuid は必須です", true
	}
	ok, err := s.store.SoftDeleteTag(args.UUID)
	if err != nil {
		return mcpToolError(err)
	}
	if !ok {
		return "指定されたタグ付与が見つかりません", true
	}
	s.publish("tags", nil, nil)
	return mcpToolJSON(map[string]any{"uuid": args.UUID, "deleted": true})
}

func (s *Server) toolRenameTag(_ context.Context, raw json.RawMessage) (string, bool) {
	var req struct {
		TagNumber *int    `json:"tagNumber"`
		Title     *string `json:"title"`
	}
	if err := decodeMCPArgs(raw, &req); err != nil {
		return mcpToolError(err)
	}
	if req.TagNumber == nil || req.Title == nil || strings.TrimSpace(*req.Title) == "" {
		return "tagNumber と title は必須です", true
	}
	ok, err := s.store.UpdateTagEntityTitle(*req.TagNumber, strings.TrimSpace(*req.Title))
	if err != nil {
		return mcpToolError(err)
	}
	if !ok {
		return "指定されたタグ定義が見つかりません", true
	}
	s.publish("tags", nil, nil)
	return mcpToolJSON(map[string]any{"tagNumber": *req.TagNumber, "title": strings.TrimSpace(*req.Title), "updated": true})
}

func (s *Server) toolListFolders(_ context.Context, raw json.RawMessage) (string, bool) {
	var args struct{}
	if err := decodeMCPArgs(raw, &args); err != nil {
		return mcpToolError(err)
	}
	folders, err := s.store.ListFolders()
	if err != nil {
		return mcpToolError(err)
	}
	return mcpToolJSON(map[string]any{"count": len(folders), "folders": folders})
}

func (s *Server) toolListRoppoSets(_ context.Context, raw json.RawMessage) (string, bool) {
	var args struct{}
	if err := decodeMCPArgs(raw, &args); err != nil {
		return mcpToolError(err)
	}
	sets, err := s.store.ListRoppoSets()
	if err != nil {
		return mcpToolError(err)
	}
	return mcpToolJSON(map[string]any{"count": len(sets), "sets": sets})
}

func (s *Server) toolListTabs(_ context.Context, raw json.RawMessage) (string, bool) {
	var args struct{}
	if err := decodeMCPArgs(raw, &args); err != nil {
		return mcpToolError(err)
	}
	tabs, err := s.store.ListTabs()
	if err != nil {
		return mcpToolError(err)
	}
	return mcpToolJSON(map[string]any{"tabs": tabs})
}
