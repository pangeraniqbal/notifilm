package com.notifilm.app

import com.notifilm.app.data.remote.TimedMemoryCache
import com.notifilm.app.domain.logic.SmartQueryEngine
import com.notifilm.app.domain.model.DataSourceId
import com.notifilm.app.domain.model.MediaCandidate
import com.notifilm.app.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartQueryEngineUnitTest {

    @Test
    fun instantPredictions_predictsFromShortPrefixAndRecentHistory() {
        val fromPrefix = SmartQueryEngine.instantPredictions("solo", limit = 5)
        assertTrue(fromPrefix.contains("Solo Leveling"))

        val fromRecent = SmartQueryEngine.instantPredictions(
            rawQuery = "kota",
            recentSearches = listOf("Kota Neon"),
            limit = 5,
        )
        assertEquals("Kota Neon", fromRecent.first())
    }

    @Test
    fun resolveExpandedOrCorrectedQuery_handlesAbbreviationsAndTypos() {
        assertEquals("Jujutsu Kaisen", SmartQueryEngine.resolveExpandedOrCorrectedQuery("jjk"))
        assertEquals("Attack on Titan", SmartQueryEngine.resolveExpandedOrCorrectedQuery("aot"))
        assertEquals("Demon Slayer", SmartQueryEngine.resolveExpandedOrCorrectedQuery("kny"))

        // Typo tolerance: missing letter / transposed letters
        assertEquals("Jujutsu Kaisen", SmartQueryEngine.resolveExpandedOrCorrectedQuery("jujtsu kaisen"))
        assertEquals("Attack on Titan", SmartQueryEngine.resolveExpandedOrCorrectedQuery("attak on ttan"))
        assertEquals("Stranger Things", SmartQueryEngine.resolveExpandedOrCorrectedQuery("strangr things"))
    }

    @Test
    fun rankCandidates_surfacesIncompletePrefixAndTypoMatchesFirst() {
        val unrelatedPopular = MediaCandidate(
            canonicalId = "1",
            title = "Mega Popular Movie",
            mediaType = MediaType.MOVIE,
            sources = setOf(DataSourceId.IMDB_SUGGEST),
            popularityScore = 500_000.0,
        )
        val target = MediaCandidate(
            canonicalId = "2",
            title = "Solo Leveling",
            mediaType = MediaType.ANIME,
            sources = setOf(DataSourceId.ANILIST),
            popularityScore = 80_000.0,
        )

        val rankedPrefix = SmartQueryEngine.rankCandidates(
            rawQuery = "solo lev",
            expandedQuery = null,
            candidates = listOf(unrelatedPopular, target),
        )
        assertEquals("Solo Leveling", rankedPrefix.first().title)

        val rankedTypo = SmartQueryEngine.rankCandidates(
            rawQuery = "solo levling",
            expandedQuery = "Solo Leveling",
            candidates = listOf(unrelatedPopular, target),
        )
        assertEquals("Solo Leveling", rankedTypo.first().title)
    }

    @Test
    fun matchesLocally_isTypoTolerantForLibraryFilter() {
        assertTrue(SmartQueryEngine.matchesLocally("jujtsu", "Jujutsu Kaisen"))
        assertTrue(SmartQueryEngine.matchesLocally("solo", "Solo Leveling"))
        assertFalse(SmartQueryEngine.matchesLocally("batman", "Solo Leveling"))
    }

    @Test
    fun timedMemoryCache_evictsExpiredAndRespectsCapacity() {
        val cache = TimedMemoryCache<String, Int>(maxEntries = 2, ttlMs = 60_000L)
        cache.put("a", 1)
        cache.put("b", 2)
        assertEquals(1, cache.get("a")) // marks "a" recently used
        cache.put("c", 3) // evicts "b"
        assertNull(cache.get("b"))
        assertEquals(1, cache.get("a"))
        assertEquals(3, cache.get("c"))

        cache.put("expired", 99, customTtlMs = -1L)
        assertNull(cache.get("expired"))
    }
}
