// Package probe verifies that the pinned protocol library is available to the
// native Android build. It deliberately has no account, network, message,
// credential, or pairing operations. It is not an authorised WhatsApp adapter.
package probe

import (
	"runtime"
	"runtime/debug"

	"go.mau.fi/whatsmeow"
)

// Compile-time checks of the reviewed upstream API, not calls to that API.
var (
	_ = (*whatsmeow.Client).PairPhone
	_ = (*whatsmeow.Client).Connect
	_ = (*whatsmeow.Client).Disconnect
)

// BuildInfo returns only build metadata; it does not instantiate a client.
func BuildInfo() string {
	info, ok := debug.ReadBuildInfo()
	if !ok {
		return "unverified"
	}
	for _, dep := range info.Deps {
		if dep.Path == "go.mau.fi/whatsmeow" && dep.Replace == nil {
			return runtime.GOOS + "/" + runtime.GOARCH + " " + runtime.Version() + " " + dep.Version
		}
	}
	return "unverified"
}

// Contract is an offline probe of the public configuration fields. It does
// not claim these fields enforce an end-to-end read-only connection.
func Contract() bool {
	candidate := &whatsmeow.Client{ManualHistorySyncDownload: true}
	return candidate.ManualHistorySyncDownload
}
