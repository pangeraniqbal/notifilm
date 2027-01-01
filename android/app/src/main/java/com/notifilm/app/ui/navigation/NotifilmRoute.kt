package com.notifilm.app.ui.navigation

import kotlinx.serialization.Serializable

/**
 * Type-safe Navigation Compose routes for all Notifilm screens.
 */
sealed interface NotifilmRoute {
    @Serializable
    data object Onboarding : NotifilmRoute

    @Serializable
    data object Home : NotifilmRoute

    @Serializable
    data object Schedule : NotifilmRoute

    @Serializable
    data object Library : NotifilmRoute

    @Serializable
    data object AddMedia : NotifilmRoute

    @Serializable
    data class FranchiseDetail(val franchiseId: String) : NotifilmRoute

    @Serializable
    data object Settings : NotifilmRoute
}
