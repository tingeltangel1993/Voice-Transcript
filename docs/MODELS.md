# Modelle

Alle Modelle stammen aus den **offiziellen Releases des sherpa-onnx-Projekts**
(https://github.com/k2-fsa/sherpa-onnx/releases/tag/asr-models). Die Download-URLs wurden am 12.12.2026 abgerufen,
die Archive vollständig geladen, entpackt, per SHA-256 vermessen und mit echter deutscher Sprache getestet.
Es gibt keine erfundenen Links. Die App lädt das Archiv, prüft SHA-256, entpackt **nur** die int8-Dateien und löscht das Archiv.

Laufzeit für alle Modelle: **sherpa-onnx 2.0.4** (Android-AAR, ONNX Runtime, CPU, arm64-v8a). Abtastrate 16 kHz mono.

## Katalog

| Modell | Projekt | Familie | Sprachen | Download | Speicher installiert | RAM (gemessen*) | Lizenz | Engine-Typ |
|---|---|---|---|---|---|---|---|---|
| Whisper Tiny | OpenAI / sherpa-onnx | Whisper | 99 inkl. Deutsch | 116 MB | 104 MB | ≈ 0,55 GB | MIT | Whisper |
| Whisper Base | OpenAI / sherpa-onnx | Whisper | 99 inkl. Deutsch | 208 MB | 161 MB | ≈ 0,78 GB | MIT | Whisper |
| Whisper Small | OpenAI / sherpa-onnx | Whisper | 99 inkl. Deutsch | 639 MB | 375 MB | ≈ 1,4 GB | MIT | Whisper |
| Whisper Medium | OpenAI / sherpa-onnx | Whisper | 99 inkl. Deutsch | 1,93 GB | 946 MB | ≈ 3,2 GB | MIT | Whisper |
| Whisper Turbo (large-v3-turbo) | OpenAI / sherpa-onnx | Whisper | 99 inkl. Deutsch | 564 MB | 1,04 GB | ≈ 2,5 GB | MIT | Whisper |
| Parakeet TDT 0.6B v3 | NVIDIA / sherpa-onnx | NeMo FastConformer-TDT (Transducer) | 25 europäische inkl. Deutsch | 487 MB | 671 MB | ≈ 1,3 GB | CC BY 4.0 | NeMo-Transducer |
| Canary 180M Flash | NVIDIA / sherpa-onnx | NeMo Canary (FastConformer + Transformer) | de, en, es, fr | 154 MB | 207 MB | ≈ 0,78 GB | CC BY 4.0 | NeMo-Canary |

\* Spitzen-Arbeitsspeicher des Testprozesses (inkl. Java-Laufzeit) bei 127 s Audio. Die App prüft vor dem Laden,
ob genügend RAM frei ist, und lädt immer nur ein Modell.

### Download-Quellen und Prüfsummen

| Datei | Bytes | SHA-256 |
|---|---|---|
| sherpa-onnx-whisper-tiny.tar.bz2 | 116204861 | c46116994e539aa165266d96b325252728429c12535eb9d8b6a2b10f129e66b1 |
| sherpa-onnx-whisper-base.tar.bz2 | 207557382 | 911b2083efd7c0dca2ac3b358b75222660dc09fb716d64fbfc417ba6c99ff3de |
| sherpa-onnx-whisper-small.tar.bz2 | 639387718 | 486a46afbb7ba798507190ffe02fea2dd726049af212e774537efac6afb210a6 |
| sherpa-onnx-whisper-medium.tar.bz2 | 1931372882 | 614b1172557049069d846c29d9399640bce83a4dd6c580decebd9ce2a4f32c33 |
| sherpa-onnx-whisper-turbo.tar.bz2 | 563790207 | b11acbbcd660b44a8e0df33724feb5aaa709cf65668f2823d59f656312544f22 |
| sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8.tar.bz2 | 487211443 | 1495e91b59d7fc53ddca91f3431758ec99f8fa253fdb0e1e851be0f72b14b0f9 |
| sherpa-onnx-nemo-canary-180m-flash-en-es-de-fr-int8.tar.bz2 | 153692328 | 7a38ed8b13f014ad632b09ff8d22e0c6f1359dd046af9235d281dfae841b9ab9 |
| sherpa-onnx-2.0.4.aar (Laufzeit, Build) | 58117176 | 1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc |

Basis-URL der Modelle: `https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/<Datei>`

### Verwendete Dateien je Modell

| Modell | Encoder | Decoder | Joiner | Tokens |
|---|---|---|---|---|
| Whisper * | `<size>-encoder.int8.onnx` | `<size>-decoder.int8.onnx` | – | `<size>-tokens.txt` |
| Parakeet v3 | `encoder.int8.onnx` | `decoder.int8.onnx` | `joiner.int8.onnx` | `tokens.txt` |
| Canary 180M Flash | `encoder.int8.onnx` | `decoder.int8.onnx` | – | `tokens.txt` |

### Warum diese Alternativen (und welche nicht)

Geprüft wurde für jedes sherpa-onnx-Modell: Deutsch unterstützt? Android/arm64 via sherpa-onnx-AAR lauffähig?
Offizielles Release-Asset mit stabiler URL? Lizenz?

- **Parakeet TDT 0.6B v3** – 25 europäische Sprachen inkl. Deutsch (Modellkarte), CC BY 4.0, im Test die schnellste
  Erkennung bei sehr niedriger Fehlerrate, Satzzeichen und Großschreibung. **Empfehlung für den Alltag.**
- **Canary 180M Flash** – Deutsch/Englisch/Spanisch/Französisch, CC BY 4.0, klein (154 MB) und genau.
- Nicht aufgenommen: SenseVoice (kein Deutsch), Moonshine (nur Englisch), Zipformer-/Paraformer-Modelle (Chinesisch/
  Englisch), Dolphin (asiatische Sprachen), Cohere Transcribe 14-lang (1,7 GB, Lizenz nicht eindeutig geprüft),
  Omnilingual 1600 (sehr breit, für Deutsch nicht besser), Whisper large-v3 (1,07 GB, Turbo ist schneller bei ähnlicher Qualität).

## Gemessene Ergebnisse (echte Modelle, echte Audiodateien)

Messumgebung: Linux-Cloud-Rechner, **2 x86-CPU-Kerne**, 2 Threads; ausgeführt wurde der **App-Code selbst**
(`SherpaOnnxEngine`, `TranscriptionPipeline`, `SegmentPlanner`, `Resampler`, `DictionaryCorrector`) gegen die offizielle
sherpa-onnx-2.0.4-JNI-Bibliothek. Die Dateien wurden zuvor wie auf Android in PCM dekodiert (Opus → 48 kHz).
**Auf dem Galaxy S23 Ultra sind die Zeiten anders** (anderer Prozessor, 4 Threads) – die App misst sie im
Vergleichsmodus auf dem Gerät selbst.

WER = Wortfehlerrate gegenüber dem Referenztext (Groß-/Kleinschreibung und Satzzeichen ignoriert; Zahlen wie „15.“ statt
„fünfzehnte“ zählen als Fehler, die echte Fehlerrate ist also eher niedriger). Echtzeitfaktor = Erkennungszeit / Audiodauer.
Wörterbuch im Test: „Meyer“, „Schneider“, „Vereinsheim“.

| Modell | Laden | Ø WER | WER WhatsApp 11,8 s | WER 78,9 s | WER 126,6 s | Echtzeitfaktor (78,9 s) | Spitzen-RAM |
|---|---|---|---|---|---|---|---|
| Whisper Tiny | 0.6 s | 17.7 % | 16.7 % | 21.1 % | 23.3 % | 0.11 | 555 MB |
| Whisper Base | 0.8 s | 14.0 % | 20.0 % | 10.3 % | 14.6 % | 0.22 | 773 MB |
| Whisper Small | 10.4 s | 6.0 % | 6.7 % | 6.1 % | 8.3 % | 0.76 | 1356 MB |
| Whisper Medium | 26.2 s | 2.2 % | 0.0 % | 5.6 % | 7.0 % | 2.89 | 3177 MB |
| Whisper Turbo | 18.0 s | 1.4 % | 0.0 % | 3.8 % | 4.0 % | 0.56 | 2417 MB |
| Parakeet TDT 0.6B v3 | 2.8 s | 3.1 % | 3.3 % | 5.6 % | 5.6 % | 0.09 | 1269 MB |
| Canary 180M Flash | 2.0 s | 3.3 % | 3.3 % | 3.3 % | 4.0 % | 0.25 | 787 MB |

### Beispiel: dieselbe 11,8-s-Sprachnachricht (WhatsApp-Format Ogg/Opus 16 kbit/s)

Referenz: *Hallo Anna, ich bin gerade noch im Büro und schaffe es heute leider erst um halb acht. Kannst du bitte schon mal beim Bäcker Brötchen holen? Danke dir, bis später!*

- **Whisper Tiny:** Hallo Anna, ich bin gerade noch im Büro und schaff es heute leider erst umreibacht. Kannst du bitte schon mal beim Bäcker berühltchen holen. Danke dir, bis später.
- **Whisper Base:** Hallo Anna, ich bin gerade noch im Büro und schaff es heute leider erst umheilbar. Kannst du bitte schon mal beim Wecker Berötchen holen. Danke dir, bis später.
- **Whisper Small:** Hallo Anna, ich bin gerade noch im Büro und schaff es heute leider erst um halb acht. Kannst du bitte schon mal beim Bäcker Berötchen holen? Danke dir, bis später.
- **Whisper Medium:** Hallo Anna, ich bin gerade noch im Büro und schaffe es heute leider erst um halb acht. Kannst du bitte schon mal beim Bäcker Brötchen holen? Danke dir, bis später.
- **Whisper Turbo:** Hallo Anna, ich bin gerade noch im Büro und schaffe es heute leider erst um halb acht. Kannst du bitte schon mal beim Bäcker Brötchen holen? Danke dir, bis später.
- **Parakeet TDT 0.6B v3:** Hallo Anna, ich bin gerade noch im Büro und schaffe es heute leider erst um halb acht. Kannst bitte schon mal beim Bäcker Brötchen holen. Danke dir, bis später.
- **Canary 180M Flash:** Hallo Anna . Ich bin gerade noch im Büro und schaff es heute leider erst um halb acht . Kannst du bitte schon mal beim Bäcker Brötchen holen ? Danke dir bis später


(Canary setzte Leerzeichen vor Satzzeichen; die App entfernt diese rein typografisch. Gezeigt ist die Rohausgabe des Testlaufs.)

### Alle Einzelmessungen

| Modell | Datei | Audio | Erkennung | Echtzeitfaktor | Abschnitte (still) | WER | Wörterbuch-Korrekturen |
|---|---|---|---|---|---|---|---|
| Whisper Tiny | Mensch, 2,8 s, Ogg/Opus | 2.8 s | 0.4 s | 0.13 | 1 (0) | 0.0 % | – |
| Whisper Tiny | WhatsApp-Stil, 11,8 s, Opus | 11.8 s | 1.2 s | 0.10 | 1 (0) | 16.7 % | – |
| Whisper Tiny | 11,8 s, M4A Stereo 44,1 kHz | 11.8 s | 1.1 s | 0.09 | 1 (0) | 20.0 % | – |
| Whisper Tiny | 11,8 s, WebM/Opus | 11.8 s | 1.1 s | 0.10 | 1 (0) | 20.0 % | – |
| Whisper Tiny | 78,9 s, Ogg/Opus | 78.9 s | 8.9 s | 0.11 | 4 (0) | 21.1 % | – |
| Whisper Tiny | 78,9 s, MP3 | 78.9 s | 8.3 s | 0.10 | 4 (0) | 17.4 % | – |
| Whisper Tiny | 126,6 s, Ogg/Opus | 126.6 s | 13.9 s | 0.11 | 6 (0) | 23.3 % | Meier->Meyer |
| Whisper Tiny | 35 s Stille + 11,8 s Sprache | 46.8 s | 1.3 s | 0.03 | 2 (1) | 23.3 % | – |
| Whisper Base | Mensch, 2,8 s, Ogg/Opus | 2.8 s | 0.6 s | 0.23 | 1 (0) | 0.0 % | – |
| Whisper Base | WhatsApp-Stil, 11,8 s, Opus | 11.8 s | 2.0 s | 0.17 | 1 (0) | 20.0 % | – |
| Whisper Base | 11,8 s, M4A Stereo 44,1 kHz | 11.8 s | 2.1 s | 0.17 | 1 (0) | 20.0 % | – |
| Whisper Base | 11,8 s, WebM/Opus | 11.8 s | 2.0 s | 0.17 | 1 (0) | 20.0 % | – |
| Whisper Base | 78,9 s, Ogg/Opus | 78.9 s | 17.0 s | 0.22 | 4 (0) | 10.3 % | – |
| Whisper Base | 78,9 s, MP3 | 78.9 s | 16.8 s | 0.21 | 4 (0) | 10.3 % | – |
| Whisper Base | 126,6 s, Ogg/Opus | 126.6 s | 24.6 s | 0.19 | 6 (0) | 14.6 % | – |
| Whisper Base | 35 s Stille + 11,8 s Sprache | 46.8 s | 2.8 s | 0.06 | 2 (1) | 16.7 % | – |
| Whisper Small | Mensch, 2,8 s, Ogg/Opus | 2.8 s | 2.1 s | 0.75 | 1 (0) | 0.0 % | – |
| Whisper Small | WhatsApp-Stil, 11,8 s, Opus | 11.8 s | 7.2 s | 0.61 | 1 (0) | 6.7 % | – |
| Whisper Small | 11,8 s, M4A Stereo 44,1 kHz | 11.8 s | 7.8 s | 0.66 | 1 (0) | 6.7 % | – |
| Whisper Small | 11,8 s, WebM/Opus | 11.8 s | 5.7 s | 0.48 | 1 (0) | 6.7 % | – |
| Whisper Small | 78,9 s, Ogg/Opus | 78.9 s | 59.8 s | 0.76 | 4 (0) | 6.1 % | Vereinschein->Vereinsheim |
| Whisper Small | 78,9 s, MP3 | 78.9 s | 64.6 s | 0.82 | 4 (0) | 6.6 % | Meier->Meyer;Vereinschein->Vereinsheim |
| Whisper Small | 126,6 s, Ogg/Opus | 126.6 s | 79.4 s | 0.63 | 6 (0) | 8.3 % | Vereinschein->Vereinsheim;Meier->Meyer |
| Whisper Small | 35 s Stille + 11,8 s Sprache | 46.8 s | 8.2 s | 0.17 | 2 (1) | 6.7 % | – |
| Whisper Medium | Mensch, 2,8 s, Ogg/Opus | 2.8 s | 9.8 s | 3.58 | 1 (0) | 0.0 % | – |
| Whisper Medium | WhatsApp-Stil, 11,8 s, Opus | 11.8 s | 32.5 s | 2.76 | 1 (0) | 0.0 % | – |
| Whisper Medium | 11,8 s, M4A Stereo 44,1 kHz | 11.8 s | 30.2 s | 2.56 | 1 (0) | 0.0 % | – |
| Whisper Medium | 11,8 s, WebM/Opus | 11.8 s | 23.7 s | 2.01 | 1 (0) | 0.0 % | – |
| Whisper Medium | 78,9 s, Ogg/Opus | 78.9 s | 227.9 s | 2.89 | 4 (0) | 5.6 % | Vereinschein->Vereinsheim |
| Whisper Medium | 78,9 s, MP3 | 78.9 s | 219.4 s | 2.78 | 4 (0) | 4.7 % | Vereinschein->Vereinsheim |
| Whisper Medium | 126,6 s, Ogg/Opus | 126.6 s | 340.5 s | 2.69 | 6 (0) | 7.0 % | – |
| Whisper Medium | 35 s Stille + 11,8 s Sprache | 46.8 s | 32.3 s | 0.69 | 2 (1) | 0.0 % | – |
| Whisper Turbo | Mensch, 2,8 s, Ogg/Opus | 2.8 s | 2.1 s | 0.76 | 1 (0) | 0.0 % | – |
| Whisper Turbo | WhatsApp-Stil, 11,8 s, Opus | 11.8 s | 5.6 s | 0.47 | 1 (0) | 0.0 % | – |
| Whisper Turbo | 11,8 s, M4A Stereo 44,1 kHz | 11.8 s | 6.1 s | 0.51 | 1 (0) | 0.0 % | – |
| Whisper Turbo | 11,8 s, WebM/Opus | 11.8 s | 5.6 s | 0.47 | 1 (0) | 0.0 % | – |
| Whisper Turbo | 78,9 s, Ogg/Opus | 78.9 s | 44.3 s | 0.56 | 4 (0) | 3.8 % | Meier->Meyer;Vereinschein->Vereinsheim |
| Whisper Turbo | 78,9 s, MP3 | 78.9 s | 40.3 s | 0.51 | 4 (0) | 3.8 % | Meier->Meyer;Vereinschein->Vereinsheim |
| Whisper Turbo | 126,6 s, Ogg/Opus | 126.6 s | 74.7 s | 0.59 | 6 (0) | 4.0 % | Meier->Meyer;Vereinschein->Vereinsheim;Meier->Meyer |
| Whisper Turbo | 35 s Stille + 11,8 s Sprache | 46.8 s | 8.0 s | 0.17 | 2 (1) | 0.0 % | – |
| Parakeet TDT 0.6B v3 | Mensch, 2,8 s, Ogg/Opus | 2.8 s | 0.3 s | 0.11 | 1 (0) | 0.0 % | – |
| Parakeet TDT 0.6B v3 | WhatsApp-Stil, 11,8 s, Opus | 11.8 s | 1.1 s | 0.09 | 1 (0) | 3.3 % | – |
| Parakeet TDT 0.6B v3 | 11,8 s, M4A Stereo 44,1 kHz | 11.8 s | 1.1 s | 0.09 | 1 (0) | 0.0 % | – |
| Parakeet TDT 0.6B v3 | 11,8 s, WebM/Opus | 11.8 s | 1.1 s | 0.09 | 1 (0) | 3.3 % | – |
| Parakeet TDT 0.6B v3 | 78,9 s, Ogg/Opus | 78.9 s | 7.3 s | 0.09 | 3 (0) | 5.6 % | Vereinschein->Vereinsheim |
| Parakeet TDT 0.6B v3 | 78,9 s, MP3 | 78.9 s | 7.2 s | 0.09 | 3 (0) | 7.0 % | Vereinschein->Vereinsheim |
| Parakeet TDT 0.6B v3 | 126,6 s, Ogg/Opus | 126.6 s | 13.9 s | 0.11 | 5 (0) | 5.6 % | Vereinschein->Vereinsheim |
| Parakeet TDT 0.6B v3 | 35 s Stille + 11,8 s Sprache | 46.8 s | 2.9 s | 0.06 | 2 (1) | 0.0 % | – |
| Canary 180M Flash | Mensch, 2,8 s, Ogg/Opus | 2.8 s | 0.4 s | 0.15 | 1 (0) | 0.0 % | – |
| Canary 180M Flash | WhatsApp-Stil, 11,8 s, Opus | 11.8 s | 2.1 s | 0.18 | 1 (0) | 3.3 % | – |
| Canary 180M Flash | 11,8 s, M4A Stereo 44,1 kHz | 11.8 s | 2.4 s | 0.20 | 1 (0) | 3.3 % | – |
| Canary 180M Flash | 11,8 s, WebM/Opus | 11.8 s | 1.9 s | 0.16 | 1 (0) | 6.7 % | – |
| Canary 180M Flash | 78,9 s, Ogg/Opus | 78.9 s | 19.8 s | 0.25 | 5 (0) | 3.3 % | Vereinsschein->Vereinsheim;Vereinsschein->Vereinsheim |
| Canary 180M Flash | 78,9 s, MP3 | 78.9 s | 19.3 s | 0.24 | 4 (0) | 2.8 % | Vereinsschein->Vereinsheim |
| Canary 180M Flash | 126,6 s, Ogg/Opus | 126.6 s | 28.5 s | 0.23 | 7 (0) | 4.0 % | Vereinsschein->Vereinsheim |
| Canary 180M Flash | 35 s Stille + 11,8 s Sprache | 46.8 s | 4.1 s | 0.09 | 2 (1) | 3.3 % | – |

## Bewertung im Katalog

Die Sterne/Punkte „Qualität“ und „Tempo“ in der App beruhen auf diesen Messungen (relativ zueinander):

| Modell | Qualität (1–5) | Tempo (1–5) |
|---|---|---|
| Whisper Tiny | 1 | 5 |
| Whisper Base | 2 | 5 |
| Whisper Small | 3 | 3 |
| Whisper Medium | 5 | 1 |
| Whisper Turbo | 5 | 3 |
| Parakeet TDT 0.6B v3 | 4 | 5 |
| Canary 180M Flash | 4 | 4 |

Automatische Auswahl: „Schnellstes Modell“ wählt unter den installierten das mit höchstem Tempo (bei Gleichstand höhere
Qualität) – mit Parakeet installiert also Parakeet. „Qualitätsmodell“ wählt höchste Qualität (bei Gleichstand schneller).
