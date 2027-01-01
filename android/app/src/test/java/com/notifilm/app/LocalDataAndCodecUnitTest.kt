package com.notifilm.app

import com.notifilm.app.data.local.CollectionBackupCodec
import com.notifilm.app.data.local.LocalEntityMappers
import com.notifilm.app.data.local.entity.FranchiseWithEntries
import com.notifilm.app.data.remote.ClueGenreMapper
import com.notifilm.app.data.remote.TextSanitizer
import com.notifilm.app.domain.model.DataSourceId
import com.notifilm.app.domain.model.EntryKind
import com.notifilm.app.domain.model.EntryReleaseState
import com.notifilm.app.domain.model.ExternalIds
import com.notifilm.app.domain.model.FranchiseEntry
import com.notifilm.app.domain.model.MediaType
import com.notifilm.app.domain.model.ReleaseDateInfo
import com.notifilm.app.domain.model.TrackedFranchise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalDataAndCodecUnitTest {

    private fun sampleFranchise(): TrackedFranchise = TrackedFranchise(
        id = "anilist:154587",
        title = "Frieren",
        mediaType = MediaType.ANIME,
        posterUrl = "https://img.example/frieren.jpg",
        backdropUrl = "https://img.example/frieren_bg.jpg",
        notifyOnRelease = true,
        progressUncertain = true,
        sources = listOf(DataSourceId.ANILIST, DataSourceId.JIKAN_MAL),
        externalIds = ExternalIds(anilistId = 154587, malId = 52991),
        lastSyncedEpochMs = 1_798_000_000_000L,
        addedAtEpochMs = 1_797_000_000_000L,
        entries = listOf(
            FranchiseEntry(
                id = "anilist:154587:al_154587",
                franchiseId = "anilist:154587",
                orderIndex = 0,
                title = "Frieren: Beyond Journey's End",
                shortLabel = "Season 1",
                kind = EntryKind.SEASON,
                releaseState = EntryReleaseState.RELEASED_COMPLETE,
                releaseDate = ReleaseDateInfo.fromYmd(2023, 9, 29),
                totalEpisodes = 28,
                airedEpisodes = 28,
                watched = true,
                watchedEpisodes = 28,
                memoryHint = "Elf mage retraces her party's journey.",
                sources = listOf(DataSourceId.ANILIST, DataSourceId.JIKAN_MAL),
                externalIds = ExternalIds(anilistId = 154587, malId = 52991),
            ),
        ),
    )

    @Test
    fun localEntityMappers_roundTripPreservesAllFields() {
        val original = sampleFranchise()
        val (franchiseEntity, entryEntities) = LocalEntityMappers.toEntity(original)
        val restored = LocalEntityMappers.toDomain(
            FranchiseWithEntries(franchise = franchiseEntity, entries = entryEntities),
        )
        assertEquals(original, restored)
    }

    @Test
    fun backupCodec_roundTripAndInvalidJsonRejection() {
        val original = listOf(sampleFranchise())
        val encoded = CollectionBackupCodec.encode(original, nowEpochMs = 1_798_000_000_000L)
        val decoded = CollectionBackupCodec.decode(encoded)

        assertTrue(decoded.isSuccess)
        assertEquals(original, decoded.getOrThrow())

        assertTrue(CollectionBackupCodec.decode("").isFailure)
        assertTrue(CollectionBackupCodec.decode("{not-valid-json").isFailure)
        assertTrue(
            CollectionBackupCodec.decode("""{"schemaVersion":99,"exportedAtEpochMs":1,"franchises":[]}""").isFailure,
        )
    }

    @Test
    fun textSanitizer_stripsHtmlAndCondensesToSingleShortHint() {
        val raw = "<p>After defeating the <i>Demon King</i>, an elf mage journeys north. More details follow here.</p>"
        val clean = TextSanitizer.toShortMemoryHint(raw)
        assertEquals("After defeating the Demon King, an elf mage journeys north.", clean)
        assertNull(TextSanitizer.toShortMemoryHint("   "))
    }

    @Test
    fun clueGenreMapper_mapsIndonesianChipsAccurately() {
        val isekai = ClueGenreMapper.map("Isekai")
        assertEquals("Isekai", isekai.anilistTag)
        assertEquals("Fantasy", isekai.cinemetaGenre)

        val sekolah = ClueGenreMapper.map("Sekolah")
        assertEquals("School", sekolah.anilistTag)

        val aksi = ClueGenreMapper.map("Aksi")
        assertEquals("Action", aksi.anilistGenre)
        assertEquals(28, aksi.tmdbMovieGenreId)
    }
}
