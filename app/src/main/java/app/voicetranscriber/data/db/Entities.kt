package app.voicetranscriber.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "transcriptions", indices = [Index("createdAt")])
data class TranscriptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileName: String,
    /** Final text (after optional dictionary correction). */
    val text: String,
    /** Text exactly as recognised by the model. */
    val rawText: String,
    /** JSON list of dictionary corrections (traceability). */
    val correctionsJson: String = "[]",
    val createdAt: Long,
    val audioDurationMs: Long,
    val modelId: String,
    val modelName: String,
    /** Recognition time in ms (without model loading). */
    val processingMs: Long,
    val modelLoadMs: Long = 0,
    val language: String = "de",
    /** Copy of the original audio, only if the user enabled "Originalaudio speichern". */
    val audioPath: String? = null,
)

@Entity(tableName = "dictionary", indices = [Index(value = ["term"], unique = true)])
data class DictionaryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val term: String,
    /** Known misrecognitions, one per line. */
    val variants: String = "",
    val category: String = "Sonstiges",
    val createdAt: Long = System.currentTimeMillis(),
)
