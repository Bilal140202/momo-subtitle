package com.momosubtitle.core.database

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val mediaUri: String,
    val mediaName: String,
    val durationSec: Double,
    val createdAt: Long
)

@Entity(tableName = "runs", indices = [Index("projectId")])
data class TranscriptionRunEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val modelId: String,
    val mode: String,
    val language: String,
    val chunkSeconds: Int,
    val status: String,
    val stage: String,
    val totalChunks: Int,
    val doneChunks: Int,
    val detectedLanguage: String?,
    val errorMessage: String?,
    val createdAt: Long,
    val updatedAt: Long,
    /** True when the spoken line is shown above the caption line. */
    @ColumnInfo(defaultValue = "0") val withOriginal: Boolean = false,
    /** The language the captions are written in; "none" keeps the spoken language. */
    @ColumnInfo(defaultValue = "en") val targetLanguage: String = "en",
    /** Chunks that ended in an error and will not be retried unless the run resumes. */
    @ColumnInfo(defaultValue = "0") val failedChunks: Int = 0,
    /** Audio extraction's own progress, 0..1, so the screen moves before any chunk exists. */
    @ColumnInfo(defaultValue = "0") val progressFraction: Float = 0f,
    /** Caption lines translated so far, so the translate stage has its own counter. */
    @ColumnInfo(defaultValue = "0") val translatedSegments: Int = 0,
    /** Caption lines in the run, the denominator for that counter. */
    @ColumnInfo(defaultValue = "0") val totalSegments: Int = 0
)

@Entity(tableName = "chunks", indices = [Index("runId")])
data class ChunkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val runId: String,
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val status: String,
    val errorInfo: String?,
    val segmentCount: Int
)

@Entity(tableName = "segments", indices = [Index("runId")])
data class SegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val runId: String,
    val seq: Int,
    val startMs: Long,
    val endMs: Long,
    val englishText: String,
    val originalText: String?,
    val sourceChunk: Int
)

@Dao
interface ProjectDao {
    @Insert
    suspend fun insert(project: ProjectEntity)

    @Query("UPDATE projects SET durationSec = :durationSec WHERE id = :id")
    suspend fun updateDuration(id: String, durationSec: Double)

    @Query("SELECT * FROM projects ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun get(id: String): ProjectEntity?

    @Query("UPDATE projects SET name = :name WHERE id = :id")
    suspend fun rename(id: String, name: String)

    @Query("DELETE FROM segments WHERE runId IN (SELECT id FROM runs WHERE projectId = :projectId)")
    suspend fun deleteSegmentsOf(projectId: String)

    @Query("DELETE FROM chunks WHERE runId IN (SELECT id FROM runs WHERE projectId = :projectId)")
    suspend fun deleteChunksOf(projectId: String)

    @Query("DELETE FROM runs WHERE projectId = :projectId")
    suspend fun deleteRunsOf(projectId: String)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun delete(id: String)

    /**
     * Removing a project takes its runs, chunks and caption lines with it, in
     * one transaction: a half-deleted project would leave runs pointing at a
     * project that is gone, and the caption lines of those runs would keep
     * counting towards the library totals. The source video is not ours to
     * delete - it stays wherever the person picked it from.
     */
    @Transaction
    suspend fun deleteWithRuns(projectId: String) {
        deleteSegmentsOf(projectId)
        deleteChunksOf(projectId)
        deleteRunsOf(projectId)
        delete(projectId)
    }
}

@Dao
interface RunDao {
    @Insert
    suspend fun insert(run: TranscriptionRunEntity)

    @Update
    suspend fun update(run: TranscriptionRunEntity)

    @Query("SELECT * FROM runs WHERE id = :id")
    fun observe(id: String): Flow<TranscriptionRunEntity?>

    @Query("SELECT * FROM runs WHERE id = :id")
    suspend fun get(id: String): TranscriptionRunEntity?

    @Query("SELECT * FROM runs ORDER BY createdAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<TranscriptionRunEntity>>
}

@Dao
interface ChunkDao {
    @Insert
    suspend fun insertAll(chunks: List<ChunkEntity>)

    @Query("SELECT * FROM chunks WHERE runId = :runId ORDER BY `index`")
    fun observeForRun(runId: String): Flow<List<ChunkEntity>>

    @Query("SELECT * FROM chunks WHERE runId = :runId ORDER BY `index`")
    suspend fun forRun(runId: String): List<ChunkEntity>

    @Query(
        "UPDATE chunks SET status = :status, errorInfo = :errorInfo, segmentCount = :segmentCount " +
            "WHERE runId = :runId AND `index` = :index"
    )
    suspend fun updateStatus(runId: String, index: Int, status: String, errorInfo: String?, segmentCount: Int)

    @Query("DELETE FROM chunks WHERE runId = :runId")
    suspend fun deleteForRun(runId: String)
}

@Dao
interface SegmentDao {
    @Insert
    suspend fun insertAll(segments: List<SegmentEntity>)

    @Query("SELECT * FROM segments WHERE runId = :runId ORDER BY seq")
    fun observeForRun(runId: String): Flow<List<SegmentEntity>>

    @Query("SELECT * FROM segments WHERE runId = :runId ORDER BY seq")
    suspend fun forRun(runId: String): List<SegmentEntity>

    @Query("UPDATE segments SET seq = :seq WHERE id = :id")
    suspend fun updateSeq(id: Long, seq: Int)

    /**
     * Renumber the run's lines in playing order, as one transaction.
     *
     * Doing this as a loop of updates emitted a new list for every line, and the
     * caption list re-measured against each one. That is where the editor's
     * "Index 3, size 3" crash came from: a lazy list asked for a row that the
     * newest emission no longer had. One transaction, one emission.
     */
    @Transaction
    suspend fun renumber(runId: String) {
        forRun(runId).sortedBy { it.startMs }.forEachIndexed { i, s ->
            if (s.seq != i) updateSeq(s.id, i)
        }
    }

    @Query("UPDATE segments SET englishText = :text WHERE id = :id")
    suspend fun updateEnglish(id: Long, text: String)

    @Query("UPDATE segments SET startMs = :startMs, endMs = :endMs WHERE id = :id")
    suspend fun updateTimes(id: Long, startMs: Long, endMs: Long)

    @Query("DELETE FROM segments WHERE id = :id")
    suspend fun deleteById(id: Long)

    /** Used by the Studio's undo: writes a previous version of a caption back, insert included. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun restore(segment: SegmentEntity)

    @Query("SELECT COUNT(*) FROM segments WHERE runId = :runId")
    suspend fun countForRun(runId: String): Int

    /** Captions that already carry a translated line. */
    @Query("SELECT COUNT(*) FROM segments WHERE runId = :runId AND englishText != ''")
    suspend fun translatedCount(runId: String): Int
}

@Database(
    entities = [
        ProjectEntity::class,
        TranscriptionRunEntity::class,
        ChunkEntity::class,
        SegmentEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun runDao(): RunDao
    abstract fun chunkDao(): ChunkDao
    abstract fun segmentDao(): SegmentDao

    companion object {
        /** Keeps every existing project: the new column is added, nothing is rebuilt. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE runs ADD COLUMN withOriginal INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Adds the caption language; older runs were all translated to English. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE runs ADD COLUMN targetLanguage TEXT NOT NULL DEFAULT 'en'")
            }
        }

        /**
         * Adds the failed-chunk count and the extraction fraction. Both are
         * progress bookkeeping, so every existing run keeps its data and simply
         * reports the counters it had.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE runs ADD COLUMN failedChunks INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE runs ADD COLUMN progressFraction REAL NOT NULL DEFAULT 0")
            }
        }

        /** Adds the translate stage's own counter. Existing runs report zero of zero. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE runs ADD COLUMN translatedSegments INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE runs ADD COLUMN totalSegments INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "momo-subtitle.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                .fallbackToDestructiveMigration()
                .build()
    }
}
