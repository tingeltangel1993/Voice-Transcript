package app.voicetranscriber.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TranscriptionDao {
    @Query("SELECT * FROM transcriptions ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TranscriptionEntity>>

    @Query(
        "SELECT * FROM transcriptions WHERE text LIKE '%' || :query || '%' " +
            "OR fileName LIKE '%' || :query || '%' OR modelName LIKE '%' || :query || '%' ORDER BY createdAt DESC"
    )
    fun search(query: String): Flow<List<TranscriptionEntity>>

    @Query("SELECT * FROM transcriptions ORDER BY createdAt DESC LIMIT 1")
    fun observeLatest(): Flow<TranscriptionEntity?>

    @Query("SELECT * FROM transcriptions WHERE id = :id")
    fun observe(id: Long): Flow<TranscriptionEntity?>

    @Query("SELECT * FROM transcriptions WHERE id = :id")
    suspend fun get(id: Long): TranscriptionEntity?

    @Insert
    suspend fun insert(entity: TranscriptionEntity): Long

    @Update
    suspend fun update(entity: TranscriptionEntity)

    @Query("DELETE FROM transcriptions WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM transcriptions")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM transcriptions")
    fun observeCount(): Flow<Int>

    @Query("SELECT audioPath FROM transcriptions WHERE audioPath IS NOT NULL")
    suspend fun audioPaths(): List<String>
}

@Dao
interface DictionaryDao {
    @Query("SELECT * FROM dictionary ORDER BY term COLLATE NOCASE")
    fun observeAll(): Flow<List<DictionaryEntity>>

    @Query("SELECT * FROM dictionary")
    suspend fun getAll(): List<DictionaryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DictionaryEntity): Long

    @Query("DELETE FROM dictionary WHERE id = :id")
    suspend fun delete(id: Long)
}
