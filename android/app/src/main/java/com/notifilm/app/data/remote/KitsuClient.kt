package com.notifilm.app.data.remote

import com.notifilm.app.domain.model.DataSourceId
import com.notifilm.app.domain.model.EntryKind
import com.notifilm.app.domain.model.EntryReleaseState
import com.notifilm.app.domain.model.ExternalIds
import com.notifilm.app.domain.model.MediaCandidate
import com.notifilm.app.domain.model.MediaType
import com.notifilm.app.domain.model.ReleaseDateInfo
import kotlinx.serialization.json.JsonObject
import java.net.URLEncoder

data class KitsuAnimeDetail(
    val kitsuId: String,
    val malId: Int?,
    val title: String,
    val kind: EntryKind,
    val releaseState: EntryReleaseState,
    val releaseDate: ReleaseDateInfo,
    val episodes: Int?,
    val posterUrl: String?,
    val memoryHint: String?,
)

/**
 * Fallback & cross-verification Anime source via Kitsu Edge API (free, no key).
 */
class KitsuClient(
    private val http: ResilientHttpClient,
) {
    suspend fun searchAnime(query: String, limit: Int = 8): List<MediaCandidate> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val url = "$BASE_URL/anime?filter[text]=$encoded&page[limit]=$limit&include=mappings"
        val root = http.getJson(DataSourceId.KITSU, url, HEADERS).asObjectOrNull() ?: return emptyList()

        val malByMappingId = extractMalMappings(root)
        return root.arr("data").mapNotNull { el ->
            parseAnimeItem(el.asObjectOrNull(), malByMappingId)?.toCandidate()
        }
    }

    suspend fun getAnimeById(kitsuId: String): KitsuAnimeDetail? {
        val url = "$BASE_URL/anime/$kitsuId?include=mappings"
        val root = http.getJson(DataSourceId.KITSU, url, HEADERS).asObjectOrNull() ?: return null
        val malByMappingId = extractMalMappings(root)
        return parseAnimeItem(root.obj("data"), malByMappingId)
    }

    private fun extractMalMappings(root: JsonObject): Map<String, Int> {
        val result = mutableMapOf<String, Int>()
        root.arr("included").forEach { el ->
            val obj = el.asObjectOrNull() ?: return@forEach
            if (obj.str("type") != "mappings") return@forEach
            val mappingId = obj.str("id") ?: return@forEach
            val attrs = obj.obj("attributes") ?: return@forEach
            if (attrs.str("externalSite") == "myanimelist/anime") {
                attrs.str("externalId")?.toIntOrNull()?.let { malId ->
                    result[mappingId] = malId
                }
            }
        }
        return result
    }

    private fun parseAnimeItem(
        item: JsonObject?,
        malByMappingId: Map<String, Int>,
    ): KitsuAnimeDetail? {
        if (item == null) return null
        val id = item.str("id") ?: return null
        val attrs = item.obj("attributes") ?: return null

        val titlesObj = attrs.obj("titles")
        val title = attrs.str("canonicalTitle")
            ?: titlesObj?.str("en")
            ?: titlesObj?.str("en_jp")
            ?: return null

        val subtype = attrs.str("subtype")?.lowercase()
        val kind = when (subtype) {
            "movie" -> EntryKind.MOVIE
            "ova", "ona" -> EntryKind.OVA
            "special" -> EntryKind.SPECIAL
            else -> EntryKind.SEASON
        }

        val startDate = ReleaseDateInfo.parseIsoDate(attrs.str("startDate"))
        val status = attrs.str("status")?.lowercase().orEmpty()
        val releaseState = when (status) {
            "finished" -> EntryReleaseState.RELEASED_COMPLETE
            "current" -> EntryReleaseState.AIRING
            "upcoming", "unreleased" -> {
                if (startDate.year != null) EntryReleaseState.UPCOMING_DATED else EntryReleaseState.ANNOUNCED_TBA
            }
            "tba" -> EntryReleaseState.ANNOUNCED_TBA
            else -> EntryReleaseState.NO_NEWS
        }

        val posterObj = attrs.obj("posterImage")
        val posterUrl = posterObj?.str("large") ?: posterObj?.str("medium") ?: posterObj?.str("original")

        val mappingRefs = item.obj("relationships")?.obj("mappings")?.arr("data").orEmpty()
        val malId = mappingRefs.firstNotNullOfOrNull { ref ->
            val mapId = ref.asObjectOrNull()?.str("id")
            if (mapId != null) malByMappingId[mapId] else null
        }

        return KitsuAnimeDetail(
            kitsuId = id,
            malId = malId,
            title = title,
            kind = kind,
            releaseState = releaseState,
            releaseDate = startDate,
            episodes = attrs.intVal("episodeCount"),
            posterUrl = posterUrl,
            memoryHint = TextSanitizer.toShortMemoryHint(attrs.str("synopsis")),
        )
    }

    private fun KitsuAnimeDetail.toCandidate(): MediaCandidate {
        val kindLabel = if (kind == EntryKind.MOVIE) "Film Anime" else "Anime"
        val yearPart = releaseDate.year?.let { " · $it" }.orEmpty()
        return MediaCandidate(
            canonicalId = if (malId != null) "mal:$malId" else "kitsu:$kitsuId",
            title = title,
            mediaType = MediaType.ANIME,
            posterUrl = posterUrl,
            releaseYear = releaseDate.year,
            subtitleHint = "$kindLabel$yearPart",
            memoryHint = memoryHint,
            sources = setOf(DataSourceId.KITSU),
            externalIds = ExternalIds(kitsuId = kitsuId, malId = malId),
            popularityScore = 1_000.0,
        )
    }

    companion object {
        private const val BASE_URL = "https://kitsu.io/api/edge"
        private val HEADERS = mapOf(
            "Accept" to "application/vnd.api+json",
            "Content-Type" to "application/vnd.api+json",
        )
    }
}
