package backup

import (
	"fmt"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"time"

	"github.com/nananek/elaws-viewer/server/internal/store"
)

type Manager struct {
	store    *store.Store
	dir      string
	keepDays int
}

func New(st *store.Store, dataDir string, keepDays int) *Manager {
	if keepDays < 1 {
		keepDays = 14
	}
	return &Manager{store: st, dir: filepath.Join(dataDir, "backups"), keepDays: keepDays}
}

// Run writes a consistent snapshot with VACUUM INTO, then prunes old files.
func (m *Manager) Run() (string, error) {
	if err := os.MkdirAll(m.dir, 0o755); err != nil {
		return "", err
	}
	name := fmt.Sprintf("elaws-%s.db", jstDate(time.Now()))
	path := filepath.Join(m.dir, name)
	_ = os.Remove(path) // VACUUM INTO refuses to overwrite
	if _, err := m.store.DB().Exec(`VACUUM INTO ?`, path); err != nil {
		return "", err
	}
	m.prune()
	return path, nil
}

func (m *Manager) prune() {
	entries, err := os.ReadDir(m.dir)
	if err != nil {
		return
	}
	var names []string
	for _, e := range entries {
		if !e.IsDir() && strings.HasPrefix(e.Name(), "elaws-") && strings.HasSuffix(e.Name(), ".db") {
			names = append(names, e.Name())
		}
	}
	sort.Sort(sort.Reverse(sort.StringSlice(names)))
	seen := map[string]struct{}{}
	for _, name := range names {
		date := strings.TrimSuffix(strings.TrimPrefix(name, "elaws-"), ".db")
		seen[date] = struct{}{}
		if len(seen) > m.keepDays {
			_ = os.Remove(filepath.Join(m.dir, name))
		}
	}
}

// StartScheduler arms a daily 03:00 JST backup. Call once from main.
func (m *Manager) StartScheduler(logf func(string, ...any)) {
	go func() {
		for {
			delay := untilNext0300JST(time.Now())
			logf("[backup] next run in %s", delay.Round(time.Minute))
			timer := time.NewTimer(delay)
			<-timer.C
			path, err := m.Run()
			if err != nil {
				logf("[backup] failed: %v", err)
			} else {
				logf("[backup] wrote %s", path)
			}
		}
	}()
}

func jstDate(t time.Time) string {
	jst := t.UTC().Add(9 * time.Hour)
	return jst.Format("20060102")
}

func untilNext0300JST(now time.Time) time.Duration {
	jst := now.UTC().Add(9 * time.Hour)
	next := time.Date(jst.Year(), jst.Month(), jst.Day(), 3, 0, 0, 0, time.UTC)
	if !next.After(jst) {
		next = next.Add(24 * time.Hour)
	}
	return next.Sub(jst)
}
