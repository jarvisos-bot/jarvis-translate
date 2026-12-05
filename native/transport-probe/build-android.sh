#!/usr/bin/env sh
# Offline-only dependency probe. Requires the previously accepted SDK license and pinned tools.
set -eu
cd "$(dirname "$0")"
: "${ANDROID_HOME:?Set the Android SDK directory}"
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/28.2.13676358"
export GOTOOLCHAIN=go1.27.4
export GOMAXPROCS=2
export GOFLAGS=-buildvcs=false
export PATH="${JARVIS_MOBILE_BIN:-$HOME/.local/share/jarvis-translate-tools/bin}:$(go env GOROOT)/bin:$PATH"
command -v gomobile >/dev/null
command -v gobind >/dev/null
go version -m "$(command -v gomobile)" | grep -F 'v0.0.0-20261202152028-1141fba19917' >/dev/null
go version -m "$(command -v gobind)" | grep -F 'v0.0.0-20261202152028-1141fba19917' >/dev/null
grep -F 'Pkg.Revision = 28.2.13676358' "$ANDROID_NDK_HOME/source.properties" >/dev/null
go mod verify
go test -p=2 ./...
mkdir -p build
gomobile bind -target=android/arm64,android/amd64 -androidapi=28 -o build/transport-probe.aar .
python3 - <<'PY'
from pathlib import Path
import zipfile, hashlib, struct, io
p = Path('build/transport-probe.aar')
with zipfile.ZipFile(p) as z:
    assert z.testzip() is None
    for abi, expected in [('arm64-v8a', 183), ('x86_64', 62)]:
        data = z.read('jni/'+abi+'/libgojni.so')
        assert data[:6] == b'\x7fELF\x02\x01'
        assert struct.unpack_from('<H',data,18)[0] == expected
    with zipfile.ZipFile(io.BytesIO(z.read('classes.jar'))) as classes:
        assert 'probe/Probe.class' in classes.namelist()
print('Verified dual-ABI AAR SHA-256:',hashlib.sha256(p.read_bytes()).hexdigest())
PY
