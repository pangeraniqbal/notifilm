package com.notifilm.app

import com.notifilm.app.ui.components.fallbackPosterColor
import com.notifilm.app.ui.navigation.NotifilmRoute
import com.notifilm.app.ui.navigation.TopLevelDestination
import com.notifilm.app.ui.theme.NotifilmColors
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FoundationUnitTest {

    @Test
    fun fallbackPosterColor_handlesIntMinValueHashCodeSafely() {
        // "polygenelubricants" has hashCode() == Int.MIN_VALUE in JVM/Kotlin
        assertEquals(Int.MIN_VALUE, "polygenelubricants".hashCode())
        val color = fallbackPosterColor("polygenelubricants")
        assertTrue(NotifilmColors.PosterFallbackPalette.contains(color))
    }

    @Test
    fun fallbackPosterColor_isDeterministicAndHandlesBlank() {
        val blankColor = fallbackPosterColor("")
        assertTrue(NotifilmColors.PosterFallbackPalette.contains(blankColor))
        assertEquals(fallbackPosterColor("Kota Neon"), fallbackPosterColor("Kota Neon"))
    }

    @Test
    fun topLevelDestinations_matchThreeTabDesignGuideline() {
        assertEquals(
            listOf(
                TopLevelDestination.HOME,
                TopLevelDestination.SCHEDULE,
                TopLevelDestination.LIBRARY,
            ),
            TopLevelDestination.entries,
        )
    }

    @Test
    fun franchiseDetailRoute_serializesAndDeserializesCleanly() {
        val original = NotifilmRoute.FranchiseDetail(franchiseId = "anilist:154587")
        val encoded = Json.encodeToString(original)
        val decoded = Json.decodeFromString<NotifilmRoute.FranchiseDetail>(encoded)
        assertEquals(original, decoded)
    }
}
