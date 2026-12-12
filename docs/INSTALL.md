# Installation

## APK auf das Galaxy S23 Ultra bringen

1. Auf GitHub im Repository unter **Releases** die neueste `VoiceTranscriber-<nr>.apk` öffnen
   (oder unter **Actions → letzter Lauf → Artifacts → VoiceTranscriber-APK**).
2. APK auf dem Handy herunterladen und antippen.
3. Beim ersten Mal fragt Android, ob der Browser/die Dateien-App „Unbekannte Apps installieren“ darf → erlauben.
4. Installieren. Ggf. meldet Google Play Protect eine unbekannte App → „Trotzdem installieren“.

## Erster Start

1. App öffnen → **Modell herunterladen**.
2. Empfehlung für Deutsch auf dem S23 Ultra:
   - **Parakeet TDT 0.6B v3** (487 MB Download) – sehr genau und schnell, setzt Satzzeichen.
   - **Whisper Small** (639 MB) oder **Whisper Turbo** (564 MB) als Alternative.
   - **Canary 180M Flash** (154 MB) wenn es klein sein soll.
3. Nach dem Download funktioniert alles im **Flugmodus**.

## WhatsApp-Sprachnachricht transkribieren

Sprachnachricht im Chat **lange drücken → Teilen (Pfeil-Symbol) → Voice Transcriber**.
Die Transkriptionsansicht öffnet sich und startet sofort mit dem gewählten Modell.
Mehrere Sprachnachrichten können gleichzeitig markiert und geteilt werden.

## Updates und Signatur

Die APK wird mit einem Schlüssel signiert. Android installiert Updates nur, wenn der Schlüssel gleich bleibt.

- **Standard:** Signatur mit dem Entwicklungs-Schlüssel `keystore/voicetranscriber-dev.jks` aus dem Repository.
  Updates über neue Builds funktionieren damit problemlos. Nachteil: Wer Zugriff auf das Repository hat,
  könnte ebenfalls „Updates“ signieren. Bei einem privaten Repository ist das unkritisch.
- **Eigener Schlüssel (empfohlen bei öffentlichem Repository):** Keystore erzeugen und als GitHub-Secrets hinterlegen:
  ```bash
  keytool -genkeypair -keystore release.jks -alias voicetranscriber -keyalg RSA -keysize 3072 -validity 10000
  base64 -w0 release.jks   # Ausgabe als Secret VT_KEYSTORE_BASE64
  ```
  Weitere Secrets: `VT_KEYSTORE_PASSWORD`, `VT_KEY_ALIAS`, `VT_KEY_PASSWORD`.
  Achtung: Ein Schlüsselwechsel erfordert einmalig Deinstallation der alten App (der Verlauf geht dabei verloren).

## Lokal bauen

```bash
bash scripts/fetch-sherpa-onnx.sh
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```
