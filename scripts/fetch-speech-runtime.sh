#!/bin/sh
# Fetch the pinned public Android runtime, not any user data.
set -eu
cd "$(dirname "$0")/.."
mkdir -p app/libs
file=app/libs/sherpa-onnx-2.0.3.aar
hash=4c766e2e74c9d33d595338c21fe3b305c73ba45d47e96a235675c33142a2ec50
if [ -f "$file" ] && printf '%s  %s\n' "$hash" "$file" | sha256sum -c; then exit 0; fi
curl --fail --location --show-error --silent --retry 2 --connect-timeout 15 --max-time 180 https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.3/sherpa-onnx-2.0.3.aar -o "$file.part"
printf '%s  %s\n' "$hash" "$file.part" | sha256sum -c
mv "$file.part" "$file"
