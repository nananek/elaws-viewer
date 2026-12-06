package store

import (
	"errors"
	"testing"

	"github.com/nananek/elaws-viewer/server/internal/model"
)

func TestRoppoSetsCRUD(t *testing.T) {
	st := openTestStore(t)

	builtin := &model.RoppoSet{
		Slug: "shihou", Name: "司法試験六法", Order: 0,
		Groups: []*model.RoppoGroup{
			{Title: "公法系科目", Items: []*model.RoppoItem{
				{LawTitle: "日本国憲法"},
				{LawTitle: "行政手続法"},
			}},
			{Title: "民事系科目", Items: []*model.RoppoItem{
				{LawTitle: "民法"},
			}},
		},
	}
	if err := st.EnsureRoppoSets([]*model.RoppoSet{builtin}); err != nil {
		t.Fatal(err)
	}
	sets, err := st.ListRoppoSets()
	if err != nil {
		t.Fatal(err)
	}
	if len(sets) != 1 || !sets[0].ReadOnly || len(sets[0].Groups) != 2 {
		t.Fatalf("unexpected builtin set: %+v", sets)
	}
	if got := sets[0].Groups[0].Items[0].LawTitle; got != "日本国憲法" {
		t.Fatalf("item = %q", got)
	}
	if !sets[0].Groups[0].Items[0].AutoLatest {
		t.Fatal("builtin items should follow the latest revision")
	}

	if _, err := st.ReplaceRoppoSet(sets[0].UUID, "x", nil); !errors.Is(err, ErrRoppoReadOnly) {
		t.Fatalf("replace builtin err = %v", err)
	}
	if err := st.DeleteRoppoSet(sets[0].UUID); !errors.Is(err, ErrRoppoReadOnly) {
		t.Fatalf("delete builtin err = %v", err)
	}

	custom, err := st.CreateRoppoSet("マイセレクト六法")
	if err != nil {
		t.Fatal(err)
	}
	custom, err = st.ReplaceRoppoSet(custom.UUID, "マイセレクト六法", []*model.RoppoGroup{
		{Title: "基本", Items: []*model.RoppoItem{
			{LawTitle: "民法", AutoLatest: true},
			{LawTitle: "会社法", LawID: ptrString("335AC0000000105_20250601_x")},
		}},
	})
	if err != nil {
		t.Fatal(err)
	}
	if custom.ReadOnly || len(custom.Groups) != 1 || len(custom.Groups[0].Items) != 2 {
		t.Fatalf("unexpected custom set: %+v", custom)
	}
	if !custom.Groups[0].Items[0].AutoLatest {
		t.Fatal("custom autoLatest item was not persisted")
	}
	if custom.Groups[0].Items[1].AutoLatest {
		t.Fatal("pinned item should not be autoLatest")
	}

	// Re-ensuring replaces the built-in contents.
	builtin.Name = "司法試験六法 (2026)"
	builtin.Groups = builtin.Groups[:1]
	if err := st.EnsureRoppoSets([]*model.RoppoSet{builtin}); err != nil {
		t.Fatal(err)
	}
	sets, err = st.ListRoppoSets()
	if err != nil {
		t.Fatal(err)
	}
	if len(sets) != 2 || sets[0].Name != "司法試験六法 (2026)" || len(sets[0].Groups) != 1 {
		t.Fatalf("ensure did not replace builtin: %+v", sets)
	}

	if err := st.DeleteRoppoSet(custom.UUID); err != nil {
		t.Fatal(err)
	}
	sets, _ = st.ListRoppoSets()
	if len(sets) != 1 {
		t.Fatalf("custom set not deleted: %+v", sets)
	}
}

func ptrString(v string) *string { return &v }
