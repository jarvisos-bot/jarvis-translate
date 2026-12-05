package probe

import (
	"strings"
	"testing"
)

func TestContract(t *testing.T) {
	if !Contract() {
		t.Fatal("reviewed configuration contract unavailable")
	}
}

func TestProbeMetadata(t *testing.T) {
	info := BuildInfo()
	if strings.Contains(info, "\n") || len(info) > 256 {
		t.Fatal("unexpected probe metadata")
	}
	// The host test runner may omit dependency build metadata. Never treat
	// absent metadata as proof of a pinned library.
	t.Log(info)
}
