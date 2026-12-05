package linktest

import (
	"context"
	"database/sql"
	"fmt"
	"go.mau.fi/whatsmeow"
	"net"
	"strings"
	"testing"
)

func TestIdleAndInvalidConsent(t *testing.T) {
	l := NewLinkTest()
	if l.Snapshot() != `{"state":"idle"}` {
		t.Fatal("not idle")
	}
	for _, n := range []string{"", "0000000", "abc", "+15555555555", "1234567890123456"} {
		if l.Start(n, true) {
			t.Fatal("invalid number accepted")
		}
	}
	if l.Start("15555555555", false) {
		t.Fatal("missing consent accepted")
	}
	l.Cancel()
	if !strings.Contains(l.Snapshot(), `"idle"`) {
		t.Fatal("unexpected transition")
	}
}
func TestLocalCodeFormat(t *testing.T) {
	for _, v := range []string{"ABCDEFGH", "12345678", "1A2B3C4D"} {
		if !linkingCode.MatchString(v) {
			t.Fatal("valid format rejected")
		}
	}
	for _, v := range []string{"00000000", "ABCDEFG", "ABCDEFIO", "ABCDEFGHI"} {
		if linkingCode.MatchString(v) {
			t.Fatal("invalid format accepted")
		}
	}
}

func TestOneAttemptAndMemoryIsolation(t *testing.T) {
	attemptMu.Lock()
	defer attemptMu.Unlock()
	if NewLinkTest().Start("15555555555", true) {
		t.Fatal("concurrent attempt accepted")
	}
	open := func() *sql.DB {
		db, e := sql.Open("sqlite3", "file::memory:?cache=private&_foreign_keys=on")
		if e != nil {
			t.Fatal(e)
		}
		db.SetMaxOpenConns(1)
		db.SetMaxIdleConns(1)
		t.Cleanup(func() { db.Close() })
		return db
	}
	a, b := open(), open()
	if _, e := a.Exec("CREATE TABLE fixture (id INTEGER)"); e != nil {
		t.Fatal(e)
	}
	var count int
	if e := b.QueryRow("SELECT count(*) FROM sqlite_master WHERE name='fixture'").Scan(&count); e != nil || count != 0 {
		t.Fatal("temporary databases are not isolated", e)
	}
	var seq int
	var name, path string
	if e := a.QueryRow("PRAGMA database_list").Scan(&seq, &name, &path); e != nil || path != "" {
		t.Fatal("database was not memory only", e)
	}
	if e := a.QueryRow("PRAGMA foreign_keys").Scan(&count); e != nil || count != 1 {
		t.Fatal("foreign keys not enabled", e)
	}
}

func TestUpstreamCodeFormatting(t *testing.T) {
	for _, v := range []string{"ABCD-EFGH", "ABCDEFGH"} {
		got, ok := normalizeLinkingCode(v)
		if !ok || got != "ABCDEFGH" {
			t.Fatal("documented response format rejected")
		}
	}
	for _, v := range []string{"AB-CDEFGH", "ABCD--EFGH", "ABCD EFGH", "abcd-efgh", "ABCD-EFG0"} {
		if _, ok := normalizeLinkingCode(v); ok {
			t.Fatal("invalid response format accepted")
		}
	}
}
func TestSafeErrorClasses(t *testing.T) {
	for _, tc := range []struct {
		err  error
		want string
	}{{fmt.Errorf("wrapped: %w", whatsmeow.ErrIQForbidden), "server_rejected"}, {whatsmeow.ErrIQRateOverLimit, "rate_limited"}, {whatsmeow.ErrIQServiceUnavailable, "server_unavailable"}, {&net.DNSError{Err: "sensitive synthetic detail", Name: "fixture.invalid"}, "dns_failed"}, {context.Canceled, "cancelled"}, {fmt.Errorf("sensitive synthetic detail"), "request_failed"}} {
		if got := classifyError("request", tc.err); got != tc.want {
			t.Fatalf("unexpected safe classification %s", got)
		}
	}
}
func TestActualLocalSchema(t *testing.T) {
	if !CheckLocalStore() {
		t.Fatal("upstream schema failed")
	}
}
