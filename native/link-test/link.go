// Package linktest is an explicitly user-operated, test-account-only link
// experiment. It never reads, exports or persists account messages or keys.
// No network action is taken by the constructor or by tests.
package linktest

import (
	"context"
	"crypto/tls"
	"database/sql"
	"encoding/json"
	"errors"
	"net"
	"regexp"
	"sync"
	"time"

	_ "github.com/mattn/go-sqlite3"
	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/store/sqlstore"
)

var internationalNumber = regexp.MustCompile(`^[1-9][0-9]{6,14}$`)
var attemptMu sync.Mutex

var linkingCode = regexp.MustCompile(`^[1-9A-HJ-NP-TV-Z]{8}$`)

// The upstream library returns XXXX-XXXX. Accept only the exact documented
// formatting, never arbitrary strings or a locally manufactured code.
func normalizeLinkingCode(value string) (string, bool) {
	if len(value) == 9 && value[4] == '-' {
		value = value[:4] + value[5:]
	}
	return value, linkingCode.MatchString(value)
}

// Safe classifications only: never expose raw protocol nodes, addresses,
// phone numbers, keys, or linking codes in diagnostics.
func classifyError(stage string, err error) string {
	if errors.Is(err, context.Canceled) {
		return "cancelled"
	}
	if errors.Is(err, context.DeadlineExceeded) {
		return "expired"
	}
	var iq *whatsmeow.IQError
	if errors.As(err, &iq) {
		switch iq.Code {
		case 400, 401, 403, 405, 406, 410, 419, 423:
			return "server_rejected"
		case 429:
			return "rate_limited"
		case 500, 503, 530:
			return "server_unavailable"
		default:
			return "server_error"
		}
	}
	var dns *net.DNSError
	if errors.As(err, &dns) {
		return "dns_failed"
	}
	var tlsErr *tls.CertificateVerificationError
	if errors.As(err, &tlsErr) {
		return "certificate_failed"
	}
	var netErr net.Error
	if errors.As(err, &netErr) && netErr.Timeout() {
		return "network_timeout"
	}
	return stage + "_failed"
}

// Exercise the actual upstream schema in a disposable in-memory database.
// Does not construct a connected client or access account data.
func CheckLocalStore() bool {
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	c, err := openMemoryStore(ctx)
	if err != nil {
		return false
	}
	defer c.Close()
	return c.NewDevice() != nil
}
func openMemoryStore(ctx context.Context) (*sqlstore.Container, error) {
	db, err := sql.Open("sqlite3", "file::memory:?cache=private&_foreign_keys=on")
	if err != nil {
		return nil, err
	}
	db.SetMaxOpenConns(1)
	db.SetMaxIdleConns(1)
	c := sqlstore.NewWithDB(db, "sqlite3", nil)
	if err = c.Upgrade(ctx); err != nil {
		c.Close()
		return nil, err
	}
	return c, nil
}

// LinkTest can run one manually requested experiment at a time.
// The temporary SQL database is memory only. No messaging methods are exported.
type LinkTest struct {
	mu          sync.Mutex
	cancel      context.CancelFunc
	active      bool
	state       string
	code        string
	startedAt   time.Time
	diagnostics []diagnosticEvent
}

func NewLinkTest() *LinkTest { return &LinkTest{state: "idle"} }

func (l *LinkTest) Snapshot() string {
	l.mu.Lock()
	defer l.mu.Unlock()
	b, _ := json.Marshal(struct {
		State string `json:"state"`
		Code  string `json:"code,omitempty"`
	}{l.state, l.code})
	return string(b)
}

func (l *LinkTest) Start(number string, confirmedTestAccount bool) bool {
	if !confirmedTestAccount || !internationalNumber.MatchString(number) {
		return false
	}
	l.mu.Lock()
	defer l.mu.Unlock()
	if l.active || !attemptMu.TryLock() {
		return false
	}
	ctx, cancel := context.WithTimeout(context.Background(), 120*time.Second)
	l.cancel = cancel
	l.active = true
	l.state = "connecting"
	l.code = ""
	l.startedAt = time.Now()
	l.diagnostics = nil
	l.recordStageLocked("attempt_started")
	go l.run(ctx, cancel, number)
	return true
}

func (l *LinkTest) Cancel() {
	l.mu.Lock()
	defer l.mu.Unlock()
	if l.cancel != nil {
		l.state = "cancelling"
		l.code = ""
		l.recordStageLocked("cancel_requested")
		l.cancel()
	}
}

func (l *LinkTest) run(ctx context.Context, cancel context.CancelFunc, number string) {
	defer attemptMu.Unlock()
	outcome := "connection_failed"
	defer func() {
		cancel()
		l.mu.Lock()
		defer l.mu.Unlock()
		l.code = ""
		l.active = false
		l.cancel = nil
		l.state = outcome
		l.recordStageLocked("cleanup_complete")
		l.recordStageLocked("terminal")
	}()
	// Memory-only local database. No account session can survive this test.
	c, err := openMemoryStore(ctx)
	if err != nil {
		outcome = classifyError("storage", err)
		return
	}
	defer c.Close()
	l.recordStage("storage_ready")
	cli := whatsmeow.NewClient(c.NewDevice(), nil)
	cli.EnableAutoReconnect = false
	cli.InitialAutoReconnect = false
	cli.DisableLoginAutoReconnect = true
	cli.ManualHistorySyncDownload = true
	cli.DisableManualHistorySyncReceipt = true
	cli.AutomaticMessageRerequestFromPhone = false
	cli.EnableDecryptedEventBuffer = false
	cli.AutoTrustIdentity = false
	l.recordStage("client_initialised")
	defer func() { l.recordStage("local_disconnect_started"); cli.Disconnect() }()
	events, err := cli.GetQRChannel(ctx)
	if err != nil {
		outcome = classifyError("initialisation", err)
		return
	}
	l.recordStage("channel_ready")
	if err = cli.ConnectContext(ctx); err != nil {
		outcome = classifyError("connection", err)
		return
	}
	l.recordStage("socket_connect_returned")
	issued := false
	for {
		select {
		case <-ctx.Done():
			if ctx.Err() == context.DeadlineExceeded {
				outcome = "expired"
			} else {
				outcome = "cancelled"
			}
			return
		case item, ok := <-events:
			if !ok {
				outcome = "closed"
				return
			}
			switch item.Event {
			case "code":
				if issued {
					continue
				}
				// The documented library requires an accepted browser/OS label. No QR
				// is exposed. The account owner explicitly approves in official WhatsApp.
				l.recordStage("code_request_started")
				code, err := cli.PairPhone(ctx, number, false, whatsmeow.PairClientAndroid, "Chrome (Android)")
				number = ""
				if err != nil {
					outcome = classifyError("request", err)
					return
				}
				code, valid := normalizeLinkingCode(code)
				if !valid {
					outcome = "invalid_response_format"
					return
				}
				l.mu.Lock()
				if ctx.Err() != nil {
					l.mu.Unlock()
					outcome = "cancelled"
					return
				}
				l.code = code
				l.state = "code_ready"
				l.recordStageLocked("code_ready")
				l.mu.Unlock()
				issued = true
			case "success":
				// PairSuccess is not the authenticated Connected event. This
				// temporary experiment stops here and cannot prove a usable link.
				l.recordStage("handshake_observed")
				outcome = "handshake_observed_connection_unverified"
				return
			case "error":
				outcome = classifyError("pairing", item.Error)
				return
			case "err-client-outdated":
				outcome = "client_outdated"
				return
			case "err-unexpected-state":
				outcome = "unexpected_state"
				return
			case "timeout":
				outcome = "expired"
				return
			case "passkey-request", "passkey-confirmation":
				outcome = "additional_verification_required"
				return
			default:
				outcome = "link_failed"
				return
			}
		}
	}
}
