# Voice Transcriber

**„Deine Sprachnachrichten. Dein Text. Deine Daten.“**

Android-App, die WhatsApp-Sprachnachrichten und andere Audiodateien **vollständig offline** in Text umwandelt.
Die Spracherkennung läuft ausschließlich auf dem Smartphone (sherpa-onnx / ONNX Runtime, CPU).
Es gibt kein Backend, keine Cloud-KI, keine OpenAI- oder Google-Dienste, kein Tracking.

Primäres Zielgerät: Samsung Galaxy S23 Ultra (arm64-v8a). Läuft auf Android 10 (API 29) und neuer.

## Funktionen

| Bereich | Umsetzung |
|---|---|
| WhatsApp-Integration | Teilen-Ziel für `ACTION_SEND`, `ACTION_SEND_MULTIPLE`, „Öffnen mit“ (`ACTION_VIEW`); `content://`-URIs über `ContentResolver`, Kopie in den privaten Cache, Transkription startet sofort |
| Formate | OGG/Opus (WhatsApp), OPUS, M4A/AAC, MP3, WAV, AAC (ADTS), WebM, MP4 – Dekodierung mit Android-MediaCodec, Format per Datei-Signatur erkannt |
| Audioverarbeitung | Mono-Downmix, hochwertiges Resampling auf 16 kHz (Kaiser-gefensterter Sinc, Streaming), Aufteilung langer Aufnahmen an Sprechpausen, Stille wird übersprungen |
| Modelle | Whisper Tiny/Base/Small/Medium/Turbo, NVIDIA Parakeet TDT 0.6B v3, NVIDIA Canary 180M Flash – alle mit Deutsch, offizielle sherpa-onnx-Releases, SHA-256-geprüft |
| Modellverwaltung | Download nur auf Knopfdruck, Speicherbedarf vorab, Fortschritt, Pause/Fortsetzen (HTTP-Range), Integritätsprüfung, Löschen ohne Verlust von Transkriptionen |
| Modellvergleich | Gleiche Datei mit mehreren Modellen nacheinander, echte gemessene Zeiten, Echtzeitfaktor, farbige Wort-Unterschiede, Übereinstimmung in % |
| Automatische Modellwahl | Schnellstes / Qualität / Zuletzt verwendet / Manuell – nur installierte lokale Modelle |
| Verlauf | Room-Datenbank, Suche, Kopieren, Teilen, Export als .txt, Einzel- und Komplettlöschung |
| Persönliches Wörterbuch | Vorsichtige, nachvollziehbare Nachkorrektur (Varianten, Schreibweise, Kölner Phonetik), Original jederzeit abrufbar |
| Aufnahme | In-App-Aufnahme (16 kHz mono WAV) mit Pause/Fortsetzen |
| Design | Jetpack Compose, Material 3, Hell/Dunkel/System, eine dezente Akzentfarbe |

## Projektstruktur

```
core/   reines Kotlin (ohne Android): Engine-Schnittstelle, Resampler, Segmentierung, Pipeline,
        Wort-Diff, Wörterbuch-Korrektur, Modellkatalog, Formaterkennung  → lokal testbar
app/    Android-App (Kotlin, Compose, MVVM, Room, WorkManager, sherpa-onnx AAR)
docs/   Architektur, Modelle, Lizenzen, Tests, Installation
scripts/ Abruf der sherpa-onnx-AAR und des Testmodells (mit Prüfsummen), CI-Skript
```

Details: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) · [docs/MODELS.md](docs/MODELS.md) ·
[docs/LICENSES.md](docs/LICENSES.md) · [docs/TESTING.md](docs/TESTING.md) · [docs/INSTALL.md](docs/INSTALL.md)

## Bauen

Voraussetzungen: JDK 17, Android SDK (compileSdk 35).

```bash
bash scripts/fetch-sherpa-onnx.sh        # lädt sherpa-onnx-2.0.4.aar (SHA-256 geprüft) nach app/libs
./gradlew :core:test :app:testDebugUnitTest
./gradlew :app:assembleRelease           # → app/build/outputs/apk/release/app-release.apk
```

Die GitHub-Action `.github/workflows/android.yml` baut bei jedem Push die APK, führt Unit-Tests aus,
testet auf einem Emulator (Flugmodus, echtes Whisper-Modell, echte Audiodateien) und veröffentlicht die APK
auf `main` als GitHub-Release.

## Datenschutz in einem Satz

Nur der Modell-Download (`ModelDownloader`, ausschließlich github.com-Release-Hosts, nur HTTPS) nutzt das Netz –
ein Unit-Test (`NetworkIsolationTest`) stellt sicher, dass kein anderer Code Netzwerk-APIs verwendet.
