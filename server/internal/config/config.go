package config

import (
	"bufio"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"time"
)

type Config struct {
	Host           string
	Port           int
	DataDir        string
	DBPath         string
	WebDir         string
	AppVersion     string
	Username       string
	PasswordHash   string
	SessionSecret  string
	TokenTTL       time.Duration
	AuthDisabled   bool
	AllowedOrigins []string
	BackupKeepDays int
	TrustedProxy   bool
}

func Load() (Config, error) {
	_ = loadDotEnv(".env")

	cfg := Config{
		Host:           env("HOST", "0.0.0.0"),
		DataDir:        env("ELAWS_DATA_DIR", "storage"),
		WebDir:         env("ELAWS_WEB_DIR", filepath.Join("web", "dist")),
		AppVersion:     env("APP_VERSION", "dev"),
		Username:       env("ELAWS_USERNAME", ""),
		PasswordHash:   env("ELAWS_PASSWORD_HASH", ""),
		SessionSecret:  env("ELAWS_SESSION_SECRET", ""),
		TokenTTL:       30 * 24 * time.Hour,
		AuthDisabled:   env("ELAWS_AUTH_DISABLED", "0") == "1",
		BackupKeepDays: 14,
		TrustedProxy:   env("ELAWS_TRUST_PROXY", "0") == "1",
	}

	port, err := strconv.Atoi(env("PORT", "3000"))
	if err != nil || port < 1 || port > 65535 {
		return Config{}, fmt.Errorf("invalid PORT: %q", os.Getenv("PORT"))
	}
	cfg.Port = port

	if v := os.Getenv("ELAWS_TOKEN_TTL_HOURS"); v != "" {
		n, err := strconv.Atoi(v)
		if err != nil || n < 1 {
			return Config{}, fmt.Errorf("invalid ELAWS_TOKEN_TTL_HOURS: %q", v)
		}
		cfg.TokenTTL = time.Duration(n) * time.Hour
	}
	if v := os.Getenv("ELAWS_BACKUP_KEEP_DAYS"); v != "" {
		n, err := strconv.Atoi(v)
		if err != nil || n < 1 {
			return Config{}, fmt.Errorf("invalid ELAWS_BACKUP_KEEP_DAYS: %q", v)
		}
		cfg.BackupKeepDays = n
	}
	if v := os.Getenv("ELAWS_ALLOWED_ORIGINS"); v != "" {
		for _, part := range strings.Split(v, ",") {
			if s := strings.TrimSpace(part); s != "" {
				cfg.AllowedOrigins = append(cfg.AllowedOrigins, s)
			}
		}
	}

	if cfg.DBPath == "" {
		cfg.DBPath = filepath.Join(cfg.DataDir, "cache.db")
	}
	if v := os.Getenv("ELAWS_DB_PATH"); v != "" {
		cfg.DBPath = v
	}

	if !cfg.AuthDisabled {
		if cfg.Username == "" {
			return Config{}, errors.New("ELAWS_USERNAME is required (or set ELAWS_AUTH_DISABLED=1 for local development)")
		}
		if cfg.PasswordHash == "" {
			return Config{}, errors.New("ELAWS_PASSWORD_HASH is required (generate one with: elaws hash-password)")
		}
	}

	return cfg, nil
}

func env(key, fallback string) string {
	if v, ok := os.LookupEnv(key); ok {
		return v
	}
	return fallback
}

// loadDotEnv reads a small KEY=VALUE file. Existing environment variables win,
// so `docker run -e ...` and CI can override the file without editing it.
func loadDotEnv(path string) error {
	f, err := os.Open(path)
	if err != nil {
		return err
	}
	defer f.Close()

	scanner := bufio.NewScanner(f)
	for scanner.Scan() {
		line := strings.TrimSpace(scanner.Text())
		if line == "" || strings.HasPrefix(line, "#") {
			continue
		}
		line = strings.TrimPrefix(line, "export ")
		key, value, ok := strings.Cut(line, "=")
		if !ok {
			continue
		}
		key = strings.TrimSpace(key)
		value = strings.TrimSpace(value)
		if key == "" {
			continue
		}
		if len(value) >= 2 {
			if (value[0] == '"' && value[len(value)-1] == '"') ||
				(value[0] == '\'' && value[len(value)-1] == '\'') {
				value = value[1 : len(value)-1]
			}
		}
		if _, exists := os.LookupEnv(key); !exists {
			_ = os.Setenv(key, value)
		}
	}
	return scanner.Err()
}
