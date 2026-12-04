package egov

import (
	"encoding/json"
	"os"
	"path/filepath"
	"reflect"
	"testing"

	"github.com/nananek/elaws-viewer/server/internal/model"
)

func TestParseMatchesNodeGolden(t *testing.T) {
	cases := []struct {
		name string
		xml  string
		json string
	}{
		{
			name: "kenpo",
			xml:  "fixtures/kenpo.xml",
			json: "../../../web/e2e/fixtures/kenpo-body.json",
		},
		{
			name: "kaisha",
			xml:  "fixtures/kaisha-art1-2.xml",
			json: "../../../web/e2e/fixtures/kaisha-body.json",
		},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			raw, err := os.ReadFile(tc.xml)
			if err != nil {
				t.Fatal(err)
			}
			got, err := ParseLawXML(string(raw))
			if err != nil {
				t.Fatal(err)
			}
			goldenRaw, err := os.ReadFile(tc.json)
			if err != nil {
				t.Fatal(err)
			}
			var want model.LawBody
			if err := json.Unmarshal(goldenRaw, &want); err != nil {
				t.Fatal(err)
			}
			if !reflect.DeepEqual(got, &want) {
				gotRaw, _ := json.MarshalIndent(got, "", "  ")
				wantRaw, _ := json.MarshalIndent(&want, "", "  ")
				_ = os.WriteFile(filepath.Join(t.TempDir(), "got.json"), gotRaw, 0o644)
				t.Fatalf("parser output differs from Node golden\n--- got ---\n%s\n--- want ---\n%s", truncate(gotRaw), truncate(wantRaw))
			}
		})
	}
}

func TestParseKaishaSubitemColumns(t *testing.T) {
	raw, err := os.ReadFile("fixtures/kaisha-art1-2.xml")
	if err != nil {
		t.Fatal(err)
	}
	body, err := ParseLawXML(string(raw))
	if err != nil {
		t.Fatal(err)
	}
	byAnchor := map[string]*model.LawNode{}
	var walk func(n *model.LawNode)
	walk = func(n *model.LawNode) {
		byAnchor[n.Anchor] = n
		for _, c := range n.Children {
			walk(c)
		}
	}
	for _, n := range body.Nodes {
		walk(n)
	}
	want := map[string]string{
		"条2/項1/号29/小1/文1": "株式会社",
		"条2/項1/号29/小1/文2": "合名会社、合資会社又は合同会社",
		"条2/項1/号29/小2/文1": "合名会社、合資会社又は合同会社",
		"条2/項1/号29/小2/文2": "株式会社",
	}
	for anchor, text := range want {
		got := byAnchor[anchor]
		if got == nil {
			t.Fatalf("missing subitem column anchor %s", anchor)
		}
		if got.Text != text {
			t.Fatalf("%s = %q, want %q", anchor, got.Text, text)
		}
		if got.Kind != "itemColumn" {
			t.Fatalf("%s kind = %q, want itemColumn", anchor, got.Kind)
		}
	}
}

func TestParseMinpoArticles(t *testing.T) {
	raw, err := os.ReadFile("fixtures/minpo.xml")
	if err != nil {
		t.Fatal(err)
	}
	body, err := ParseLawXML(string(raw))
	if err != nil {
		t.Fatal(err)
	}
	byAnchor := map[string]*model.LawNode{}
	var walk func(n *model.LawNode)
	walk = func(n *model.LawNode) {
		byAnchor[n.Anchor] = n
		for _, c := range n.Children {
			walk(c)
		}
	}
	for _, n := range body.Nodes {
		walk(n)
	}
	for _, anchor := range []string{"条1", "条400", "条899", "条899_2"} {
		if byAnchor[anchor] == nil {
			t.Fatalf("missing article anchor %s", anchor)
		}
	}
	if got := byAnchor["条400/項1/文1"]; got == nil || got.Text == "" {
		t.Fatalf("missing 民法400条1項1文")
	}
}

func TestParseRejectsUnknownRoot(t *testing.T) {
	if _, err := ParseLawXML("<foo/>"); err == nil {
		t.Fatal("expected error for unknown root")
	}
}

func truncate(b []byte) string {
	const max = 4000
	if len(b) <= max {
		return string(b)
	}
	return string(b[:max]) + "\n… (truncated)"
}
