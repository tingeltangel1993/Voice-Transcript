# Lizenzen

## Software in der APK

| Komponente | Version | Lizenz | Quelle |
|---|---|---|---|
| sherpa-onnx (Kotlin-API + JNI) | 2.0.4 | Apache License 2.0 | https://github.com/k2-fsa/sherpa-onnx |
| ONNX Runtime (in der sherpa-onnx-AAR enthalten) | – | MIT | https://github.com/microsoft/onnxruntime |
| Apache Commons Compress | 1.27.1 | Apache License 2.0 | https://commons.apache.org/proper/commons-compress/ |
| AndroidX (Core, Lifecycle, Activity, Navigation, Room, DataStore, WorkManager) | siehe `gradle/libs.versions.toml` | Apache License 2.0 | https://developer.android.com/jetpack/androidx |
| Jetpack Compose, Material 3, Material Icons | BOM 2024.12.01 | Apache License 2.0 | https://developer.android.com/jetpack/compose |
| Kotlin, kotlinx.coroutines | 2.1.0 / 1.9.0 | Apache License 2.0 | https://kotlinlang.org |

Die sherpa-onnx-AAR wird nicht im Repository mitgeliefert, sondern beim Build von der offiziellen
GitHub-Release-Seite geladen und per SHA-256 (`1a0408dd…905efc`) geprüft (`scripts/fetch-sherpa-onnx.sh`).

## Spracherkennungsmodelle (nicht in der APK, Download durch den Nutzer)

| Modell | Gewichte von | Lizenz der Gewichte | ONNX-Export |
|---|---|---|---|
| Whisper Tiny / Base / Small / Medium | OpenAI | MIT (https://github.com/openai/whisper/blob/main/LICENSE) | k2-fsa/sherpa-onnx (Apache-2.0-Projekt) |
| Whisper Turbo (large-v3-turbo) | OpenAI | MIT | k2-fsa/sherpa-onnx |
| Parakeet TDT 0.6B v3 | NVIDIA | CC BY 4.0 (Modellkarte https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3) | k2-fsa/sherpa-onnx |
| Canary 180M Flash | NVIDIA | CC BY 4.0 (Modellkarte https://huggingface.co/nvidia/canary-180m-flash) | k2-fsa/sherpa-onnx |

Hinweise:
- **MIT** erlaubt Nutzung, Veränderung und Weitergabe; der Lizenztext muss bei Weitergabe beiliegen.
- **CC BY 4.0** erlaubt auch kommerzielle Nutzung; verlangt Namensnennung (NVIDIA, Modellname, Link zur Lizenz).
  Die App nennt Hersteller, Modell und Lizenz in der Modellverwaltung (Details) und unter Einstellungen → Lizenzen.
- Die README im Parakeet-Archiv von sherpa-onnx bestätigt: Gewichte von NVIDIA unter CC BY 4.0, Export-Code Apache-2.0.
- NVIDIA bietet Parakeet über seinen eigenen Katalog zusätzlich unter der „NVIDIA Open Model License“ an; die hier
  verwendete Fassung stammt von Hugging Face, wo die Modellkarte CC BY 4.0 angibt.
- Die App verteilt keine Modelldateien selbst; sie lädt sie auf Wunsch des Nutzers aus den offiziellen
  sherpa-onnx-Releases (https://github.com/k2-fsa/sherpa-onnx/releases/tag/asr-models).

Dies ist eine technische Übersicht und keine Rechtsberatung.

## Testdaten

- `mensch_de.*` – Ausschnitt `test_wavs/de.wav` aus dem sherpa-onnx-Modellarchiv (Canary/Parakeet), reale Sprecheraufnahme.
- `kurz_*`, `lang_*`, `sehrlang_*`, `whatsapp_*` – synthetische deutsche Sprache, lokal erzeugt mit Piper-Stimmen
  `de_DE-thorsten-medium` und `de_DE-kerstin-low` (beide Stimmen laut Model Card CC0; aus den sherpa-onnx `tts-models`-Releases), danach mit
  ffmpeg wie WhatsApp als Ogg/Opus (16 kbit/s, VoIP) sowie als M4A, MP3, WebM codiert.
