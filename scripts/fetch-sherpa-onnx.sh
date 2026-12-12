#!/usr/bin/env bash
# Downloads the official sherpa-onnx Android AAR (Apache-2.0) and verifies its SHA-256.
# The AAR contains the Kotlin API and the native libraries (ONNX Runtime + sherpa-onnx JNI).
set -euo pipefail
VERSION=2.0.4
SHA256=1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc
DIR="$(cd "$(dirname "$0")/.." && pwd)/app/libs"
FILE="$DIR/sherpa-onnx-$VERSION.aar"
mkdir -p "$DIR"
if [ -f "$FILE" ] && echo "$SHA256  $FILE" | sha256sum -c --status; then
  echo "sherpa-onnx $VERSION AAR already present."
  exit 0
fi
curl -fL --retry 3 -o "$FILE.tmp" "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$VERSION/sherpa-onnx-$VERSION.aar"
echo "$SHA256  $FILE.tmp" | sha256sum -c -
mv "$FILE.tmp" "$FILE"
echo "Saved $FILE"
