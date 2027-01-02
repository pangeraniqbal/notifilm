package com.notifilm.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.notifilm.app.R
import com.notifilm.app.ui.components.NotifilmAddFab
import com.notifilm.app.ui.navigation.NotifilmBottomBar
import com.notifilm.app.ui.navigation.NotifilmRoute
import com.notifilm.app.ui.navigation.TopLevelDestination
import com.notifilm.app.ui.screens.AddMediaScreen
import com.notifilm.app.ui.screens.FranchiseDetailScreen
import com.notifilm.app.ui.screens.HomeScreen
import com.notifilm.app.ui.screens.LibraryScreen
import com.notifilm.app.ui.screens.OnboardingScreen
import com.notifilm.app.ui.screens.ScheduleScreen
import com.notifilm.app.ui.screens.SettingsScreen
import com.notifilm.app.ui.theme.NotifilmColors
import com.notifilm.app.ui.theme.NotifilmTheme
import com.notifilm.app.ui.viewmodel.rememberAppContainer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun NotifilmApp(
    deepLinkFranchiseId: String? = null,
    onDeepLinkConsumed: () -> Unit = {},
) {
    NotifilmTheme {
        val container = rememberAppContainer()
        var startDestination by remember { mutableStateOf<NotifilmRoute?>(null) }

        LaunchedEffect(Unit) {
            val prefs = container.preferencesRepository.current()
            val hasSavedItems = container.repository.observeTrackedIds().first().isNotEmpty()
            startDestination = if (!prefs.hasCompletedOnboarding && !hasSavedItems && deepLinkFranchiseId.isNullOrBlank()) {
                NotifilmRoute.Onboarding
            } else {
                NotifilmRoute.Home
            }
        }

        val resolvedStart = startDestination
        if (resolvedStart == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(NotifilmColors.Background),
            )
            return@NotifilmTheme
        }

        val navController = rememberNavController()
        val snackbarHostState = remember { SnackbarHostState() }
        val coroutineScope = rememberCoroutineScope()
        val undoLabel = stringResource(R.string.action_undo)

        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentDestination = navBackStackEntry?.destination

        val activeTopLevel: TopLevelDestination? = when {
            currentDestination == null -> if (resolvedStart == NotifilmRoute.Home) TopLevelDestination.HOME else null
            currentDestination.hasRoute<NotifilmRoute.Home>() -> TopLevelDestination.HOME
            currentDestination.hasRoute<NotifilmRoute.Schedule>() -> TopLevelDestination.SCHEDULE
            currentDestination.hasRoute<NotifilmRoute.Library>() -> TopLevelDestination.LIBRARY
            else -> null
        }

        val showBottomBar = activeTopLevel != null
        val showAddFab = activeTopLevel == TopLevelDestination.HOME ||
            activeTopLevel == TopLevelDestination.LIBRARY

        fun showToastMessage(message: String) {
            coroutineScope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(
                    message = message,
                    duration = SnackbarDuration.Short,
                )
            }
        }

        fun showUndoMessage(message: String, onUndo: () -> Unit) {
            coroutineScope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                val result = snackbarHostState.showSnackbar(
                    message = message,
                    actionLabel = undoLabel,
                    duration = SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    onUndo()
                }
            }
        }

        LaunchedEffect(deepLinkFranchiseId) {
            if (!deepLinkFranchiseId.isNullOrBlank()) {
                navController.navigate(NotifilmRoute.FranchiseDetail(deepLinkFranchiseId)) {
                    launchSingleTop = true
                }
                onDeepLinkConsumed()
            }
        }

        Scaffold(
            containerColor = NotifilmColors.Background,
            contentColor = NotifilmColors.TextPrimary,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = NotifilmColors.SurfaceElevated,
                        contentColor = NotifilmColors.TextPrimary,
                        actionColor = NotifilmColors.Primary,
                    )
                }
            },
            bottomBar = {
                AnimatedVisibility(
                    visible = showBottomBar,
                    enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(tween(150)),
                    exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(tween(120)),
                ) {
                    NotifilmBottomBar(
                        currentDestination = activeTopLevel ?: TopLevelDestination.HOME,
                        onSelectDestination = { destination ->
                            navController.navigate(destination.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                    )
                }
            },
            floatingActionButton = {
                AnimatedVisibility(
                    visible = showAddFab,
                    enter = scaleIn(tween(160)) + fadeIn(tween(160)),
                    exit = scaleOut(tween(120)) + fadeOut(tween(120)),
                ) {
                    NotifilmAddFab(
                        onClick = {
                            navController.navigate(NotifilmRoute.AddMedia) {
                                launchSingleTop = true
                            }
                        },
                    )
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                NavHost(
                    navController = navController,
                    startDestination = resolvedStart,
                    enterTransition = { fadeIn(animationSpec = tween(200)) },
                    exitTransition = { fadeOut(animationSpec = tween(160)) },
                    popEnterTransition = { fadeIn(animationSpec = tween(180)) },
                    popExitTransition = { fadeOut(animationSpec = tween(160)) },
                ) {
                    composable<NotifilmRoute.Onboarding> {
                        OnboardingScreen(
                            onFinished = {
                                navController.navigate(NotifilmRoute.Home) {
                                    popUpTo<NotifilmRoute.Onboarding> { inclusive = true }
                                    launchSingleTop = true
                                }
                            },
                        )
                    }

                    composable<NotifilmRoute.Home> {
                        HomeScreen(
                            onOpenFranchise = { id ->
                                navController.navigate(NotifilmRoute.FranchiseDetail(id))
                            },
                            onOpenAdd = {
                                navController.navigate(NotifilmRoute.AddMedia)
                            },
                            onOpenOnboarding = {
                                navController.navigate(NotifilmRoute.Onboarding)
                            },
                            onOpenSettings = {
                                navController.navigate(NotifilmRoute.Settings)
                            },
                            onShowMessage = ::showToastMessage,
                            onShowUndoMessage = ::showUndoMessage,
                        )
                    }

                    composable<NotifilmRoute.Schedule> {
                        ScheduleScreen(
                            onOpenFranchise = { id ->
                                navController.navigate(NotifilmRoute.FranchiseDetail(id))
                            },
                            onOpenAdd = {
                                navController.navigate(NotifilmRoute.AddMedia)
                            },
                            onShowMessage = ::showToastMessage,
                        )
                    }

                    composable<NotifilmRoute.Library> {
                        LibraryScreen(
                            onOpenFranchise = { id ->
                                navController.navigate(NotifilmRoute.FranchiseDetail(id))
                            },
                            onOpenAdd = {
                                navController.navigate(NotifilmRoute.AddMedia)
                            },
                        )
                    }

                    composable<NotifilmRoute.AddMedia> {
                        AddMediaScreen(
                            onBack = { navController.popBackStack() },
                            onShowMessage = ::showToastMessage,
                        )
                    }

                    composable<NotifilmRoute.FranchiseDetail> { backStackEntry ->
                        val route = backStackEntry.toRoute<NotifilmRoute.FranchiseDetail>()
                        FranchiseDetailScreen(
                            franchiseId = route.franchiseId,
                            onBack = { navController.popBackStack() },
                            onShowMessage = ::showToastMessage,
                        )
                    }

                    composable<NotifilmRoute.Settings> {
                        SettingsScreen(
                            onBack = { navController.popBackStack() },
                            onShowMessage = ::showToastMessage,
                        )
                    }
                }
            }
        }
    }
}
