package app.voicetranscriber.core.model

/** Which sherpa-onnx recognizer type a model needs. */
enum class EngineKind { WHISPER, NEMO_TRANSDUCER, NEMO_CANARY }

enum class FileRole { ENCODER, DECODER, JOINER, TOKENS }

/** A file inside the download archive that is kept after installation. */
data class ModelFile(val role: FileRole, val archivePath: String, val bytes: Long) {
    /** File name on the device (flat inside the model directory). */
    val fileName: String get() = archivePath.substringAfterLast('/')
}

data class ModelSpec(
    val id: String,
    val name: String,
    /** Developer / project of the model weights and of the ONNX export. */
    val vendor: String,
    val family: String,
    /** ISO 639-1 codes. */
    val languages: List<String>,
    val description: String,
    val engine: EngineKind,
    val archiveUrl: String,
    val archiveSha256: String,
    val archiveBytes: Long,
    val files: List<ModelFile>,
    /** Rough peak RAM while transcribing (measured on desktop CPU, see docs/MODELS.md). */
    val ramBytes: Long,
    /** 1 (low) .. 5 (very high), relative ranking for German speech. */
    val quality: Int,
    /** 1 (slow) .. 5 (very fast), relative ranking on the same device. */
    val speed: Int,
    val runtime: String,
    val license: String,
    val licenseUrl: String,
    val modelPage: String,
    /** Longest segment passed to the recognizer in one call. */
    val maxSegmentSeconds: Float,
) {
    val installedBytes: Long get() = files.sumOf { it.bytes }
    /** Free storage needed while installing: archive + extracted files. */
    val requiredFreeBytesForInstall: Long get() = archiveBytes + installedBytes
    val supportsGerman: Boolean get() = "de" in languages
    fun file(role: FileRole): ModelFile? = files.firstOrNull { it.role == role }
}

/**
 * Central model catalog.
 *
 * All archives are official release assets of the sherpa-onnx project
 * (https://github.com/k2-fsa/sherpa-onnx/releases/tag/asr-models). Sizes and SHA-256
 * checksums were computed from the downloaded files on 2026-12-12. Only the int8 files
 * needed at runtime are extracted; the archive is deleted after installation.
 */
object ModelCatalog {

    const val RUNTIME = "sherpa-onnx 2.0.4 (ONNX Runtime, CPU, arm64-v8a)"
    private const val RELEASE = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/"

    /** Whisper supports 99 languages; listed here are the most common ones (used for checks like "supports German"). */
    private const val WHISPER_LANGS =
        "de,en,fr,es,it,nl,pt,pl,tr,ru,uk,cs,sv,da,no,fi,hu,ro,el,bg,hr,sk,sl,lt,lv,et,ca,ar,he,fa,hi,ja,ko,zh,vi,id,th"
    private val PARAKEET_LANGS = listOf(
        "de", "en", "fr", "es", "it", "nl", "pt", "pl", "ru", "uk", "cs", "sk", "sl", "hr", "bg",
        "da", "sv", "fi", "et", "lv", "lt", "hu", "ro", "el", "mt",
    )

    private fun whisper(
        size: String, name: String, sha: String, archiveBytes: Long,
        enc: Long, dec: Long, ram: Long, quality: Int, speed: Int, description: String,
    ): ModelSpec {
        val dir = "sherpa-onnx-whisper-$size"
        return ModelSpec(
            id = "whisper-$size",
            name = name,
            vendor = "OpenAI (Gewichte) · k2-fsa/sherpa-onnx (ONNX-Export)",
            family = "Whisper",
            languages = WHISPER_LANGS.split(','),
            description = description,
            engine = EngineKind.WHISPER,
            archiveUrl = "$RELEASE$dir.tar.bz2",
            archiveSha256 = sha,
            archiveBytes = archiveBytes,
            files = listOf(
                ModelFile(FileRole.ENCODER, "$dir/$size-encoder.int8.onnx", enc),
                ModelFile(FileRole.DECODER, "$dir/$size-decoder.int8.onnx", dec),
                ModelFile(FileRole.TOKENS, "$dir/$size-tokens.txt", 816_730),
            ),
            ramBytes = ram,
            quality = quality,
            speed = speed,
            runtime = RUNTIME,
            license = "MIT",
            licenseUrl = "https://github.com/openai/whisper/blob/main/LICENSE",
            modelPage = "https://github.com/openai/whisper",
            maxSegmentSeconds = 28f,
        )
    }

    val models: List<ModelSpec> = listOf(
        whisper(
            "tiny", "Whisper Tiny",
            "c46116994e539aa165266d96b325252728429c12535eb9d8b6a2b10f129e66b1", 116_204_861,
            enc = 12_937_772, dec = 89_855_401, ram = 550_000_000, quality = 1, speed = 5,
            description = "Sehr klein und schnell, für Deutsch nur grobe Qualität.",
        ),
        whisper(
            "base", "Whisper Base",
            "911b2083efd7c0dca2ac3b358b75222660dc09fb716d64fbfc417ba6c99ff3de", 207_557_382,
            enc = 29_120_534, dec = 130_672_026, ram = 780_000_000, quality = 2, speed = 5,
            description = "Schnell, brauchbar für klare Sprachnachrichten.",
        ),
        whisper(
            "small", "Whisper Small",
            "486a46afbb7ba798507190ffe02fea2dd726049af212e774537efac6afb210a6", 639_387_718,
            enc = 112_442_483, dec = 262_226_114, ram = 1_400_000_000, quality = 3, speed = 3,
            description = "Guter Kompromiss aus Qualität und Geschwindigkeit.",
        ),
        whisper(
            "medium", "Whisper Medium",
            "614b1172557049069d846c29d9399640bce83a4dd6c580decebd9ce2a4f32c33", 1_931_372_882,
            enc = 374_196_283, dec = 571_059_257, ram = 3_200_000_000, quality = 5, speed = 1,
            description = "Sehr genau, aber langsam (etwa 5× langsamer als Turbo) und speicherhungrig.",
        ),
        whisper(
            "turbo", "Whisper Turbo",
            "b11acbbcd660b44a8e0df33724feb5aaa709cf65668f2823d59f656312544f22", 563_790_207,
            enc = 674_716_297, dec = 361_080_764, ram = 2_500_000_000, quality = 5, speed = 3,
            description = "large-v3-turbo: genaueste Erkennung im Test, deutlich schneller als Medium. Braucht viel RAM.",
        ),
        ModelSpec(
            id = "parakeet-tdt-0.6b-v3",
            name = "Parakeet TDT 0.6B v3",
            vendor = "NVIDIA (Gewichte) · k2-fsa/sherpa-onnx (ONNX-Export)",
            family = "NeMo Parakeet (FastConformer-TDT)",
            languages = PARAKEET_LANGS,
            description = "25 europäische Sprachen inkl. Deutsch, mit Satzzeichen. Mit Abstand am schnellsten und sehr genau – Empfehlung.",
            engine = EngineKind.NEMO_TRANSDUCER,
            archiveUrl = "${RELEASE}sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8.tar.bz2",
            archiveSha256 = "1495e91b59d7fc53ddca91f3431758ec99f8fa253fdb0e1e851be0f72b14b0f9",
            archiveBytes = 487_211_443,
            files = listOf(
                ModelFile(FileRole.ENCODER, "sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/encoder.int8.onnx", 652_282_294),
                ModelFile(FileRole.DECODER, "sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/decoder.int8.onnx", 11_845_274),
                ModelFile(FileRole.JOINER, "sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/joiner.int8.onnx", 6_355_277),
                ModelFile(FileRole.TOKENS, "sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8/tokens.txt", 93_939),
            ),
            ramBytes = 1_300_000_000,
            quality = 4,
            speed = 5,
            runtime = RUNTIME,
            license = "CC-BY-4.0",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            modelPage = "https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3",
            maxSegmentSeconds = 30f,
        ),
        ModelSpec(
            id = "canary-180m-flash",
            name = "Canary 180M Flash",
            vendor = "NVIDIA (Gewichte) · k2-fsa/sherpa-onnx (ONNX-Export)",
            family = "NeMo Canary (FastConformer + Transformer)",
            languages = listOf("de", "en", "es", "fr"),
            description = "Kompakt (Deutsch, Englisch, Spanisch, Französisch), mit Satzzeichen.",
            engine = EngineKind.NEMO_CANARY,
            archiveUrl = "${RELEASE}sherpa-onnx-nemo-canary-180m-flash-en-es-de-fr-int8.tar.bz2",
            archiveSha256 = "7a38ed8b13f014ad632b09ff8d22e0c6f1359dd046af9235d281dfae841b9ab9",
            archiveBytes = 153_692_328,
            files = listOf(
                ModelFile(FileRole.ENCODER, "sherpa-onnx-nemo-canary-180m-flash-en-es-de-fr-int8/encoder.int8.onnx", 132_678_643),
                ModelFile(FileRole.DECODER, "sherpa-onnx-nemo-canary-180m-flash-en-es-de-fr-int8/decoder.int8.onnx", 74_437_848),
                ModelFile(FileRole.TOKENS, "sherpa-onnx-nemo-canary-180m-flash-en-es-de-fr-int8/tokens.txt", 53_555),
            ),
            ramBytes = 780_000_000,
            quality = 4,
            speed = 4,
            runtime = RUNTIME,
            license = "CC-BY-4.0",
            licenseUrl = "https://creativecommons.org/licenses/by/4.0/",
            modelPage = "https://huggingface.co/nvidia/canary-180m-flash",
            maxSegmentSeconds = 25f,
        ),
    )

    fun byId(id: String?): ModelSpec? = models.firstOrNull { it.id == id }
}

/** Strategy for picking the model when a file arrives. */
enum class SelectionMode { FASTEST, QUALITY, LAST_USED, MANUAL }

object ModelSelector {
    /**
     * Picks an installed, local model. Never returns a model that is not installed;
     * returns null when nothing usable is installed (the UI then opens model management).
     */
    fun select(
        mode: SelectionMode,
        installed: List<ModelSpec>,
        manualId: String?,
        lastUsedId: String?,
    ): ModelSpec? {
        if (installed.isEmpty()) return null
        val fastest = installed.sortedWith(compareByDescending<ModelSpec> { it.speed }.thenByDescending { it.quality }.thenBy { it.installedBytes }).first()
        val best = installed.sortedWith(compareByDescending<ModelSpec> { it.quality }.thenByDescending { it.speed }).first()
        val manual = installed.firstOrNull { it.id == manualId }
        val last = installed.firstOrNull { it.id == lastUsedId }
        return when (mode) {
            SelectionMode.FASTEST -> fastest
            SelectionMode.QUALITY -> best
            SelectionMode.LAST_USED -> last ?: manual ?: fastest
            SelectionMode.MANUAL -> manual ?: last ?: fastest
        }
    }
}
