package store

import (
	"database/sql"
	"path/filepath"
	"testing"

	"github.com/nananek/elaws-viewer/server/internal/model"
)

func openTestStore(t *testing.T) *Store {
	t.Helper()
	st, err := Open(filepath.Join(t.TempDir(), "test.db"))
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = st.Close() })
	return st
}

func TestOpenMigratesLegacySchemaVersion(t *testing.T) {
	path := filepath.Join(t.TempDir(), "legacy.db")
	db, err := sql.Open("sqlite", path)
	if err != nil {
		t.Fatal(err)
	}
	if _, err := db.Exec(`
		CREATE TABLE schema_version (version INTEGER PRIMARY KEY);
		INSERT INTO schema_version(version) VALUES (3);
	`); err != nil {
		t.Fatal(err)
	}
	if err := db.Close(); err != nil {
		t.Fatal(err)
	}

	st, err := Open(path)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = st.Close() })

	var rows, version int
	if err := st.DB().QueryRow(`SELECT COUNT(*), MAX(version) FROM schema_version`).Scan(&rows, &version); err != nil {
		t.Fatal(err)
	}
	if rows != 1 || version != 4 {
		t.Fatalf("schema_version = %d row(s), max %d; want 1 row, version 4", rows, version)
	}
}

func TestLawBodySearch(t *testing.T) {
	st := openTestStore(t)
	body := &model.LawBody{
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
	if err := st.UpsertLawMeta(LawMeta{LawID: "LAW1", LawNum: body.LawNum, LawTitle: body.LawTitle}); err != nil {
		t.Fatal(err)
	}
	if err := st.StoreLawBody("LAW1", body, 2); err != nil {
		t.Fatal(err)
	}
	if err := st.ReindexLaw("LAW1", body); err != nil {
		t.Fatal(err)
	}
	hits, err := st.SearchInLaw("LAW1", "注意", 10)
	if err != nil {
		t.Fatal(err)
	}
	if len(hits) != 1 || hits[0].Anchor != "条1/項1/文1" {
		t.Fatalf("unexpected hits: %+v", hits)
	}
	global, err := st.SearchGlobal("善管", 10)
	if err != nil {
		t.Fatal(err)
	}
	if len(global) != 1 || global[0].LawTitle != "テスト法" {
		t.Fatalf("unexpected global hits: %+v", global)
	}
}

func TestSelectionOverlapPrune(t *testing.T) {
	st := openTestStore(t)
	first, err := st.CreateSelection(SelectionInput{
		LawNo: "L", Style: 0, Row: 1, StartIndexInRow: 0,
		StartAnchor: "条1/項1/文1", EndAnchor: "条1/項1/文1", StartString: "善管注意",
	})
	if err != nil {
		t.Fatal(err)
	}
	second, err := st.CreateSelection(SelectionInput{
		LawNo: "L", Style: 0, Row: 1, StartIndexInRow: 0,
		StartAnchor: "条1/項1/文1", EndAnchor: "条1/項1/文1", StartString: "善管注意義務",
	})
	if err != nil {
		t.Fatal(err)
	}
	if first == second {
		t.Fatal("expected distinct uuids")
	}
	items, err := st.ListSelectionsForLaw("L")
	if err != nil {
		t.Fatal(err)
	}
	if len(items) != 1 || items[0].UUID != second {
		t.Fatalf("expected only the newer selection, got %+v", items)
	}
}

func TestTabsAndExportImport(t *testing.T) {
	st := openTestStore(t)
	if err := st.ReplaceTabs([]model.UserTab{{LawID: "a", Title: "A"}, {LawID: "b", Title: "B"}}); err != nil {
		t.Fatal(err)
	}
	tabs, err := st.ListTabs()
	if err != nil || len(tabs) != 2 || tabs[1].LawID != "b" {
		t.Fatalf("tabs: %+v err=%v", tabs, err)
	}
	bundle, err := st.ExportBundle()
	if err != nil {
		t.Fatal(err)
	}
	other := openTestStore(t)
	stats, err := other.ImportBundle(bundle)
	if err != nil {
		t.Fatal(err)
	}
	if stats.Tabs.Updated != 2 {
		t.Fatalf("tabs import: %+v", stats)
	}
}
