package com.notifilm.app.data.remote

import com.notifilm.app.domain.model.DataSourceId
import com.notifilm.app.domain.model.ReleaseDateInfo
import java.net.URLEncoder

data class WikidataFilmItem(
    val wikidataId: String,
    val title: String,
    val imdbId: String?,
    val releaseDate: ReleaseDateInfo,
    val seriesName: String?,
)

/**
 * Free, keyless structured knowledge source via Wikidata SPARQL.
 * Automatically discovers movie sequels & franchise order (P179 series / P155 follows / P156 followed by)
 * even when no TMDB API Key is configured.
 */
class WikidataClient(
    private val http: ResilientHttpClient,
) {
    suspend fun findFilmFranchiseByImdbId(imdbId: String): List<WikidataFilmItem> {
        val clean = imdbId.trim()
        if (!IMDB_ID_REGEX.matches(clean)) return emptyList()

        val sparql = """
            SELECT DISTINCT ?film ?filmLabel ?imdb ?pubDate ?seriesLabel WHERE {
              ?seed wdt:P345 "$clean" .
              {
                ?seed wdt:P179 ?series .
                ?film wdt:P179 ?series .
              } UNION {
                ?seed (wdt:P155|wdt:P156)+ ?film .
              } UNION {
                BIND(?seed AS ?film)
              }
              ?film wdt:P31/wdt:P279* wd:Q11424 .
              OPTIONAL { ?film wdt:P345 ?imdb . }
              OPTIONAL { ?film wdt:P577 ?pubDate . }
              OPTIONAL { ?film wdt:P179 ?series . }
              SERVICE wikibase:label { bd:serviceParam wikibase:language "id,en" . }
            }
            LIMIT 25
        """.trimIndent()

        val encoded = URLEncoder.encode(sparql, "UTF-8")
        val url = "$ENDPOINT?format=json&query=$encoded"
        val root = http.getJson(
            source = DataSourceId.WIKIDATA,
            url = url,
            headers = mapOf("Accept" to "application/sparql-results+json"),
        ).asObjectOrNull() ?: return emptyList()

        val bindings = root.obj("results")?.arr("bindings") ?: return emptyList()

        // Group by Wikidata Q-ID and keep the earliest publication date per film
        val grouped = LinkedHashMap<String, WikidataFilmItem>()
        bindings.forEach { el ->
            val row = el.asObjectOrNull() ?: return@forEach
            val uri = row.obj("film")?.str("value") ?: return@forEach
            val qId = uri.substringAfterLast('/')
            val title = row.obj("filmLabel")?.str("value") ?: return@forEach
            if (title.startsWith("Q") && title.drop(1).all { it.isDigit() }) return@forEach

            val itemImdb = row.obj("imdb")?.str("value")
            val pubDate = ReleaseDateInfo.parseIsoDate(row.obj("pubDate")?.str("value"))
            val seriesLabel = row.obj("seriesLabel")?.str("value")

            val existing = grouped[qId]
            if (existing == null) {
                grouped[qId] = WikidataFilmItem(
                    wikidataId = qId,
                    title = title,
                    imdbId = itemImdb,
                    releaseDate = pubDate,
                    seriesName = seriesLabel,
                )
            } else {
                val earlierDate = chooseEarlierDate(existing.releaseDate, pubDate)
                grouped[qId] = existing.copy(
                    imdbId = existing.imdbId ?: itemImdb,
                    releaseDate = earlierDate,
                    seriesName = existing.seriesName ?: seriesLabel,
                )
            }
        }

        return grouped.values.sortedWith(
            compareBy<WikidataFilmItem>(
                { it.releaseDate.year ?: Int.MAX_VALUE },
                { it.releaseDate.month ?: 12 },
                { it.releaseDate.day ?: 31 },
                { it.title },
            ),
        )
    }

    private fun chooseEarlierDate(a: ReleaseDateInfo, b: ReleaseDateInfo): ReleaseDateInfo {
        if (a.year == null) return b
        if (b.year == null) return a
        val aKey = a.year * 10_000 + (a.month ?: 12) * 100 + (a.day ?: 31)
        val bKey = b.year * 10_000 + (b.month ?: 12) * 100 + (b.day ?: 31)
        return if (bKey < aKey) b else a
    }

    companion object {
        private const val ENDPOINT = "https://query.wikidata.org/sparql"
        private val IMDB_ID_REGEX = Regex("^tt\\d{5,10}$")
    }
}
