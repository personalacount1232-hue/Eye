package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "pending_drafts")
data class PendingDraftEntity(
    @PrimaryKey(autoGenerate = true) val localId: Long = 0L,
    val authorId: String,
    val headline: String,
    val description: String,
    val categoryWire: String,
    val severityWire: String,
    val latitude: Double,
    val longitude: Double,
    val locationLabel: String,
    val anonymousPost: Boolean,
    val photoBase64: String?,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val lastSyncError: String? = null
)

@Dao
interface PendingDraftDao {
    @Query("SELECT * FROM pending_drafts WHERE authorId = :authorId ORDER BY createdAtMillis DESC")
    fun observeDraftsForUser(authorId: String): Flow<List<PendingDraftEntity>>

    @Query("SELECT * FROM pending_drafts WHERE authorId = :authorId ORDER BY createdAtMillis ASC")
    suspend fun getDraftsForUserOnce(authorId: String): List<PendingDraftEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDraft(draft: PendingDraftEntity): Long

    @Query("DELETE FROM pending_drafts WHERE localId = :localId")
    suspend fun deleteDraftById(localId: Long)

    @Query("UPDATE pending_drafts SET lastSyncError = :error WHERE localId = :localId")
    suspend fun updateSyncError(localId: Long, error: String?)
}

@Database(entities = [PendingDraftEntity::class], version = 1, exportSchema = false)
abstract class OfflineDraftDatabase : RoomDatabase() {
    abstract fun pendingDraftDao(): PendingDraftDao

    companion object {
        @Volatile
        private var INSTANCE: OfflineDraftDatabase? = null

        fun getInstance(context: Context): OfflineDraftDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    OfflineDraftDatabase::class.java,
                    "communityeye_offline_drafts.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
