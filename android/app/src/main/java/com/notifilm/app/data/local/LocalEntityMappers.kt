package com.notifilm.app.data.local

import com.notifilm.app.data.local.entity.FranchiseEntryEntity
import com.notifilm.app.data.local.entity.FranchiseWithEntries
import com.notifilm.app.data.local.entity.TrackedFranchiseEntity
import com.notifilm.app.domain.model.DataSourceId
import com.notifilm.app.domain.model.EntryKind
import com.notifilm.app.domain.model.EntryReleaseState
import com.notifilm.app.domain.model.ExternalIds
import com.notifilm.app.domain.model.FranchiseEntry
import com.notifilm.app.domain.model.MediaType
import com.notifilm.app.domain.model.ReleaseDateInfo
import com.notifilm.app.domain.model.ReleasePrecision
import com.notifilm.app.domain.model.TrackedFranchise
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object LocalEntityMappers {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    fun toDomain(withEntries: FranchiseWithEntries): TrackedFranchise {
        val f = withEntries.franchise
        return TrackedFranchise(
            id = f.id,
            title = f.title,
            mediaType = enumOrDefault(f.mediaType, MediaType.ANIME),
            posterUrl = f.posterUrl,
            backdropUrl = f.backdropUrl,
            notifyOnRelease = f.notifyOnRelease,
            progressUncertain = f.progressUncertain,
            sources = parseSources(f.sourcesCsv),
            externalIds = parseExternalIds(f.externalIdsJson),
            lastSyncedEpochMs = f.lastSyncedEpochMs,
            addedAtEpochMs = f.addedAtEpochMs,
            entries = withEntries.entries
                .sortedBy { it.orderIndex }
                .map(::toDomainEntry),
        )
    }

    fun toDomainEntry(e: FranchiseEntryEntity): FranchiseEntry {
        val precision = enumOrDefault(e.releasePrecision, ReleasePrecision.UNKNOWN)
        return FranchiseEntry(
            id = e.id,
            franchiseId = e.franchiseId,
            orderIndex = e.orderIndex,
            title = e.title,
            shortLabel = e.shortLabel,
            kind = enumOrDefault(e.kind, EntryKind.SEASON),
            posterUrl = e.posterUrl,
            releaseState = enumOrDefault(e.releaseState, EntryReleaseState.NO_NEWS),
            releaseDate = ReleaseDateInfo(
                year = e.releaseYear,
                month = e.releaseMonth,
                day = e.releaseDay,
                precision = precision,
            ),
            totalEpisodes = e.totalEpisodes,
            airedEpisodes = e.airedEpisodes,
            nextEpisodeNumber = e.nextEpisodeNumber,
            nextEpisodeAiringEpochSec = e.nextEpisodeAiringEpochSec,
            watched = e.watched,
            watchedEpisodes = e.watchedEpisodes,
            skipped = e.skipped,
            memoryHint = e.memoryHint,
            sources = parseSources(e.sourcesCsv),
            externalIds = parseExternalIds(e.externalIdsJson),
        )
    }

    fun toEntity(franchise: TrackedFranchise): Pair<TrackedFranchiseEntity, List<FranchiseEntryEntity>> {
        val franchiseEntity = TrackedFranchiseEntity(
            id = franchise.id,
            title = franchise.title,
            mediaType = franchise.mediaType.name,
            posterUrl = franchise.posterUrl,
            backdropUrl = franchise.backdropUrl,
            notifyOnRelease = franchise.notifyOnRelease,
            progressUncertain = franchise.progressUncertain,
            sourcesCsv = franchise.sources.distinct().joinToString(",") { it.name },
            externalIdsJson = json.encodeToString(franchise.externalIds),
            lastSyncedEpochMs = franchise.lastSyncedEpochMs,
            addedAtEpochMs = franchise.addedAtEpochMs,
        )
        val entryEntities = franchise.entries.mapIndexed { idx, entry ->
            FranchiseEntryEntity(
                id = entry.id,
                franchiseId = franchise.id,
                orderIndex = idx,
                title = entry.title,
                shortLabel = entry.shortLabel,
                kind = entry.kind.name,
                posterUrl = entry.posterUrl,
                releaseState = entry.releaseState.name,
                releasePrecision = entry.releaseDate.precision.name,
                releaseYear = entry.releaseDate.year,
                releaseMonth = entry.releaseDate.month,
                releaseDay = entry.releaseDate.day,
                totalEpisodes = entry.totalEpisodes,
                airedEpisodes = entry.airedEpisodes,
                nextEpisodeNumber = entry.nextEpisodeNumber,
                nextEpisodeAiringEpochSec = entry.nextEpisodeAiringEpochSec,
                watched = entry.watched,
                watchedEpisodes = entry.watchedEpisodes,
                skipped = entry.skipped,
                memoryHint = entry.memoryHint,
                sourcesCsv = entry.sources.distinct().joinToString(",") { it.name },
                externalIdsJson = json.encodeToString(entry.externalIds),
            )
        }
        return franchiseEntity to entryEntities
    }

    private fun parseSources(csv: String): List<DataSourceId> {
        if (csv.isBlank()) return emptyList()
        return csv.split(',')
            .mapNotNull { token ->
                val clean = token.trim()
                DataSourceId.entries.firstOrNull { it.name == clean }
            }
            .distinct()
    }

    private fun parseExternalIds(rawJson: String): ExternalIds {
        if (rawJson.isBlank()) return ExternalIds()
        return runCatching { json.decodeFromString<ExternalIds>(rawJson) }
            .getOrDefault(ExternalIds())
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String, defaultValue: T): T {
        return enumValues<T>().firstOrNull { it.name == raw } ?: defaultValue
    }
}
