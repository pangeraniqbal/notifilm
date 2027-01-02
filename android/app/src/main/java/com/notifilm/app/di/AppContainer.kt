package com.notifilm.app.di

import android.content.Context
import com.notifilm.app.data.aggregator.FranchiseGraphBuilder
import com.notifilm.app.data.local.NotifilmDatabase
import com.notifilm.app.data.local.UserPreferencesRepository
import com.notifilm.app.data.remote.AniListClient
import com.notifilm.app.data.remote.CinemetaClient
import com.notifilm.app.data.remote.ImdbSuggestClient
import com.notifilm.app.data.remote.JikanClient
import com.notifilm.app.data.remote.KitsuClient
import com.notifilm.app.data.remote.ResilientHttpClient
import com.notifilm.app.data.remote.SourceRateLimiter
import com.notifilm.app.data.remote.TmdbClient
import com.notifilm.app.data.remote.TvMazeClient
import com.notifilm.app.data.remote.WikidataClient
import com.notifilm.app.data.repository.NotifilmRepository
import okhttp3.OkHttpClient

/**
 * Lightweight, zero-overhead manual DI container owned by NotifilmApplication.
 */
class AppContainer(
    context: Context,
    sharedOkHttpClient: OkHttpClient,
) {
    private val appContext = context.applicationContext

    val database: NotifilmDatabase by lazy {
        NotifilmDatabase.create(appContext)
    }

    val preferencesRepository: UserPreferencesRepository by lazy {
        UserPreferencesRepository(appContext)
    }

    private val rateLimiter: SourceRateLimiter by lazy {
        SourceRateLimiter()
    }

    private val httpClient: ResilientHttpClient by lazy {
        ResilientHttpClient(sharedOkHttpClient, rateLimiter)
    }

    val imdbSuggestClient: ImdbSuggestClient by lazy { ImdbSuggestClient(httpClient) }
    val aniListClient: AniListClient by lazy { AniListClient(httpClient) }
    val jikanClient: JikanClient by lazy { JikanClient(httpClient) }
    val kitsuClient: KitsuClient by lazy { KitsuClient(httpClient) }
    val tvMazeClient: TvMazeClient by lazy { TvMazeClient(httpClient) }
    val cinemetaClient: CinemetaClient by lazy { CinemetaClient(httpClient) }
    val wikidataClient: WikidataClient by lazy { WikidataClient(httpClient) }
    val tmdbClient: TmdbClient by lazy {
        TmdbClient(httpClient) { preferencesRepository.effectiveTmdbApiKey() }
    }

    val franchiseGraphBuilder: FranchiseGraphBuilder by lazy {
        FranchiseGraphBuilder(
            aniListClient = aniListClient,
            jikanClient = jikanClient,
            kitsuClient = kitsuClient,
            tvMazeClient = tvMazeClient,
            cinemetaClient = cinemetaClient,
            wikidataClient = wikidataClient,
            tmdbClient = tmdbClient,
        )
    }

    val repository: NotifilmRepository by lazy {
        NotifilmRepository(
            trackedFranchiseDao = database.trackedFranchiseDao(),
            notificationEventDao = database.notificationEventDao(),
            preferencesRepository = preferencesRepository,
            imdbSuggestClient = imdbSuggestClient,
            aniListClient = aniListClient,
            jikanClient = jikanClient,
            kitsuClient = kitsuClient,
            tvMazeClient = tvMazeClient,
            cinemetaClient = cinemetaClient,
            tmdbClient = tmdbClient,
            graphBuilder = franchiseGraphBuilder,
        )
    }
}
