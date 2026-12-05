// Package linktest is an explicitly user-operated, test-account-only link
// experiment. It never reads, exports or persists account messages or keys.
// No network action is taken by the constructor or by tests.
package linktest

import (
	"context"
	"database/sql"
	"encoding/json"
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

// LinkTest can run one manually requested experiment at a time.
// The temporary SQL database is memory only. No messaging methods are exported.
type LinkTest struct {
	mu     sync.Mutex
	cancel context.CancelFunc
	active bool
	state  string
	code   string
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
	go l.run(ctx, cancel, number)
	return true
}

func (l *LinkTest) Cancel() {
	l.mu.Lock()
	defer l.mu.Unlock()
	if l.cancel != nil {
		l.state = "cancelling"
		l.code = ""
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
	}()
	// Memory-only local database. No account session can survive this test.
	db, err := sql.Open("sqlite3", "file::memory:?cache=private&_foreign_keys=on")
	if err != nil {
		return
	}
	db.SetMaxOpenConns(1)
	db.SetMaxIdleConns(1)
	c := sqlstore.NewWithDB(db, "sqlite3", nil)
	defer c.Close()
	if c.Upgrade(ctx) != nil {
		return
	}
	cli := whatsmeow.NewClient(c.NewDevice(), nil)
	cli.EnableAutoReconnect = false
	cli.InitialAutoReconnect = false
	cli.DisableLoginAutoReconnect = true
	cli.ManualHistorySyncDownload = true
	cli.DisableManualHistorySyncReceipt = true
	cli.AutomaticMessageRerequestFromPhone = false
	cli.EnableDecryptedEventBuffer = false
	cli.AutoTrustIdentity = false
	defer cli.Disconnect()
	events, err := cli.GetQRChannel(ctx)
	if err != nil {
		return
	}
	if cli.ConnectContext(ctx) != nil {
		return
	}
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
				code, err := cli.PairPhone(ctx, number, false, whatsmeow.PairClientAndroid, "Chrome (Android)")
				number = ""
				if err != nil || !linkingCode.MatchString(code) {
					outcome = "request_failed"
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
				l.mu.Unlock()
				issued = true
			case "success":
				outcome = "linked_test_complete"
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
