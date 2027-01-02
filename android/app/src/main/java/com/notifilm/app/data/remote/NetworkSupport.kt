package com.notifilm.app.data.remote

import com.notifilm.app.domain.model.DataSourceId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Lightweight thread-safe in-memory TTL cache to make repeated searches,
 * filter switches, and previews instantaneous (0 ms).
 */
class TimedMemoryCache<K : Any, V : Any>(
    private val maxEntries: Int = 80,
    private val ttlMs: Long = 10L * 60L * 1_000L,
) {
    private data class CacheEntry<V>(val value: V, val expiresAtMs: Long)

    private val map = LinkedHashMap<K, CacheEntry<V>>(maxEntries, 0.75f, true)

    @Synchronized
    fun get(key: K): V? {
        val entry = map[key] ?: return null
        if (System.currentTimeMillis() > entry.expiresAtMs) {
            map.remove(key)
            return null
        }
        return entry.value
    }

    @Synchronized
    fun put(key: K, value: V, customTtlMs: Long = ttlMs) {
        map[key] = CacheEntry(value, System.currentTimeMillis() + customTtlMs)
        if (map.size > maxEntries) {
            val eldest = map.entries.iterator().next().key
            map.remove(eldest)
        }
    }

    @Synchronized
    fun clear() {
        map.clear()
    }
}

/**
 * Per-source coroutine-safe rate limiter tuned for snappy interactive responsiveness
 * while strictly respecting public API quotas and HTTP 429 Retry-After headers.
 */
class SourceRateLimiter {

    private val mutexes = ConcurrentHashMap<DataSourceId, Mutex>()
    private val nextAllowedEpochMs = ConcurrentHashMap<DataSourceId, Long>()

    private fun minIntervalMs(source: DataSourceId): Long = when (source) {
        DataSourceId.IMDB_SUGGEST -> 60L
        DataSourceId.TMDB -> 90L
        DataSourceId.CINEMETA -> 120L
        DataSourceId.TVMAZE -> 160L
        DataSourceId.KITSU -> 220L
        DataSourceId.JIKAN_MAL -> 380L
        DataSourceId.ANILIST -> 450L
        DataSourceId.WIKIDATA -> 700L
    }

    suspend fun <T> withPermit(source: DataSourceId, block: suspend () -> T): T {
        val mutex = mutexes.computeIfAbsent(source) { Mutex() }
        mutex.withLock {
            val now = System.currentTimeMillis()
            val waitUntil = nextAllowedEpochMs[source] ?: 0L
            if (waitUntil > now) {
                delay(waitUntil - now)
            }
            nextAllowedEpochMs[source] = System.currentTimeMillis() + minIntervalMs(source)
        }
        return block()
    }

    fun backoff(source: DataSourceId, retryAfterSeconds: Long) {
        val clamped = retryAfterSeconds.coerceIn(1L, 30L)
        nextAllowedEpochMs[source] = System.currentTimeMillis() + clamped * 1_000L
    }
}

class ResilientHttpClient(
    private val okHttpClient: OkHttpClient,
    private val rateLimiter: SourceRateLimiter,
) {
    private val fastOkHttpClient: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    suspend fun getJson(
        source: DataSourceId,
        url: String,
        headers: Map<String, String> = emptyMap(),
        fastMode: Boolean = false,
    ): JsonElement? = executeJson(source, fastMode) {
        Request.Builder()
            .url(url)
            .get()
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .build()
    }

    suspend fun postJson(
        source: DataSourceId,
        url: String,
        bodyJson: String,
        headers: Map<String, String> = emptyMap(),
        fastMode: Boolean = false,
    ): JsonElement? = executeJson(source, fastMode) {
        Request.Builder()
            .url(url)
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .header("Accept", "application/json")
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .build()
    }

    private suspend fun executeJson(
        source: DataSourceId,
        fastMode: Boolean,
        requestBuilder: () -> Request,
    ): JsonElement? = withContext(Dispatchers.IO) {
        val client = if (fastMode) fastOkHttpClient else okHttpClient
        val maxAttempts = if (fastMode) 1 else 2
        val totalTimeoutMs = if (fastMode) 4_800L else 14_000L

        withTimeoutOrNull(totalTimeoutMs) {
            repeat(maxAttempts) { attempt ->
                try {
                    val response = rateLimiter.withPermit(source) {
                        client.newCall(requestBuilder()).awaitResponse()
                    }
                    response.use { res ->
                        val code = res.code
                        if (code == 429 || code == 503) {
                            val retryAfter = res.header("Retry-After")?.toLongOrNull() ?: 2L
                            rateLimiter.backoff(source, retryAfter)
                            if (!fastMode && attempt == 0 && retryAfter <= 3L) {
                                delay(retryAfter * 1_000L)
                                return@repeat
                            }
                            return@withTimeoutOrNull null
                        }
                        if (!res.isSuccessful) {
                            return@withTimeoutOrNull null
                        }
                        val rawBody = res.body?.string()?.trim().orEmpty()
                        if (rawBody.isEmpty()) return@withTimeoutOrNull null
                        return@withTimeoutOrNull runCatching { json.parseToJsonElement(rawBody) }.getOrNull()
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: IOException) {
                    if (!fastMode && attempt == 0) {
                        delay(300L)
                    } else {
                        return@withTimeoutOrNull null
                    }
                } catch (_: Exception) {
                    return@withTimeoutOrNull null
                }
            }
            null
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

private suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (cont.isActive) cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            if (cont.isActive) {
                cont.resume(response)
            } else {
                response.close()
            }
        }
    })
}

// --- Safe JSON extraction helpers (immune to JsonNull & schema drift) ---

fun JsonElement?.asObjectOrNull(): JsonObject? = this as? JsonObject

fun JsonElement?.asArrayOrEmpty(): JsonArray = (this as? JsonArray) ?: JsonArray(emptyList())

fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

fun JsonObject.arr(key: String): JsonArray = (this[key] as? JsonArray) ?: JsonArray(emptyList())

fun JsonObject.str(key: String): String? {
    val el = this[key] ?: return null
    if (el is JsonNull) return null
    val content = (el as? JsonPrimitive)?.content ?: return null
    return content.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
}

fun JsonObject.intVal(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

fun JsonObject.longVal(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

fun JsonObject.doubleVal(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull

fun JsonObject.boolVal(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

fun JsonObject.stringList(key: String): List<String> = arr(key).mapNotNull { el ->
    if (el is JsonNull) null else (el as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
}

/**
 * Strips HTML tags and condenses text into a crisp single-sentence memory trigger
 * (used only when the user taps "Saya lupa").
 */
object TextSanitizer {
    private val blockTagRegex = Regex("</?(?:p|br|div|li|h[1-6])\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val htmlTagRegex = Regex("<[^>]*>")
    private val multiSpaceRegex = Regex("\\s+")
    private val spaceBeforePunctRegex = Regex("\\s+([,.;:!?])")

    fun toShortMemoryHint(raw: String?, maxChars: Int = 115): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw
            .replace(blockTagRegex, " ")
            .replace(htmlTagRegex, "")
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&#039;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(multiSpaceRegex, " ")
            .replace(spaceBeforePunctRegex, "$1")
            .trim()
        if (cleaned.isEmpty()) return null

        val firstSentenceEnd = cleaned.indexOfFirst { it == '.' || it == '!' || it == '?' }
        val candidate = if (firstSentenceEnd in 24..maxChars) {
            cleaned.substring(0, firstSentenceEnd + 1)
        } else {
            cleaned
        }

        return if (candidate.length <= maxChars) {
            candidate
        } else {
            candidate.take(maxChars - 1).substringBeforeLast(' ', candidate.take(maxChars - 1)) + "…"
        }
    }
}

/**
 * Maps Indonesian UI clue chips ("Sekolah", "Fantasi", "Isekai", "Aksi", etc.)
 * to each upstream source's genre/tag taxonomy.
 */
object ClueGenreMapper {

    data class MappedGenre(
        val anilistGenre: String? = null,
        val anilistTag: String? = null,
        val cinemetaGenre: String? = null,
        val tmdbMovieGenreId: Int? = null,
        val tmdbTvGenreId: Int? = null,
    )

    fun map(indonesianLabel: String?): MappedGenre {
        return when (indonesianLabel?.trim()?.lowercase()) {
            "aksi", "action" -> MappedGenre(
                anilistGenre = "Action",
                cinemetaGenre = "Action",
                tmdbMovieGenreId = 28,
                tmdbTvGenreId = 10759,
            )
            "fantasi", "fantasy" -> MappedGenre(
                anilistGenre = "Fantasy",
                cinemetaGenre = "Fantasy",
                tmdbMovieGenreId = 14,
                tmdbTvGenreId = 10765,
            )
            "isekai" -> MappedGenre(
                anilistTag = "Isekai",
                cinemetaGenre = "Fantasy",
                tmdbMovieGenreId = 14,
                tmdbTvGenreId = 10765,
            )
            "sekolah", "school" -> MappedGenre(
                anilistTag = "School",
                cinemetaGenre = "Drama",
                tmdbMovieGenreId = 18,
                tmdbTvGenreId = 18,
            )
            "sci-fi", "scifi", "fiksi ilmiah" -> MappedGenre(
                anilistGenre = "Sci-Fi",
                cinemetaGenre = "Sci-Fi",
                tmdbMovieGenreId = 878,
                tmdbTvGenreId = 10765,
            )
            "romansa", "romance" -> MappedGenre(
                anilistGenre = "Romance",
                cinemetaGenre = "Romance",
                tmdbMovieGenreId = 10749,
                tmdbTvGenreId = 18,
            )
            "misteri", "mystery" -> MappedGenre(
                anilistGenre = "Mystery",
                cinemetaGenre = "Mystery",
                tmdbMovieGenreId = 9648,
                tmdbTvGenreId = 9648,
            )
            "horor", "horror" -> MappedGenre(
                anilistGenre = "Horror",
                cinemetaGenre = "Horror",
                tmdbMovieGenreId = 27,
                tmdbTvGenreId = 9648,
            )
            "komedi", "comedy" -> MappedGenre(
                anilistGenre = "Comedy",
                cinemetaGenre = "Comedy",
                tmdbMovieGenreId = 35,
                tmdbTvGenreId = 35,
            )
            "petualangan", "adventure" -> MappedGenre(
                anilistGenre = "Adventure",
                cinemetaGenre = "Adventure",
                tmdbMovieGenreId = 12,
                tmdbTvGenreId = 10759,
            )
            "thriller" -> MappedGenre(
                anilistGenre = "Thriller",
                cinemetaGenre = "Thriller",
                tmdbMovieGenreId = 53,
                tmdbTvGenreId = 80,
            )
            "slice of life", "kehidupan" -> MappedGenre(
                anilistGenre = "Slice of Life",
                cinemetaGenre = "Drama",
                tmdbMovieGenreId = 18,
                tmdbTvGenreId = 18,
            )
            else -> MappedGenre()
        }
    }
}
