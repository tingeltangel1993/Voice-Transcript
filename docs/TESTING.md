# Tests und Ergebnisse

Es gibt drei Testebenen. Simulierte Transkriptionsergebnisse werden nirgends als Ersatz für echte Modelltests verwendet
(nur der Pipeline-Unit-Test nutzt eine Attrappe, um Reihenfolge/Abdeckung der Abschnitte zu prüfen).

| Ebene | Wo | Was |
|---|---|---|
| Unit-Tests `core` | jeder Build (lokal + GitHub Actions) | Resampler, Streaming-Resampler, Segmentierung, WAV, Formaterkennung mit echten Dateien, Diff, Kölner Phonetik, Wörterbuch, Pipeline, Katalog, Modellauswahl |
| Unit-Tests `app` | jeder Build | `NetworkIsolationTest`: Netzwerk-APIs nur im Downloader, keine Tracking-/Cloud-SDKs, Backup aus, nur HTTPS, Teilen-Filter registriert |
| Gerätetests (`androidTest`) | GitHub Actions, Android-14-Emulator, **Flugmodus** | MediaCodec-Dekodierung echter Dateien, Teilen-Intents, ContentResolver-Import, Room-Persistenz, **echte deutsche Transkription mit Whisper Tiny** |
| Echte Modelltests | lokal (Cloud-Rechner), App-Code gegen sherpa-onnx-JNI | alle 7 Modelle × 8 deutsche Audiodateien, gemessene Zeiten, WER, RAM, ohne Netzwerk |

## Ergebnisse der lokalen Läufe (12.12.2026)

- `core`-Unit-Tests: **34 bestanden, 0 fehlgeschlagen**.
- Echte Modelltests: **56 Läufe (7 Modelle × 8 Dateien), alle erfolgreich**. Tabellen: [MODELS.md](MODELS.md).
- Netzwerkfreiheit: Transkription in einem Linux-Netzwerk-Namespace **ohne jede Netzwerkschnittstelle** ausgeführt –
  Ergebnis identisch (Parakeet, WER 3,3 %). Ein Kontrollaufruf von github.com schlug im selben Namespace fehl.
- Downloader: Whisper-Tiny-Archiv über die echte GitHub-URL geladen, nach 20 MB angehalten, per HTTP-Range fortgesetzt;
  SHA-256 des Ergebnisses stimmt mit dem Katalog überein. Ein nicht erlaubter Host (example.com) wird abgewiesen.

## Gerätetests über GitHub Actions

Job „On-device tests“: Emulator (API 34, x86_64) → App installieren → Whisper Tiny (SHA-256-geprüft) in das private
Modellverzeichnis der App kopieren → **Flugmodus an** → `am instrument`. Ergebnis wird als Artefakt
`instrumented-test-results` gespeichert.

**Ergebnis (GitHub Actions, 14.12.2026): `OK (19 tests)`** auf Android 14 (Emulator x86_64). Vor dem Testlauf wurden
Flugmodus, WLAN und mobile Daten abgeschaltet; das Skript wartet, bis weder Gateway noch Internet erreichbar sind
(„Active default network: none“), und `RealTranscriptionTest` prüft zusätzlich selbst, dass kein Netzwerk aktiv ist.
Darin enthalten: Android-MediaCodec-Dekodierung von Ogg/Opus, Opus, M4A (Stereo), MP3, AAC, WebM, WAV; beschädigte
Dateien → saubere Fehlermeldung; Teilen-Intents; Import per ContentResolver; Room-Persistenz nach Wiederöffnen;
echte deutsche Transkription mit Whisper Tiny (WER < 40 %, „Anna“ und „Büro“ erkannt) über den kompletten App-Pfad.

Hinweis zum ersten Lauf: Dort meldete der Emulator nach „Flugmodus an“ noch aktive WLAN-/Mobilverbindungen. Dieser Lauf
zählt daher nicht als Offline-Nachweis; das Skript wurde entsprechend verschärft.

## Zuordnung zu den geforderten Tests

| # | Test | Abdeckung | Status |
|---|---|---|---|
| 1 | WhatsApp-Sprachnachricht über Teilen empfangen | `ShareIntentTest` (SEND, SEND_MULTIPLE, ClipData, VIEW, Manifest löst `audio/ogg`, `audio/ogg; codecs=opus`, `audio/opus` … auf, Import über ContentResolver) | CI ✔; **auf dem S23 Ultra mit echtem WhatsApp bitte einmal manuell prüfen** |
| 2 | OGG/OPUS importieren | `MoreCoreTest.sniffsRealFiles`, `AudioDecoderTest.whatsappOggOpus/oggOpusHumanVoice`, echte Transkription | lokal ✔, CI ✔ |
| 3 | M4A importieren | Sniffer, `AudioDecoderTest.m4aStereoAac`, echte Transkription (Stereo 44,1 kHz) | lokal ✔, CI ✔ |
| 4 | MP3 importieren | Sniffer, `AudioDecoderTest.mp3`, echte Transkription | lokal ✔, CI ✔ |
| 5 | Whisper Tiny installieren und verwenden | Download+SHA lokal ✔; echte Transkription ✔; auf dem Emulator im Flugmodus `RealTranscriptionTest` | lokal ✔, CI ✔ |
| 6 | Whisper Base | echte Transkription aller Testdateien | lokal ✔ |
| 7 | Whisper Small | echte Transkription aller Testdateien | lokal ✔ |
| 8 | Whisper Medium | echte Transkription aller Testdateien (RTF ≈ 2,8 auf 2 Kernen) | lokal ✔ |
| 9 | Mehrere Modelle vergleichen | dieselben 8 Dateien mit 7 Modellen, gemessene Zeiten; Diff-Logik `TextTest.diff*` | lokal ✔ |
| 10 | Transkription im Flugmodus | Netzwerk-Namespace ohne Interfaces ✔; Emulator im Flugmodus (CI) | lokal ✔, CI ✔ |
| 11 | App ohne Internet starten | App enthält keinen Start-Netzwerkcode (`NetworkIsolationTest`); Instrumented-Run im Flugmodus | CI ✔ |
| 12 | Transkriptionen nach Neustart | `DatabaseTest.persistsAcrossReopenAndSearches` | CI ✔ |
| 13 | Fehlerhafte Audiodateien | `kaputt.ogg` (Zufallsdaten), `kaputt2.ogg` (abgeschnitten) → verständliche Fehlermeldung statt Absturz | CI ✔ |
| 14 | Lange Sprachnachrichten | 78,9 s und 126,6 s echte Läufe (3–7 Abschnitte), 185-s-Segmentierungstest, Stille-Erkennung | lokal ✔ |
| 15 | Modell löschen und erneut herunterladen | Download/Resume/SHA lokal ✔; Löschen = Verzeichnis entfernen, Verlauf unberührt (getrennte Speicherorte) | lokal ✔ / manuell |
| 16 | Persönliches Wörterbuch | 9 Unit-Tests; in echten Läufen korrekt: „Meier“→„Meyer“, „Vereinschein“→„Vereinsheim“; „mehr“, „mir“ bleiben unverändert | lokal ✔ |

## Manuelle Checkliste auf dem Galaxy S23 Ultra

1. APK installieren, App öffnen → Status „Kein Modell installiert“.
2. WhatsApp-Sprachnachricht teilen → App öffnet Modellverwaltung mit „1 Datei wartet“.
3. Parakeet herunterladen, während des Downloads **Pausieren**, dann **Fortsetzen** → Download läuft weiter.
4. „Jetzt transkribieren“ → Text erscheint, Kopieren/Teilen/Speichern testen.
5. Flugmodus einschalten, weitere Sprachnachricht teilen → funktioniert.
6. Zweites Modell (z. B. Canary) laden → Vergleich mit derselben Nachricht → Zeiten und markierte Unterschiede.
7. App schließen und wieder öffnen → Verlauf vorhanden, Suche funktioniert.
8. Wörterbuch: Namen eines Kontakts eintragen → erneute Transkription zeigt die Korrektur und „Original anzeigen“.
9. Ein Modell löschen → Verlauf bleibt erhalten; erneut herunterladen.
