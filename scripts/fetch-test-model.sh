#!/usr/bin/env bash
# Downloads Whisper Tiny (official sherpa-onnx release), verifies SHA-256 and extracts the
# int8 runtime files into build/test-model/whisper-tiny (used by the on-device CI test).
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/build/test-model"
SHA256=c46116994e539aa165266d96b325252728429c12535eb9d8b6a2b10f129e66b1
mkdir -p "$OUT/whisper-tiny"
ARCHIVE="$OUT/sherpa-onnx-whisper-tiny.tar.bz2"
[ -f "$ARCHIVE" ] || curl -fL --retry 3 -o "$ARCHIVE" https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-tiny.tar.bz2
echo "$SHA256  $ARCHIVE" | sha256sum -c -
tar xjf "$ARCHIVE" -C "$OUT" sherpa-onnx-whisper-tiny/tiny-encoder.int8.onnx sherpa-onnx-whisper-tiny/tiny-decoder.int8.onnx sherpa-onnx-whisper-tiny/tiny-tokens.txt
mv "$OUT"/sherpa-onnx-whisper-tiny/* "$OUT/whisper-tiny/"
ls -la "$OUT/whisper-tiny"
