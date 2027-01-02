package com.notifilm.app.data.remote

import com.notifilm.app.domain.model.DataSourceId
import com.notifilm.app.domain.model.EntryKind
import com.notifilm.app.domain.model.EntryReleaseState
import com.notifilm.app.domain.model.ExternalIds
import com.notifilm.app.domain.model.MediaCandidate
import com.notifilm.app.domain.model.MediaType
import com.notifilm.app.domain.model.ReleaseDateInfo
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class AniListRelationNode(
    val relationType: String,
    val media: AniListMediaDetail,
)

data class AniListMediaDetail(
    val id: Int,
    val malId: Int?,
    val title: String,
    val alternativeTitles: List<String>,
    val format: String?,
    val status: String?,
    val episodes: Int?,
    val nextEpisodeNumber: Int?,
    val nextEpisodeAiringAt: Long?,
    val startDate: ReleaseDateInfo,
    val posterUrl: String?,
    val backdropUrl: String?,
    val genres: List<String>,
    val popularity: Int,
    val memoryHint: String?,
    val relations: List<AniListRelationNode> = emptyList(),
)

/**
 * Primary realtime Anime source via AniList GraphQL API (free, no API key required).
 * Uses nested 2-level relation queries and batch id_in fetches to construct entire franchises
 * in 1-2 requests (< 1s) instead of sequential per-node fetches.
 */
class AniListClient(
    private val http: ResilientHttpClient,
) {
    suspend fun searchAnime(query: String, perPage: Int = 12): List<MediaCandidate> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()

        val payload = buildJsonObject {
            put("query", SEARCH_QUERY)
            put(
                "variables",
                buildJsonObject {
                    put("search", clean)
                    put("perPage", perPage)
                },
            )
        }
        val root = http.postJson(
            source = DataSourceId.ANILIST,
            url = ENDPOINT,
            bodyJson = http.json.encodeToString(payload),
            fastMode = true,
        ).asObjectOrNull() ?: return emptyList()

        val items = root.obj("data")?.obj("Page")?.arr("media") ?: return emptyList()
        return items.mapNotNull { parseMediaObject(it.asObjectOrNull(), relationDepth = 0)?.toCandidate() }
    }

    suspend fun discoverAnime(
        genreIndonesian: String? = null,
        year: Int? = null,
        page: Int = 1,
        perPage: Int = 18,
    ): List<MediaCandidate> {
        val mapped = ClueGenreMapper.map(genreIndonesian)
        val variables = buildJsonObject {
            put("page", page)
            put("perPage", perPage)
            if (year != null) put("seasonYear", year)
            if (mapped.anilistGenre != null) put("genre", mapped.anilistGenre)
            if (mapped.anilistTag != null) put("tag", mapped.anilistTag)
        }
        val payload = buildJsonObject {
            put("query", DISCOVER_QUERY)
            put("variables", variables)
        }
        val root = http.postJson(
            source = DataSourceId.ANILIST,
            url = ENDPOINT,
            bodyJson = http.json.encodeToString(payload),
            fastMode = true,
        ).asObjectOrNull() ?: return emptyList()

        val items = root.obj("data")?.obj("Page")?.arr("media") ?: return emptyList()
        return items.mapNotNull { parseMediaObject(it.asObjectOrNull(), relationDepth = 0)?.toCandidate() }
    }

    suspend fun getUpcomingPopularAnime(page: Int = 1, perPage: Int = 15): List<MediaCandidate> {
        val payload = buildJsonObject {
            put("query", UPCOMING_QUERY)
            put(
                "variables",
                buildJsonObject {
                    put("page", page)
                    put("perPage", perPage)
                },
            )
        }
        val root = http.postJson(
            source = DataSourceId.ANILIST,
            url = ENDPOINT,
            bodyJson = http.json.encodeToString(payload),
            fastMode = true,
        ).asObjectOrNull() ?: return emptyList()

        val items = root.obj("data")?.obj("Page")?.arr("media") ?: return emptyList()
        return items.mapNotNull { parseMediaObject(it.asObjectOrNull(), relationDepth = 0)?.toCandidate() }
    }

    suspend fun getMediaWithRelations(anilistId: Int): AniListMediaDetail? {
        val payload = buildJsonObject {
            put("query", DETAIL_WITH_NESTED_RELATIONS_QUERY)
            put(
                "variables",
                buildJsonObject {
                    put("id", JsonPrimitive(anilistId))
                },
            )
        }
        val root = http.postJson(
            source = DataSourceId.ANILIST,
            url = ENDPOINT,
            bodyJson = http.json.encodeToString(payload),
        ).asObjectOrNull() ?: return null

        val mediaObj = root.obj("data")?.obj("Media") ?: return null
        return parseMediaObject(mediaObj, relationDepth = 2)
    }

    suspend fun getMediaByMalId(malId: Int): AniListMediaDetail? {
        val payload = buildJsonObject {
            put("query", DETAIL_BY_MAL_NESTED_QUERY)
            put(
                "variables",
                buildJsonObject {
                    put("idMal", JsonPrimitive(malId))
                },
            )
        }
        val root = http.postJson(
            source = DataSourceId.ANILIST,
            url = ENDPOINT,
            bodyJson = http.json.encodeToString(payload),
        ).asObjectOrNull() ?: return null

        val mediaObj = root.obj("data")?.obj("Media") ?: return null
        return parseMediaObject(mediaObj, relationDepth = 2)
    }

    /**
     * Fetches up to 10 frontier anime nodes and their direct relations in a SINGLE HTTP request.
     */
    suspend fun getMediaBatchWithRelations(ids: List<Int>): List<AniListMediaDetail> {
        val distinctIds = ids.distinct().take(10)
        if (distinctIds.isEmpty()) return emptyList()

        val payload = buildJsonObject {
            put("query", BATCH_RELATIONS_QUERY)
            put(
                "variables",
                buildJsonObject {
                    put("ids", JsonArray(distinctIds.map { JsonPrimitive(it) }))
                },
            )
        }
        val root = http.postJson(
            source = DataSourceId.ANILIST,
            url = ENDPOINT,
            bodyJson = http.json.encodeToString(payload),
            fastMode = true,
        ).asObjectOrNull() ?: return emptyList()

        val items = root.obj("data")?.obj("Page")?.arr("media") ?: return emptyList()
        return items.mapNotNull { parseMediaObject(it.asObjectOrNull(), relationDepth = 1) }
    }

    private fun parseMediaObject(
        obj: JsonObject?,
        relationDepth: Int,
    ): AniListMediaDetail? {
        if (obj == null) return null
        val id = obj.intVal("id") ?: return null
        val type = obj.str("type")
        if (type != null && !type.equals("ANIME", ignoreCase = true)) return null

        val titleObj = obj.obj("title")
        val english = titleObj?.str("english")
        val romaji = titleObj?.str("romaji")
        val native = titleObj?.str("native")
        val displayTitle = english ?: romaji ?: native ?: return null
        val alts = buildList {
            if (romaji != null && romaji != displayTitle) add(romaji)
            if (english != null && english != displayTitle) add(english)
            if (native != null && native != displayTitle) add(native)
            addAll(obj.stringList("synonyms"))
        }.distinct()

        val startObj = obj.obj("startDate")
        val startDate = ReleaseDateInfo.fromYmd(
            year = startObj?.intVal("year") ?: obj.intVal("seasonYear"),
            month = startObj?.intVal("month"),
            day = startObj?.intVal("day"),
        )

        val coverObj = obj.obj("coverImage")
        // Prefer 'large' (~40KB) over 'extraLarge' (~250KB) for faster poster rendering
        val posterUrl = coverObj?.str("large") ?: coverObj?.str("extraLarge") ?: coverObj?.str("medium")
        val nextAiringObj = obj.obj("nextAiringEpisode")

        val relations = if (relationDepth > 0) {
            obj.obj("relations")?.arr("edges").orEmpty().mapNotNull { edgeEl ->
                val edge = edgeEl.asObjectOrNull() ?: return@mapNotNull null
                val relType = edge.str("relationType") ?: return@mapNotNull null
                val node = parseMediaObject(edge.obj("node"), relationDepth = relationDepth - 1)
                    ?: return@mapNotNull null
                AniListRelationNode(relationType = relType, media = node)
            }
        } else {
            emptyList()
        }

        return AniListMediaDetail(
            id = id,
            malId = obj.intVal("idMal"),
            title = displayTitle,
            alternativeTitles = alts,
            format = obj.str("format"),
            status = obj.str("status"),
            episodes = obj.intVal("episodes"),
            nextEpisodeNumber = nextAiringObj?.intVal("episode"),
            nextEpisodeAiringAt = nextAiringObj?.longVal("airingAt"),
            startDate = startDate,
            posterUrl = posterUrl,
            backdropUrl = obj.str("bannerImage"),
            genres = obj.stringList("genres"),
            popularity = obj.intVal("popularity") ?: 0,
            memoryHint = TextSanitizer.toShortMemoryHint(obj.str("description")),
            relations = relations,
        )
    }

    private fun AniListMediaDetail.toCandidate(): MediaCandidate {
        val kindHint = when (format) {
            "MOVIE" -> "Film Anime"
            "OVA", "ONA" -> "Anime · $format"
            else -> "Anime"
        }
        val yearPart = startDate.year?.let { " · $it" }.orEmpty()
        return MediaCandidate(
            canonicalId = "anilist:$id",
            title = title,
            alternativeTitles = alternativeTitles,
            mediaType = MediaType.ANIME,
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            releaseYear = startDate.year,
            genres = genres,
            subtitleHint = "$kindHint$yearPart",
            memoryHint = memoryHint,
            sources = setOf(DataSourceId.ANILIST),
            externalIds = ExternalIds(anilistId = id, malId = malId),
            popularityScore = popularity.toDouble(),
        )
    }

    companion object {
        private const val ENDPOINT = "https://graphql.anilist.co"

        fun mapFormatToKind(format: String?): EntryKind = when (format?.uppercase()) {
            "MOVIE" -> EntryKind.MOVIE
            "OVA", "ONA" -> EntryKind.OVA
            "SPECIAL" -> EntryKind.SPECIAL
            else -> EntryKind.SEASON
        }

        fun mapStatusToReleaseState(
            status: String?,
            startDate: ReleaseDateInfo,
        ): EntryReleaseState = when (status?.uppercase()) {
            "FINISHED" -> EntryReleaseState.RELEASED_COMPLETE
            "RELEASING" -> EntryReleaseState.AIRING
            "NOT_YET_RELEASED" -> {
                if (startDate.year != null) {
                    EntryReleaseState.UPCOMING_DATED
                } else {
                    EntryReleaseState.ANNOUNCED_TBA
                }
            }
            "HIATUS" -> EntryReleaseState.AIRING
            else -> EntryReleaseState.NO_NEWS
        }

        private const val COMPACT_SEARCH_FIELDS = """
            id
            idMal
            type
            format
            status
            seasonYear
            startDate { year }
            title { romaji english }
            synonyms
            coverImage { large }
            genres
            popularity
        """

        private const val MEDIA_FIELDS = """
            id
            idMal
            type
            format
            status
            episodes
            seasonYear
            startDate { year month day }
            title { romaji english native }
            synonyms
            coverImage { large extraLarge }
            bannerImage
            genres
            popularity
            description(asHtml: false)
            nextAiringEpisode { episode airingAt }
        """

        private const val SEARCH_QUERY = """
            query (${'$'}search: String, ${'$'}perPage: Int) {
              Page(page: 1, perPage: ${'$'}perPage) {
                media(
                  search: ${'$'}search,
                  type: ANIME,
                  format_in: [TV, TV_SHORT, MOVIE, ONA, OVA],
                  sort: [SEARCH_MATCH, POPULARITY_DESC],
                  isAdult: false
                ) {
                  $COMPACT_SEARCH_FIELDS
                }
              }
            }
        """

        private const val DISCOVER_QUERY = """
            query (${'$'}page: Int, ${'$'}perPage: Int, ${'$'}seasonYear: Int, ${'$'}genre: String, ${'$'}tag: String) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                media(
                  type: ANIME,
                  seasonYear: ${'$'}seasonYear,
                  genre: ${'$'}genre,
                  tag: ${'$'}tag,
                  format_in: [TV, MOVIE, ONA],
                  sort: [POPULARITY_DESC],
                  isAdult: false
                ) {
                  $COMPACT_SEARCH_FIELDS
                }
              }
            }
        """

        private const val UPCOMING_QUERY = """
            query (${'$'}page: Int, ${'$'}perPage: Int) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                media(
                  type: ANIME,
                  status: NOT_YET_RELEASED,
                  format_in: [TV, MOVIE, ONA],
                  sort: [POPULARITY_DESC],
                  isAdult: false
                ) {
                  $COMPACT_SEARCH_FIELDS
                }
              }
            }
        """

        private const val DETAIL_WITH_NESTED_RELATIONS_QUERY = """
            query (${'$'}id: Int) {
              Media(id: ${'$'}id, type: ANIME) {
                $MEDIA_FIELDS
                relations {
                  edges {
                    relationType(version: 2)
                    node {
                      $MEDIA_FIELDS
                      relations {
                        edges {
                          relationType(version: 2)
                          node {
                            $MEDIA_FIELDS
                          }
                        }
                      }
                    }
                  }
                }
              }
            }
        """

        private const val DETAIL_BY_MAL_NESTED_QUERY = """
            query (${'$'}idMal: Int) {
              Media(idMal: ${'$'}idMal, type: ANIME) {
                $MEDIA_FIELDS
                relations {
                  edges {
                    relationType(version: 2)
                    node {
                      $MEDIA_FIELDS
                      relations {
                        edges {
                          relationType(version: 2)
                          node {
                            $MEDIA_FIELDS
                          }
                        }
                      }
                    }
                  }
                }
              }
            }
        """

        private const val BATCH_RELATIONS_QUERY = """
            query (${'$'}ids: [Int]) {
              Page(page: 1, perPage: 10) {
                media(id_in: ${'$'}ids, type: ANIME) {
                  $MEDIA_FIELDS
                  relations {
                    edges {
                      relationType(version: 2)
                      node {
                        $MEDIA_FIELDS
                      }
                    }
                  }
                }
              }
            }
        """
    }
}
