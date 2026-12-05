package linktest

import (
	"encoding/json"
	"strings"
	"testing"
	"time"
)

func TestDiagnosticsWhitelistBoundAndNoSecrets(t *testing.T) {
	l := NewLinkTest()
	l.startedAt = time.Now()
	l.code = "synthetic-secret-code"
	l.recordStage("attempt_started")
	l.recordStage("synthetic-private-data")
	l.recordStage("handshake_observed")
	var events []diagnosticEvent
	raw := l.Diagnostics()
	if err := json.Unmarshal([]byte(raw), &events); err != nil {
		t.Fatal(err)
	}
	if len(events) != 2 || events[0].Stage != "attempt_started" || events[1].Stage != "handshake_observed" || events[1].ElapsedMS < 0 || strings.Contains(raw, "synthetic") {
		t.Fatal("unsafe or incorrect diagnostic event sequence")
	}
	for i := 0; i < 100; i++ {
		l.recordStage("terminal")
	}
	if len(l.diagnostics) != 32 {
		t.Fatal("diagnostics not bounded")
	}
}
