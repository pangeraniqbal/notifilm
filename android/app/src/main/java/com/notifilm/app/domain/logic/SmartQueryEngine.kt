package com.notifilm.app.domain.logic

import com.notifilm.app.data.aggregator.MultiSourceReconciler
import com.notifilm.app.domain.model.MediaCandidate
import kotlin.math.min

/**
 * Fast, offline-ready smart query engine providing:
 * 1) Instant predictive suggestions (< 1ms) from popular aliases, abbreviations, and recent searches
 * 2) Typo tolerance via Damerau-Levenshtein edit distance (transpositions, missing/extra/wrong chars)
 * 3) Query expansion (e.g., "jjk" -> "Jujutsu Kaisen", "attak on ttan" -> "Attack on Titan")
 * 4) Smart fuzzy reranking so partial prefixes and typoed queries put the right title at #1
 */
object SmartQueryEngine {

    data class KnownAlias(
        val canonicalTitle: String,
        val aliases: List<String>,
    )

    val popularAliases: List<KnownAlias> = listOf(
        // Anime
        KnownAlias("Attack on Titan", listOf("aot", "snk", "shingeki no kyojin", "attack titan")),
        KnownAlias("Jujutsu Kaisen", listOf("jjk", "jujutsu")),
        KnownAlias("Demon Slayer", listOf("kny", "kimetsu no yaiba", "kimetsu", "demon")),
        KnownAlias("Solo Leveling", listOf("sl", "ore dake level up", "solo")),
        KnownAlias("One Piece", listOf("op", "onepiece", "luffy")),
        KnownAlias("Chainsaw Man", listOf("csm", "chainsaw", "denji")),
        KnownAlias("Frieren: Beyond Journey's End", listOf("frieren", "sousou no frieren")),
        KnownAlias("My Hero Academia", listOf("mha", "bnha", "boku no hero", "hero academia")),
        KnownAlias("One Punch Man", listOf("opm", "saitama", "one punch")),
        KnownAlias("Naruto Shippuden", listOf("naruto", "shippuden", "boruto")),
        KnownAlias("Bleach: Thousand-Year Blood War", listOf("bleach", "tybw")),
        KnownAlias("Spy x Family", listOf("sxf", "spyxfamily", "spy family")),
        KnownAlias("Hunter x Hunter", listOf("hxh", "hunter")),
        KnownAlias("Fullmetal Alchemist: Brotherhood", listOf("fma", "fmab", "fullmetal")),
        KnownAlias("Re:Zero", listOf("rezero", "re zero", "subaru")),
        KnownAlias("Mushoku Tensei", listOf("mushoku", "jobless reincarnation")),
        KnownAlias("That Time I Got Reincarnated as a Slime", listOf("tensura", "slime", "rimuru")),
        KnownAlias("Sword Art Online", listOf("sao", "kirito")),
        KnownAlias("KonoSuba", listOf("konosuba", "kono suba")),
        KnownAlias("Overlord", listOf("overlord", "ainz")),
        KnownAlias("DanMachi", listOf("danmachi", "dungeon")),
        KnownAlias("Dandadan", listOf("dandadan", "dan da dan")),
        KnownAlias("Kaiju No. 8", listOf("kaiju", "kaiju 8", "kaiju no 8")),
        KnownAlias("Oshi no Ko", listOf("oshi no ko", "oshinoko")),
        KnownAlias("Blue Lock", listOf("bluelock", "blue lock")),
        KnownAlias("Vinland Saga", listOf("vinland")),
        KnownAlias("Haikyuu!!", listOf("haikyu", "haikyuu")),
        KnownAlias("Tokyo Revengers", listOf("tokrev", "tokyo revengers")),
        KnownAlias("Dr. Stone", listOf("dr stone", "drstone", "senku")),
        KnownAlias("The Eminence in Shadow", listOf("kage no jitsuryokusha", "eminence", "shadow")),
        KnownAlias("Mashle", listOf("mashle")),
        KnownAlias("Sakamoto Days", listOf("sakamoto")),
        KnownAlias("Black Clover", listOf("black clover", "asta")),
        KnownAlias("Wind Breaker", listOf("wind breaker", "windbreaker")),
        KnownAlias("Classroom of the Elite", listOf("cote", "youzitsu", "classroom elite")),
        KnownAlias("Made in Abyss", listOf("mia", "made in abyss")),
        KnownAlias("Cyberpunk: Edgerunners", listOf("cyberpunk", "edgerunners")),
        KnownAlias("Arcane", listOf("arcane", "league of legends")),
        // Movies & Sagas
        KnownAlias("Dune", listOf("dune", "dune part two", "dune messiah")),
        KnownAlias("Spider-Man: Across the Spider-Verse", listOf("spiderman", "spider man", "spiderverse", "spider verse")),
        KnownAlias("Avatar", listOf("avatar", "avatar fire and ash", "way of water")),
        KnownAlias("Avengers", listOf("mcu", "avengers", "marvel", "doomsday", "secret wars")),
        KnownAlias("John Wick", listOf("john wick", "jw", "ballerina")),
        KnownAlias("Harry Potter", listOf("hp", "harry potter")),
        KnownAlias("The Lord of the Rings", listOf("lotr", "lord of the rings")),
        KnownAlias("Star Wars", listOf("sw", "star wars")),
        KnownAlias("The Batman", listOf("batman", "the batman")),
        KnownAlias("Mission: Impossible", listOf("mi", "mission impossible")),
        KnownAlias("Fast & Furious", listOf("ff", "fast furious", "fast x")),
        KnownAlias("Kung Fu Panda", listOf("kung fu panda", "kungfu panda")),
        KnownAlias("Inside Out", listOf("inside out")),
        KnownAlias("Deadpool & Wolverine", listOf("deadpool", "wolverine")),
        KnownAlias("Zootopia", listOf("zootopia")),
        KnownAlias("Frozen", listOf("frozen")),
        // Series & K-Dramas
        KnownAlias("Stranger Things", listOf("stranger things", "st")),
        KnownAlias("Squid Game", listOf("squid game", "squid")),
        KnownAlias("The Last of Us", listOf("tlou", "last of us")),
        KnownAlias("House of the Dragon", listOf("hotd", "house of dragon")),
        KnownAlias("Game of Thrones", listOf("got", "game of thrones")),
        KnownAlias("The Boys", listOf("the boys", "boys")),
        KnownAlias("Wednesday", listOf("wednesday")),
        KnownAlias("One Piece Live Action", listOf("one piece live")),
        KnownAlias("Sweet Home", listOf("sweet home")),
        KnownAlias("All of Us Are Dead", listOf("all of us are dead", "aouad")),
        KnownAlias("Alice in Borderland", listOf("alice in borderland", "aib")),
        KnownAlias("Breaking Bad", listOf("breaking bad", "bb")),
        KnownAlias("Money Heist", listOf("money heist", "la casa de papel")),
        KnownAlias("Invincible", listOf("invincible")),
        KnownAlias("Fallout", listOf("fallout")),
        KnownAlias("Severance", listOf("severance")),
        KnownAlias("The Bear", listOf("the bear")),
    )

    val trendingQuickChips: List<String> = listOf(
        "Solo Leveling",
        "Jujutsu Kaisen",
        "Demon Slayer",
        "Dune",
        "Stranger Things",
        "Frieren",
        "Spider-Verse",
        "Squid Game",
    )

    /**
     * Generates instant (< 1ms) predictive suggestions while typing from recent searches
     * and the popular franchise dictionary — tolerant to prefixes and typos.
     */
    fun instantPredictions(
        rawQuery: String,
        recentSearches: List<String> = emptyList(),
        limit: Int = 6,
    ): List<String> {
        val normQuery = MultiSourceReconciler.normalizeTitle(rawQuery)
        if (normQuery.isEmpty()) return emptyList()

        val scored = LinkedHashMap<String, Int>()

        fun consider(label: String, terms: List<String>, baseBoost: Int) {
            var best = 0
            for (term in terms) {
                val normTerm = MultiSourceReconciler.normalizeTitle(term)
                if (normTerm.isEmpty()) continue
                val score = when {
                    normTerm == normQuery -> 1_000
                    normTerm.startsWith(normQuery) -> 850
                    normTerm.split(' ').any { it.startsWith(normQuery) } -> 720
                    normQuery.length >= 3 && normTerm.contains(normQuery) -> 600
                    normQuery.length >= 3 -> {
                        val dist = damerauLevenshtein(normQuery, normTerm.take(normQuery.length + 2))
                        val maxDist = allowedEditDistance(normQuery.length)
                        if (dist <= maxDist) {
                            520 - dist * 120
                        } else {
                            // Check token-level typo match
                            val words = normTerm.split(' ')
                            val tokenBest = words.minOfOrNull { w ->
                                if (w.length < 3) 99 else damerauLevenshtein(normQuery, w)
                            } ?: 99
                            if (tokenBest <= maxDist) 460 - tokenBest * 110 else 0
                        }
                    }
                    else -> 0
                }
                if (score > best) best = score
            }
            if (best > 0) {
                val finalScore = best + baseBoost
                val prev = scored[label] ?: 0
                if (finalScore > prev) scored[label] = finalScore
            }
        }

        recentSearches.forEach { recent ->
            consider(recent, listOf(recent), baseBoost = 90)
        }
        popularAliases.forEach { entry ->
            consider(entry.canonicalTitle, listOf(entry.canonicalTitle) + entry.aliases, baseBoost = 0)
        }

        return scored.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .filter { !it.equals(rawQuery.trim(), ignoreCase = true) }
            .take(limit)
    }

    /**
     * Resolves an abbreviation or typoed query into a cleaner secondary search query
     * (e.g., "jjk" -> "Jujutsu Kaisen", "attak on ttan" -> "Attack on Titan").
     * Returns null if the original query is already exact/clean.
     */
    fun resolveExpandedOrCorrectedQuery(rawQuery: String): String? {
        val norm = MultiSourceReconciler.normalizeTitle(rawQuery)
        if (norm.length < 2) return null

        // 1) Exact abbreviation/alias match (e.g., "jjk", "aot", "kny", "tlou")
        popularAliases.firstOrNull { entry ->
            entry.aliases.any { MultiSourceReconciler.normalizeTitle(it) == norm }
        }?.let { match ->
            if (!match.canonicalTitle.equals(rawQuery.trim(), ignoreCase = true)) {
                return match.canonicalTitle
            }
        }

        // 2) Typo match against canonical titles & multi-char aliases (length >= 4)
        if (norm.length >= 4) {
            var bestTitle: String? = null
            var bestDist = Int.MAX_VALUE
            val maxAllowed = allowedEditDistance(norm.length)

            for (entry in popularAliases) {
                val candidates = listOf(entry.canonicalTitle) + entry.aliases.filter { it.length >= 4 }
                for (cand in candidates) {
                    val normCand = MultiSourceReconciler.normalizeTitle(cand)
                    if (normCand == norm) return null // already exact
                    val dist = damerauLevenshtein(norm, normCand)
                    if (dist in 1..maxAllowed && dist < bestDist) {
                        bestDist = dist
                        bestTitle = entry.canonicalTitle
                    }
                }
            }
            return bestTitle
        }

        return null
    }

    /**
     * Reranks merged search candidates so prefix matches, exact titles, and typo-tolerant
     * matches always surface at the top, even when typing incomplete titles.
     */
    fun rankCandidates(
        rawQuery: String,
        expandedQuery: String?,
        candidates: List<MediaCandidate>,
    ): List<MediaCandidate> {
        val queries = listOfNotNull(rawQuery, expandedQuery)
            .map(MultiSourceReconciler::normalizeTitle)
            .filter { it.isNotEmpty() }
            .distinct()

        if (queries.isEmpty()) return candidates

        return candidates.sortedByDescending { candidate ->
            val allTitles = (listOf(candidate.title) + candidate.alternativeTitles)
                .map(MultiSourceReconciler::normalizeTitle)
                .filter { it.isNotEmpty() }

            var bestMatchScore = 0.0
            for (q in queries) {
                for (t in allTitles) {
                    val s = computeTitleRelevance(q, t)
                    if (s > bestMatchScore) bestMatchScore = s
                }
            }

            val multiSourceBonus = (candidate.sources.size - 1).coerceAtLeast(0) * 3_500.0
            val posterBonus = if (!candidate.posterUrl.isNullOrBlank()) 2_000.0 else 0.0
            val popScaled = min(candidate.popularityScore, 500_000.0) / 100.0

            bestMatchScore + multiSourceBonus + posterBonus + popScaled
        }
    }

    /**
     * Typo-tolerant local filter check (used by Koleksiku local search).
     */
    fun matchesLocally(rawQuery: String, targetTitle: String): Boolean {
        val q = MultiSourceReconciler.normalizeTitle(rawQuery)
        if (q.isEmpty()) return true
        val t = MultiSourceReconciler.normalizeTitle(targetTitle)
        if (t.contains(q)) return true
        return computeTitleRelevance(q, t) >= 10_000.0
    }

    fun computeTitleRelevance(normQuery: String, normTitle: String): Double {
        if (normQuery.isEmpty() || normTitle.isEmpty()) return 0.0
        if (normTitle == normQuery) return 60_000.0
        if (normTitle.startsWith(normQuery)) return 44_000.0

        val titleWords = normTitle.split(' ')
        val queryWords = normQuery.split(' ').filter { it.isNotEmpty() }

        // Every query word matches prefix of some title word (e.g., "solo lev" -> "solo leveling")
        if (queryWords.isNotEmpty() && queryWords.all { qw -> titleWords.any { tw -> tw.startsWith(qw) } }) {
            return 34_000.0
        }

        if (normTitle.contains(normQuery)) return 26_000.0

        // Fuzzy full-string & token-level typo matching
        val maxDist = allowedEditDistance(normQuery.length)
        val fullDist = damerauLevenshtein(normQuery, normTitle)
        if (fullDist <= maxDist) {
            return 22_000.0 - fullDist * 3_500.0
        }

        // Prefix-window typo match (e.g., "jujtsu" vs "jujutsu kaisen")
        val window = normTitle.take(normQuery.length + 2)
        val windowDist = damerauLevenshtein(normQuery, window)
        if (normQuery.length >= 4 && windowDist <= maxDist) {
            return 19_000.0 - windowDist * 3_000.0
        }

        // Multi-word typo match (e.g., "attak ttan" vs "attack on titan")
        if (queryWords.isNotEmpty()) {
            var matchedTokens = 0
            for (qw in queryWords) {
                val allowed = allowedEditDistance(qw.length)
                val tokenMatched = titleWords.any { tw ->
                    tw.startsWith(qw) || (qw.length >= 3 && damerauLevenshtein(qw, tw) <= allowed)
                }
                if (tokenMatched) matchedTokens++
            }
            if (matchedTokens == queryWords.size) return 16_000.0
            if (matchedTokens > 0) return (matchedTokens.toDouble() / queryWords.size) * 10_000.0
        }

        return 0.0
    }

    private fun allowedEditDistance(length: Int): Int = when {
        length <= 3 -> 0
        length <= 6 -> 1
        length <= 11 -> 2
        else -> 3
    }

    /**
     * Optimal String Alignment / Damerau-Levenshtein distance supporting
     * insertions, deletions, substitutions, and adjacent character transpositions.
     */
    fun damerauLevenshtein(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        if (m == 0) return n
        if (n == 0) return m
        if (kotlin.math.abs(m - n) > 4) return kotlin.math.abs(m - n)

        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in 0..m) dp[i][0] = i
        for (j in 0..n) dp[0][j] = j

        for (i in 1..m) {
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var value = min(
                    min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                    dp[i - 1][j - 1] + cost,
                )
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    value = min(value, dp[i - 2][j - 2] + 1)
                }
                dp[i][j] = value
            }
        }
        return dp[m][n]
    }
}
