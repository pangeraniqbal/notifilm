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

data class JikanRelationEntry(
    val relation: String,
    val malId: Int,
    val name: String,
)

data class JikanAnimeDetail(
    val malId: Int,
    val title: String,
    val alternativeTitles: List<String>,
    val kind: EntryKind,
    val releaseState: EntryReleaseState,
    val releaseDate: ReleaseDateInfo,
    val episodes: Int?,
    val posterUrl: String?,
    val genres: List<String>,
    val members: Int,
    val memoryHint: String?,
    val animeRelations: List<JikanRelationEntry>,
)

/**
 * Cross-check & enrichment Anime source via MyAnimeList / Jikan API v4 (free, no key).
 */
class JikanClient(
    private val http: ResilientHttpClient,
) {
    suspend fun searchAnime(query: String, limit: Int = 10): List<MediaCandidate> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val url = "$BASE_URL/anime?q=$encoded&limit=$limit&sfw=true&order_by=members&sort=desc"
        val root = http.getJson(DataSourceId.JIKAN_MAL, url, fastMode = true).asObjectOrNull() ?: return emptyList()
        return root.arr("data").mapNotNull { el ->
            parseAnimeObj(el.asObjectOrNull())?.toCandidate()
        }
    }

    suspend fun getAnimeFull(malId: Int): JikanAnimeDetail? {
        val url = "$BASE_URL/anime/$malId/full"
        val root = http.getJson(DataSourceId.JIKAN_MAL, url).asObjectOrNull() ?: return null
        return parseAnimeObj(root.obj("data"))
    }

    suspend fun getUpcomingAnime(limit: Int = 12): List<MediaCandidate> {
        val url = "$BASE_URL/seasons/upcoming?limit=$limit&sfw=true"
        val root = http.getJson(DataSourceId.JIKAN_MAL, url, fastMode = true).asObjectOrNull() ?: return emptyList()
        return root.arr("data").mapNotNull { el ->
            parseAnimeObj(el.asObjectOrNull())?.toCandidate()
        }
    }

    private fun parseAnimeObj(obj: JsonObject?): JikanAnimeDetail? {
        if (obj == null) return null
        val malId = obj.intVal("mal_id") ?: return null
        val titleEnglish = obj.str("title_english")
        val titleDefault = obj.str("title")
        val displayTitle = titleEnglish ?: titleDefault ?: return null

        val altTitles = buildList {
            if (titleDefault != null && titleDefault != displayTitle) add(titleDefault)
            obj.str("title_japanese")?.let { add(it) }
            addAll(obj.stringList("title_synonyms"))
        }.distinct()

        val typeStr = obj.str("type")?.uppercase()
        val kind = when (typeStr) {
            "MOVIE" -> EntryKind.MOVIE
            "OVA", "ONA" -> EntryKind.OVA
            "SPECIAL" -> EntryKind.SPECIAL
            else -> EntryKind.SEASON
        }

        val airedObj = obj.obj("aired")
        val propFrom = airedObj?.obj("prop")?.obj("from")
        val releaseDate = ReleaseDateInfo.fromYmd(
            year = propFrom?.intVal("year") ?: obj.intVal("year"),
            month = propFrom?.intVal("month"),
            day = propFrom?.intVal("day"),
        ).let { parsed ->
            if (parsed.year != null) parsed else ReleaseDateInfo.parseIsoDate(airedObj?.str("from"))
        }

        val statusStr = obj.str("status")?.lowercase().orEmpty()
        val releaseState = when {
            statusStr.contains("finished") -> EntryReleaseState.RELEASED_COMPLETE
            statusStr.contains("currently airing") -> EntryReleaseState.AIRING
            statusStr.contains("not yet aired") -> {
                if (releaseDate.year != null) EntryReleaseState.UPCOMING_DATED else EntryReleaseState.ANNOUNCED_TBA
            }
            else -> EntryReleaseState.NO_NEWS
        }

        val imagesObj = obj.obj("images")
        val posterUrl = imagesObj?.obj("webp")?.str("large_image_url")
            ?: imagesObj?.obj("jpg")?.str("large_image_url")
            ?: imagesObj?.obj("jpg")?.str("image_url")

        val genres = obj.arr("genres").mapNotNull { it.asObjectOrNull()?.str("name") }

        val relations = obj.arr("relations").flatMap { relEl ->
            val relObj = relEl.asObjectOrNull() ?: return@flatMap emptyList()
            val relName = relObj.str("relation") ?: return@flatMap emptyList()
            relObj.arr("entry").mapNotNull { entryEl ->
                val entryObj = entryEl.asObjectOrNull() ?: return@mapNotNull null
                if (!entryObj.str("type").equals("anime", ignoreCase = true)) return@mapNotNull null
                val relMalId = entryObj.intVal("mal_id") ?: return@mapNotNull null
                val name = entryObj.str("name") ?: return@mapNotNull null
                JikanRelationEntry(relation = relName, malId = relMalId, name = name)
            }
        }

        return JikanAnimeDetail(
            malId = malId,
            title = displayTitle,
            alternativeTitles = altTitles,
            kind = kind,
            releaseState = releaseState,
            releaseDate = releaseDate,
            episodes = obj.intVal("episodes"),
            posterUrl = posterUrl,
            genres = genres,
            members = obj.intVal("members") ?: 0,
            memoryHint = TextSanitizer.toShortMemoryHint(obj.str("synopsis")),
            animeRelations = relations,
        )
    }

    private fun JikanAnimeDetail.toCandidate(): MediaCandidate {
        val kindLabel = if (kind == EntryKind.MOVIE) "Film Anime" else "Anime"
        val yearPart = releaseDate.year?.let { " · $it" }.orEmpty()
        return MediaCandidate(
            canonicalId = "mal:$malId",
            title = title,
            alternativeTitles = alternativeTitles,
            mediaType = MediaType.ANIME,
            posterUrl = posterUrl,
            releaseYear = releaseDate.year,
            genres = genres,
            subtitleHint = "$kindLabel$yearPart",
            memoryHint = memoryHint,
            sources = setOf(DataSourceId.JIKAN_MAL),
            externalIds = ExternalIds(malId = malId),
            popularityScore = members.toDouble(),
        )
    }

    companion object {
        private const val BASE_URL = "https://api.jikan.moe/v4"
    }
}
