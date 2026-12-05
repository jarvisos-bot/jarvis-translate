package linktest

import (
	"encoding/json"
	"time"
)

// Diagnostic events contain fixed stage names and relative timings only.
// They never carry protocol payloads, addresses, account IDs, codes or keys.
type diagnosticEvent struct {
	Stage     string `json:"stage"`
	ElapsedMS int64  `json:"elapsed_ms"`
}

func allowedDiagnosticStage(stage string) bool {
	switch stage {
	case "attempt_started", "storage_ready", "client_initialised", "channel_ready", "socket_connect_returned", "code_request_started", "code_ready", "handshake_observed", "local_disconnect_started", "cleanup_complete", "cancel_requested", "terminal":
		return true
	}
	return false
}
func (l *LinkTest) recordStage(stage string) {
	if !allowedDiagnosticStage(stage) {
		return
	}
	l.mu.Lock()
	defer l.mu.Unlock()
	l.recordStageLocked(stage)
}
func (l *LinkTest) recordStageLocked(stage string) {
	if !allowedDiagnosticStage(stage) || len(l.diagnostics) >= 32 || l.startedAt.IsZero() {
		return
	}
	l.diagnostics = append(l.diagnostics, diagnosticEvent{stage, time.Since(l.startedAt).Milliseconds()})
}

// Diagnostics is deliberately separate from Snapshot, which holds the code.
func (l *LinkTest) Diagnostics() string {
	l.mu.Lock()
	defer l.mu.Unlock()
	events := append([]diagnosticEvent{}, l.diagnostics...)
	b, _ := json.Marshal(events)
	return string(b)
}
