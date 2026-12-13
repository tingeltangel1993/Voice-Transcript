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
# Cut ALL connectivity: airplane mode + Wi-Fi + mobile data, then verify that the network is really gone.
adb shell cmd connectivity airplane-mode enable || adb shell settings put global airplane_mode_on 1
adb shell svc wifi disable || true
adb shell svc data disable || true
for i in $(seq 1 30); do
  if ! adb shell ping -c 1 -W 2 10.0.2.2 >/dev/null 2>&1 && ! adb shell ping -c 1 -W 2 8.8.8.8 >/dev/null 2>&1; then
    echo "Emulator is offline (no route to host/gateway)."; break
  fi
  echo "still online, waiting ($i)"; sleep 2
  if [ "$i" = 30 ]; then echo "Could not take the emulator offline"; exit 1; fi
done
adb shell dumpsys connectivity | grep -i "Active default network" || true
adb shell am instrument -w -r -e debug false -e requireOffline true $PKG.test/androidx.test.runner.AndroidJUnitRunner | tee instrumented-results.txt
adb shell cmd connectivity airplane-mode disable || true
adb shell svc wifi enable || true
adb shell svc data enable || true
if grep -q "FAILURES!!!" instrumented-results.txt || ! grep -q "^OK (" instrumented-results.txt; then
  echo "Instrumented tests failed"; exit 1
fi
