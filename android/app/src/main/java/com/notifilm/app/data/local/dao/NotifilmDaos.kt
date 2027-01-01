package com.notifilm.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.notifilm.app.data.local.entity.FranchiseEntryEntity
import com.notifilm.app.data.local.entity.FranchiseWithEntries
import com.notifilm.app.data.local.entity.NotificationEventEntity
import com.notifilm.app.data.local.entity.TrackedFranchiseEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackedFranchiseDao {

    @Transaction
    @Query("SELECT * FROM tracked_franchises ORDER BY added_at_epoch_ms DESC")
    fun observeAllWithEntries(): Flow<List<FranchiseWithEntries>>

    @Transaction
    @Query("SELECT * FROM tracked_franchises ORDER BY added_at_epoch_ms DESC")
    suspend fun getAllWithEntries(): List<FranchiseWithEntries>

    @Transaction
    @Query("SELECT * FROM tracked_franchises WHERE id = :franchiseId")
    fun observeByIdWithEntries(franchiseId: String): Flow<FranchiseWithEntries?>

    @Transaction
    @Query("SELECT * FROM tracked_franchises WHERE id = :franchiseId")
    suspend fun getByIdWithEntries(franchiseId: String): FranchiseWithEntries?

    @Query("SELECT id FROM tracked_franchises")
    fun observeTrackedIds(): Flow<List<String>>

    @Upsert
    suspend fun upsertFranchise(franchise: TrackedFranchiseEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntries(entries: List<FranchiseEntryEntity>)

    @Query("DELETE FROM franchise_entries WHERE franchise_id = :franchiseId")
    suspend fun deleteEntriesForFranchise(franchiseId: String)

    @Transaction
    suspend fun replaceFranchiseAndEntries(
        franchise: TrackedFranchiseEntity,
        entries: List<FranchiseEntryEntity>,
    ) {
        upsertFranchise(franchise)
        deleteEntriesForFranchise(franchise.id)
        if (entries.isNotEmpty()) {
            insertEntries(entries)
        }
    }

    @Query("UPDATE tracked_franchises SET notify_on_release = :enabled WHERE id = :franchiseId")
    suspend fun updateNotifyOnRelease(franchiseId: String, enabled: Boolean)

    @Query("UPDATE tracked_franchises SET progress_uncertain = :uncertain WHERE id = :franchiseId")
    suspend fun updateProgressUncertain(franchiseId: String, uncertain: Boolean)

    @Query(
        """
        UPDATE franchise_entries
        SET watched = :watched, watched_episodes = :watchedEpisodes
        WHERE id = :entryId
        """,
    )
    suspend fun updateEntryProgress(entryId: String, watched: Boolean, watchedEpisodes: Int)

    @Query("UPDATE franchise_entries SET skipped = :skipped WHERE id = :entryId")
    suspend fun updateEntrySkipped(entryId: String, skipped: Boolean)

    @Query("DELETE FROM tracked_franchises WHERE id = :franchiseId")
    suspend fun deleteFranchise(franchiseId: String)
}

@Dao
interface NotificationEventDao {

    @Query("SELECT EXISTS(SELECT 1 FROM notification_events WHERE event_key = :eventKey)")
    suspend fun exists(eventKey: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: NotificationEventEntity)

    @Query("DELETE FROM notification_events WHERE franchise_id = :franchiseId")
    suspend fun deleteForFranchise(franchiseId: String)

    @Query("DELETE FROM notification_events WHERE sent_at_epoch_ms < :cutoffEpochMs")
    suspend fun pruneOlderThan(cutoffEpochMs: Long)
}
