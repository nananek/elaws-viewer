package main

import (
	"context"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"io"
	"log"
	"net/http"
	"os"
	"os/signal"
	"path/filepath"
	"strings"
	"syscall"
	"time"
	_ "time/tzdata"

	"github.com/nananek/elaws-viewer/server/internal/auth"
	"github.com/nananek/elaws-viewer/server/internal/backup"
	"github.com/nananek/elaws-viewer/server/internal/config"
	"github.com/nananek/elaws-viewer/server/internal/egov"
	"github.com/nananek/elaws-viewer/server/internal/events"
	"github.com/nananek/elaws-viewer/server/internal/httpapi"
	"github.com/nananek/elaws-viewer/server/internal/store"
)

func main() {
	logger := log.New(os.Stdout, "", log.LstdFlags|log.LUTC)
	if len(os.Args) > 1 {
		switch os.Args[1] {
		case "hash-password":
			runHashPassword()
			return
		case "healthcheck":
			runHealthcheck(logger)
			return
		case "import-json":
			runImportJSON(logger, os.Args[2:])
			return
		}
	}

	cfg, err := config.Load()
	if err != nil {
		logger.Fatalf("config: %v", err)
	}
	st, err := store.Open(cfg.DBPath)
	if err != nil {
		logger.Fatalf("open store: %v", err)
	}
	defer st.Close()

	tokens := auth.NewTokenManager(cfg.SessionSecret, cfg.PasswordHash, cfg.TokenTTL)
	svc := auth.NewService(cfg.Username, cfg.PasswordHash, tokens, cfg.AuthDisabled)
	svc.SetAPIKeys(st)
	bus := events.NewBus()
	bm := backup.New(st, cfg.DataDir, cfg.BackupKeepDays)
	srv := httpapi.New(cfg, st, egov.NewClient(), svc, bus, bm, logger)

	if cfg.AuthDisabled {
		logger.Printf("[auth] WARNING: ELAWS_AUTH_DISABLED=1 — API is unauthenticated")
	}

	httpServer := &http.Server{
		Addr:              fmt.Sprintf("%s:%d", cfg.Host, cfg.Port),
		Handler:           srv.Handler(),
		ReadHeaderTimeout: 10 * time.Second,
		IdleTimeout:       120 * time.Second,
	}

	bm.StartScheduler(logger.Printf)
	logger.Printf("[elaws-viewer] listening on http://%s:%d (version=%s, db=%s)", cfg.Host, cfg.Port, cfg.AppVersion, cfg.DBPath)

	go func() {
		if err := httpServer.ListenAndServe(); err != nil && !errors.Is(err, http.ErrServerClosed) {
			logger.Fatalf("serve: %v", err)
		}
	}()

	stop := make(chan os.Signal, 1)
	signal.Notify(stop, syscall.SIGINT, syscall.SIGTERM)
	<-stop
	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	_ = httpServer.Shutdown(ctx)
	logger.Printf("[elaws-viewer] stopped")
}

func runHashPassword() {
	data, err := io.ReadAll(io.LimitReader(os.Stdin, 4096))
	if err != nil {
		log.Fatalf("read password: %v", err)
	}
	password := strings.TrimRight(string(data), "\r\n")
	if password == "" {
		log.Fatal("password must be provided on stdin")
	}
	hash, err := auth.HashPassword(password)
	if err != nil {
		log.Fatalf("hash: %v", err)
	}
	fmt.Println(hash)
}

func runHealthcheck(logger *log.Logger) {
	port := os.Getenv("PORT")
	if port == "" {
		port = "3000"
	}
	client := http.Client{Timeout: 5 * time.Second}
	resp, err := client.Get("http://127.0.0.1:" + port + "/api/health")
	if err != nil {
		logger.Printf("healthcheck: %v", err)
		os.Exit(1)
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		logger.Printf("healthcheck: status %d", resp.StatusCode)
		os.Exit(1)
	}
}

func runImportJSON(logger *log.Logger, args []string) {
	fs := flag.NewFlagSet("import-json", flag.ExitOnError)
	dbPath := fs.String("db", "", "database path (default: ELAWS_DB_PATH or storage/cache.db)")
	_ = fs.Parse(args)
	if fs.NArg() != 1 {
		logger.Fatal("usage: elaws import-json [-db path] <bundle.json>")
	}
	// Migration must work before credentials are configured, so do not call
	// config.Load() (which requires ELAWS_USERNAME / ELAWS_PASSWORD_HASH).
	path := os.Getenv("ELAWS_DB_PATH")
	if path == "" {
		dataDir := os.Getenv("ELAWS_DATA_DIR")
		if dataDir == "" {
			dataDir = "storage"
		}
		path = filepath.Join(dataDir, "cache.db")
	}
	if *dbPath != "" {
		path = *dbPath
	}
	st, err := store.Open(path)
	if err != nil {
		logger.Fatalf("open store: %v", err)
	}
	defer st.Close()
	f, err := os.Open(fs.Arg(0))
	if err != nil {
		logger.Fatalf("open bundle: %v", err)
	}
	defer f.Close()
	var bundle store.Bundle
	if err := json.NewDecoder(f).Decode(&bundle); err != nil {
		logger.Fatalf("decode bundle: %v", err)
	}
	stats, err := st.ImportBundle(&bundle)
	if err != nil {
		logger.Fatalf("import: %v", err)
	}
	raw, _ := json.MarshalIndent(stats, "", "  ")
	fmt.Println(string(raw))
}
