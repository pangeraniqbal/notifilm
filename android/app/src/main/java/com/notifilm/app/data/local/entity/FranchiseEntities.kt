package com.notifilm.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "tracked_franchises")
data class TrackedFranchiseEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "media_type")
    val mediaType: String,
    @ColumnInfo(name = "poster_url")
    val posterUrl: String?,
    @ColumnInfo(name = "backdrop_url")
    val backdropUrl: String?,
    @ColumnInfo(name = "notify_on_release")
    val notifyOnRelease: Boolean,
    @ColumnInfo(name = "progress_uncertain")
    val progressUncertain: Boolean,
    @ColumnInfo(name = "sources_csv")
    val sourcesCsv: String,
    @ColumnInfo(name = "external_ids_json")
    val externalIdsJson: String,
    @ColumnInfo(name = "last_synced_epoch_ms")
    val lastSyncedEpochMs: Long,
    @ColumnInfo(name = "added_at_epoch_ms")
    val addedAtEpochMs: Long,
)

@Entity(
    tableName = "franchise_entries",
    foreignKeys = [
        ForeignKey(
            entity = TrackedFranchiseEntity::class,
            parentColumns = ["id"],
            childColumns = ["franchise_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["franchise_id", "order_index"]),
    ],
)
data class FranchiseEntryEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "franchise_id")
    val franchiseId: String,
    @ColumnInfo(name = "order_index")
    val orderIndex: Int,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "short_label")
    val shortLabel: String,
    @ColumnInfo(name = "kind")
    val kind: String,
    @ColumnInfo(name = "poster_url")
    val posterUrl: String?,
    @ColumnInfo(name = "release_state")
    val releaseState: String,
    @ColumnInfo(name = "release_precision")
    val releasePrecision: String,
    @ColumnInfo(name = "release_year")
    val releaseYear: Int?,
    @ColumnInfo(name = "release_month")
    val releaseMonth: Int?,
    @ColumnInfo(name = "release_day")
    val releaseDay: Int?,
    @ColumnInfo(name = "total_episodes")
    val totalEpisodes: Int?,
    @ColumnInfo(name = "aired_episodes")
    val airedEpisodes: Int?,
    @ColumnInfo(name = "next_episode_number")
    val nextEpisodeNumber: Int?,
    @ColumnInfo(name = "next_episode_airing_epoch_sec")
    val nextEpisodeAiringEpochSec: Long?,
    @ColumnInfo(name = "watched")
    val watched: Boolean,
    @ColumnInfo(name = "watched_episodes")
    val watchedEpisodes: Int,
    @ColumnInfo(name = "skipped")
    val skipped: Boolean,
    @ColumnInfo(name = "memory_hint")
    val memoryHint: String?,
    @ColumnInfo(name = "sources_csv")
    val sourcesCsv: String,
    @ColumnInfo(name = "external_ids_json")
    val externalIdsJson: String,
)

data class FranchiseWithEntries(
    @Embedded
    val franchise: TrackedFranchiseEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "franchise_id",
    )
    val entries: List<FranchiseEntryEntity>,
)

@Entity(tableName = "notification_events")
data class NotificationEventEntity(
    @PrimaryKey
    @ColumnInfo(name = "event_key")
    val eventKey: String,
    @ColumnInfo(name = "franchise_id")
    val franchiseId: String,
    @ColumnInfo(name = "sent_at_epoch_ms")
    val sentAtEpochMs: Long,
)
