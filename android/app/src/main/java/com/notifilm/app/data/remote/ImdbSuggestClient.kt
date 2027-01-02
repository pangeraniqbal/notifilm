package com.notifilm.app.data.remote

import com.notifilm.app.domain.model.DataSourceId
import com.notifilm.app.domain.model.ExternalIds
import com.notifilm.app.domain.model.MediaCandidate
import com.notifilm.app.domain.model.MediaType
import java.net.URLEncoder

/**
 * Ultra-fast (< 150ms CDN) keyless autocomplete & typo-tolerant search client via IMDb Suggestion API.
 * Powers instant predictive results for Movies, Series, K-Dramas, and popular Anime.
 */
class ImdbSuggestClient(
    private val http: ResilientHttpClient,
) {
    suspend fun suggest(
        query: String,
        mediaTypeFilter: MediaType? = null,
        limit: Int = 10,
    ): List<MediaCandidate> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()

        val firstChar = clean.first().lowercaseChar().let { ch ->
            if (ch in 'a'..'z' || ch in '0'..'9') ch else 'x'
        }
        val encoded = URLEncoder.encode(clean.lowercase(), "UTF-8").replace("+", "%20")
        val url = "$BASE_URL/$firstChar/$encoded.json"

        val root = http.getJson(
            source = DataSourceId.IMDB_SUGGEST,
            url = url,
            fastMode = true,
        ).asObjectOrNull() ?: return emptyList()

        val results = mutableListOf<MediaCandidate>()
        root.arr("d").forEachIndexed { idx, el ->
            val obj = el.asObjectOrNull() ?: return@forEachIndexed
            val id = obj.str("id") ?: return@forEachIndexed
            if (!id.startsWith("tt")) return@forEachIndexed // skip people (nm...)

            val qid = obj.str("qid")?.lowercase().orEmpty()
            val qLabel = obj.str("q")?.lowercase().orEmpty()
            val type = when {
                qid == "movie" || qid == "tvmovie" || qLabel == "feature" -> MediaType.MOVIE
                qid == "tvseries" || qid == "tvminiseries" || qLabel.contains("series") -> MediaType.SERIES
                else -> return@forEachIndexed
            }

            if (mediaTypeFilter != null && mediaTypeFilter != type) return@forEachIndexed

            val title = obj.str("l") ?: return@forEachIndexed
            val year = obj.intVal("y")
            val rawPoster = obj.obj("i")?.str("imageUrl")
            val optimizedPoster = optimizeAmazonPosterUrl(rawPoster)
            val kindLabel = if (type == MediaType.MOVIE) "Film" else "Serial"
            val yearPart = year?.let { " · $it" }.orEmpty()
            val castHint = obj.str("s")

            results += MediaCandidate(
                canonicalId = "imdb:$id",
                title = title,
                mediaType = type,
                posterUrl = optimizedPoster,
                releaseYear = year,
                subtitleHint = "$kindLabel$yearPart",
                memoryHint = castHint,
                sources = setOf(DataSourceId.IMDB_SUGGEST),
                externalIds = ExternalIds(imdbId = id),
                popularityScore = (20 - idx).coerceAtLeast(1) * 1_500.0,
            )
            if (results.size >= limit) return@forEachIndexed
        }

        return results.take(limit)
    }

    /**
     * Converts full 4K Amazon/IMDb poster URLs (~3-6 MB) into crisp 360px thumbnails (~25 KB)
     * so posters render almost instantaneously on mobile networks.
     */
    private fun optimizeAmazonPosterUrl(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return if (url.contains("media-amazon.com") && url.endsWith("._V1_.jpg")) {
            url.removeSuffix("._V1_.jpg") + "._V1_UX360_.jpg"
        } else {
            url
        }
    }

    companion object {
        private const val BASE_URL = "https://v3.sg.media-imdb.com/suggestion"
    }
}
