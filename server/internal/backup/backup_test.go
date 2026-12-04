package backup

import (
	"os"
	"path/filepath"
	"testing"

	"github.com/nananek/elaws-viewer/server/internal/store"
)

func TestRunCreatesSnapshot(t *testing.T) {
	dir := t.TempDir()
	st, err := store.Open(filepath.Join(dir, "cache.db"))
	if err != nil {
		t.Fatal(err)
	}
	defer st.Close()
	m := New(st, dir, 14)
	path, err := m.Run()
	if err != nil {
		t.Fatal(err)
	}
	info, err := os.Stat(path)
	if err != nil {
		t.Fatal(err)
	}
	if info.Size() == 0 {
		t.Fatal("empty backup")
	}
}
