#!/usr/bin/env bash
# Runs on the CI emulator: installs the app, pushes Whisper Tiny into the app's private model
# directory, switches the emulator to AIRPLANE MODE and runs the instrumented tests
# (decoding of real WhatsApp-style files + real German transcription without network).
set -euxo pipefail
PKG=app.voicetranscriber.debug
./gradlew --no-daemon :app:installDebug :app:installDebugAndroidTest
adb shell run-as $PKG mkdir -p files/models/whisper-tiny
for f in build/test-model/whisper-tiny/*; do
  name=$(basename "$f")
  adb push "$f" /data/local/tmp/$name
  adb shell "cat /data/local/tmp/$name | run-as $PKG sh -c 'cat > files/models/whisper-tiny/$name'"
  adb shell rm /data/local/tmp/$name
done
adb shell run-as $PKG ls -l files/models/whisper-tiny
adb shell cmd connectivity airplane-mode enable || adb shell settings put global airplane_mode_on 1
sleep 3
adb shell dumpsys connectivity | grep -i "airplane\|NetworkAgentInfo" | head -5 || true
adb shell am instrument -w -r -e debug false $PKG.test/androidx.test.runner.AndroidJUnitRunner | tee instrumented-results.txt
adb shell cmd connectivity airplane-mode disable || true
if grep -q "FAILURES!!!" instrumented-results.txt || ! grep -q "^OK (" instrumented-results.txt; then
  echo "Instrumented tests failed"; exit 1
fi
