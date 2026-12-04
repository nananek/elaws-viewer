package auth

import (
	"strings"
	"testing"
	"time"
)

func TestTokenIssueValidateRevoke(t *testing.T) {
	m := NewTokenManager("secret", "hash", time.Hour)
	token, _, err := m.Issue("me")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(token, ".") {
		t.Fatalf("token is not compact: %q", token)
	}
	sub, err := m.Validate(token)
	if err != nil || sub != "me" {
		t.Fatalf("validate: sub=%q err=%v", sub, err)
	}
	m.Revoke(token)
	if _, err := m.Validate(token); err == nil {
		t.Fatal("revoked token accepted")
	}
}

func TestTokenTamperAndExpiry(t *testing.T) {
	m := NewTokenManager("secret", "hash", time.Hour)
	token, _, err := m.Issue("me")
	if err != nil {
		t.Fatal(err)
	}
	if _, err := m.Validate(token + "x"); err == nil {
		t.Fatal("tampered token accepted")
	}

	expired := NewTokenManager("secret", "hash", -time.Second)
	tok, _, err := expired.Issue("me")
	if err != nil {
		t.Fatal(err)
	}
	if _, err := expired.Validate(tok); err != ErrExpiredToken {
		t.Fatalf("want ErrExpiredToken, got %v", err)
	}
}
