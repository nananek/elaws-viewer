package store

import (
	"strings"
	"testing"
	"time"
)

func TestAPITokenLifecycle(t *testing.T) {
	st := openTestStore(t)

	raw, token, err := st.CreateAPIToken("MCP client", nil)
	if err != nil {
		t.Fatal(err)
	}
	if !strings.HasPrefix(raw, APITokenPrefix) {
		t.Fatalf("unexpected token format: %q", raw)
	}
	if token.ID == "" || token.Name != "MCP client" || token.Prefix == "" {
		t.Fatalf("unexpected token metadata: %+v", token)
	}

	ok, err := st.ValidateAPIToken(raw)
	if err != nil || !ok {
		t.Fatalf("valid token rejected: ok=%v err=%v", ok, err)
	}
	ok, err = st.ValidateAPIToken(raw + "x")
	if err != nil || ok {
		t.Fatalf("tampered token accepted: ok=%v err=%v", ok, err)
	}

	list, err := st.ListAPITokens()
	if err != nil {
		t.Fatal(err)
	}
	if len(list) != 1 || list[0].ID != token.ID || list[0].LastUsedAt == nil {
		t.Fatalf("unexpected list: %+v", list)
	}

	deleted, err := st.DeleteAPIToken(token.ID)
	if err != nil || !deleted {
		t.Fatalf("delete failed: deleted=%v err=%v", deleted, err)
	}
	ok, err = st.ValidateAPIToken(raw)
	if err != nil || ok {
		t.Fatalf("deleted token accepted: ok=%v err=%v", ok, err)
	}
}

func TestAPITokenExpiry(t *testing.T) {
	st := openTestStore(t)
	past := time.Now().Add(-time.Hour)
	raw, _, err := st.CreateAPIToken("expired", &past)
	if err != nil {
		t.Fatal(err)
	}
	ok, err := st.ValidateAPIToken(raw)
	if err != nil {
		t.Fatal(err)
	}
	if ok {
		t.Fatal("expired token accepted")
	}
}
