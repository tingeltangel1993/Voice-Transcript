# Architektur

## Überblick

```
┌──────────────────────────── app (Android) ─────────────────────────────┐
│ UI (Jetpack Compose, MVVM)                                             │
│  Home · Transkription · Verlauf · Modelle · Vergleich · Aufnahme ·     │
│  Einstellungen · Wörterbuch        (je ein AndroidViewModel)           │
├────────────────────────────────────────────────────────────────────────┤
│ importer/      SharedIntentParser, AudioImporter (ContentResolver)     │
│ audio/         AudioDecoder (MediaExtractor+MediaCodec), AudioRecorder │
│ engine/        SherpaOnnxEngine (TranscriptionEngine), EngineManager   │
│ models/        ModelStore (lokal), ModelRepository (Status),           │
│   download/    ModelDownloader (EINZIGER Netzwerkcode), Worker         │
│ transcription/ TranscriptionManager (Warteschlange), ComparisonRunner  │
│ data/          Room (Verlauf, Wörterbuch), DataStore (Einstellungen)   │
└────────────────────────────────────────────────────────────────────────┘
┌──────────────────────────── core (reines Kotlin) ──────────────────────┐
│ engine/   TranscriptionEngine, EngineFactory, EngineOptions            │
│ audio/    Resampler, StreamingResampler, SegmentPlanner, WavIO,        │
│           FormatSniffer, Format                                         │
│ pipeline/ TranscriptionPipeline                                         │
│ text/     WordDiff, DictionaryCorrector, ColognePhonetics, Tokens      │
│ model/    ModelCatalog, ModelSelector                                   │
└────────────────────────────────────────────────────────────────────────┘
```

Die geforderte Trennung: UI · Audioimport (`importer`) · Audioverarbeitung (`audio` + `core/audio`) ·
Spracherkennung (`engine`, `core/engine`, `core/pipeline`) · Modellverwaltung (`models`, `core/model`) ·
Transkriptionsverlauf (`data`, `transcription`) · Lokale Datenbank (`data/db`) · Persönliches Wörterbuch
(`core/text/DictionaryCorrector`, `data/DictionaryRepository`).

## Ablauf einer WhatsApp-Sprachnachricht

1. WhatsApp sendet `ACTION_SEND` mit `content://…`-URI und MIME `audio/ogg`.
2. `MainActivity` → `MainViewModel.handleIntent` → `SharedIntentParser` liest `EXTRA_STREAM` bzw. `ClipData`.
3. `AudioImporter` kopiert die Datei sofort per `ContentResolver.openInputStream` in `cache/imports/`
   (die temporäre Leseberechtigung gilt nur kurz; ein Dateipfad wird nie vorausgesetzt). Format per Signatur.
4. `TranscriptionManager` wählt per `ModelSelector` ein **installiertes** Modell. Ist keins vorhanden, wird die
   Datei vorgemerkt und die Modellverwaltung geöffnet („1 Datei wartet“ → „Jetzt transkribieren“).
5. Navigation zur Transkriptionsansicht; der Auftrag läuft in einem app-weiten Scope weiter (Rotation, Bildschirmwechsel).
6. `AudioDecoder` dekodiert mit MediaCodec und gibt blockweise an `StreamingResampler` → 16 kHz mono float.
7. `TranscriptionPipeline`: `SegmentPlanner` teilt an der leisesten 300-ms-Stelle (max. 28 s Whisper, 60 s Parakeet,
   25 s Canary), stille Abschnitte werden übersprungen, Abschnitte in Reihenfolge erkannt und verbunden.
8. Optional `DictionaryCorrector`; Original + Korrekturen werden gespeichert.
9. Speichern in Room; Modell wird entladen, wenn die Warteschlange leer ist.

## Architekturentscheidungen

**ADR-1 – sherpa-onnx als einzige Laufzeit, whisper.cpp vorerst nicht integriert.**
sherpa-onnx führt alle geforderten Whisper-Größen *und* die deutschfähigen NeMo-Modelle (Parakeet, Canary) über
eine einzige, offiziell als AAR veröffentlichte Bibliothek aus (Apache-2.0, ONNX Runtime). whisper.cpp hätte einen
eigenen NDK-Build, eine zweite JNI-Schicht und ein zweites Modellformat (GGML, andere Downloadquellen) bedeutet –
für dieselben Whisper-Gewichte. Die `TranscriptionEngine`-Schnittstelle in `core` ist so gebaut, dass eine
`WhisperCppEngine` später nur `EngineFactory` implementieren und im Katalog ein neues `EngineKind` bekommen muss.

**ADR-2 – Reines Kotlin-Modul `core`.** Alles, was keine Android-API braucht (Resampling, Segmentierung, Pipeline,
Diff, Wörterbuch, Katalog), liegt in `core`. Dadurch ist es ohne Gerät testbar, und genau dieser Code wurde mit den
echten Modellen auf einer Desktop-JVM gegen die sherpa-onnx-JNI-Bibliothek getestet (siehe TESTING.md).
`SherpaOnnxEngine` hat bewusst keine `android.*`-Importe.

**ADR-3 – Immer nur ein geladenes Modell.** `EngineManager` serialisiert alle Erkennungen (Mutex), entlädt das alte
Modell vor dem Laden eines neuen und prüft vorher Gesamt- und freien Arbeitsspeicher. Der Vergleichsmodus lädt
die Modelle streng nacheinander. Nach Abschluss der Warteschlange wird das Modell freigegeben.

**ADR-4 – Persönliches Wörterbuch als nachgelagerte Korrektur.** Hotword-Biasing gibt es in sherpa-onnx nur für
Transducer mit `modified_beam_search` und zusätzlicher BPE-Vokabeldatei, die die verwendeten Parakeet-Archive nicht
enthalten; für Whisper/Canary bietet die API keine Wortliste. Deshalb für alle Engines dieselbe vorsichtige Korrektur:
ganze Wörter; explizite Varianten; reine Schreibweise; phonetisch (Kölner Phonetik **und** ≥ 70 % Schreibähnlichkeit,
gleiche Länge ± 33 %, nie bei ~300 häufigen deutschen Wörtern, nie über Satzzeichen hinweg). Jede Korrektur wird
mit Position gespeichert und angezeigt; der Rohtext bleibt abrufbar.

**ADR-5 – Dekodierung mit MediaCodec, minSdk 29.** Ogg/Opus (WhatsApp) wird ab Android 10 vom MediaExtractor
zuverlässig unterstützt; damit braucht die App keinen eigenen Opus-Decoder. WAV wird direkt gelesen.

**ADR-6 – Segmentierung an Sprechpausen statt fester Blöcke.** Whisper verarbeitet max. 30 s pro Aufruf. Statt fester
Schnitte (die Wörter zerteilen) wird an der leisesten Stelle im erlaubten Fenster geschnitten, ohne Überlappung (keine
doppelten Wörter), mindestens 3 s Rest am Ende. Vollständig stille Abschnitte werden übersprungen (Whisper erfindet
auf Stille sonst Text wie „Untertitel im Auftrag des ZDF“).

**ADR-7 – Downloads über WorkManager.** Vordergrund-Job (Typ `dataSync`) mit Benachrichtigung, Pause = Job abbrechen und
Teil-Datei behalten, Fortsetzen per HTTP-`Range`. Danach SHA-256, dann werden nur die benötigten int8-Dateien aus dem
`.tar.bz2` entpackt (temporäres Verzeichnis, atomares Umbenennen, Größenprüfung jeder Datei, Marker-Datei).

**ADR-8 – Datenschutz technisch abgesichert.**
- Netzwerkcode existiert nur in `models/download`; `NetworkIsolationTest` prüft das bei jedem Build.
- `ModelDownloader` erlaubt nur HTTPS zu `github.com` / `*.githubusercontent.com`-Release-Hosts, auch bei Weiterleitungen.
- `allowBackup=false` + `dataExtractionRules` schließen Cloud-Backup und Gerätetransfer aus.
- Netzwerksicherheitskonfiguration verbietet Klartext-HTTP.
- Keine Analytics-/Crash-/Cloud-SDKs (ebenfalls per Test geprüft).
- Der CI-Gerätetest transkribiert im **Flugmodus**.

**ADR-9 – Keine DI-Bibliothek.** Ein kleiner `AppContainer` reicht und vermeidet Annotation-Processing.

## Leistung (S23 Ultra)

- int8-Modelle, 4 Threads (große Kerne; mehr Threads erhöhen Wärme, bringen kaum Tempo). Einstellbar.
- Native Bibliotheken werden unkomprimiert aus der APK geladen.
- Audio wird blockweise dekodiert und resampelt; im Speicher liegt nur 16 kHz mono (≈ 3,8 MB/Minute). Grenze 3 h.
- `largeHeap` für große Aufnahmen; native Modelle liegen außerhalb des Java-Heaps.
