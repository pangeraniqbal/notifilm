package com.notifilm.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.notifilm.app.R
import com.notifilm.app.ui.components.CountdownBadge
import com.notifilm.app.ui.components.NotifilmCard
import com.notifilm.app.ui.components.NotifilmEmptyState
import com.notifilm.app.ui.components.NotifilmHeroCard
import com.notifilm.app.ui.components.NotifilmPoster
import com.notifilm.app.ui.components.NotifilmPrimaryButton
import com.notifilm.app.ui.components.NotifilmSecondaryButton
import com.notifilm.app.ui.components.ReadySectionHeader
import com.notifilm.app.ui.components.UpcomingSectionHeader
import com.notifilm.app.ui.theme.NotifilmColors
import com.notifilm.app.ui.theme.NotifilmRadius
import com.notifilm.app.ui.viewmodel.EvaluatedFranchise
import com.notifilm.app.ui.viewmodel.HomeViewModel
import com.notifilm.app.ui.viewmodel.rememberAppContainer
import com.notifilm.app.ui.viewmodel.viewModelFactory
import com.notifilm.app.worker.NotifilmNotificationHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenFranchise: (String) -> Unit,
    onOpenAdd: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onOpenSettings: () -> Unit,
    onShowMessage: (String) -> Unit,
    onShowUndoMessage: (message: String, onUndo: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = rememberAppContainer()
    val vm: HomeViewModel = viewModel(
        factory = viewModelFactory { HomeViewModel(container.repository) },
    )
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var canNotify by remember {
        mutableStateOf(NotifilmNotificationHelper.canPostNotifications(context))
    }
    var bannerDismissed by rememberSaveable { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        canNotify = NotifilmNotificationHelper.canPostNotifications(context)
        onPauseOrDispose {}
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        canNotify = granted || NotifilmNotificationHelper.canPostNotifications(context)
    }

    fun triggerManualRefresh() {
        vm.refreshNow { updates ->
            onShowMessage(
                if (updates > 0) "$updates pembaruan rilis ditemukan" else "Semua jadwal sudah terbaru",
            )
        }
    }

    PullToRefreshBox(
        isRefreshing = state.isSyncing,
        onRefresh = ::triggerManualRefresh,
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 16.dp,
                bottom = 104.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.home_title),
                        style = MaterialTheme.typography.headlineLarge,
                        color = NotifilmColors.TextPrimary,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (state.totalTrackedCount > 0) {
                            IconButton(
                                onClick = ::triggerManualRefresh,
                                enabled = !state.isSyncing,
                            ) {
                                if (state.isSyncing) {
                                    CircularProgressIndicator(
                                        color = NotifilmColors.Primary,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(20.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = stringResource(R.string.action_refresh),
                                        tint = NotifilmColors.TextSecondary,
                                    )
                                }
                            }
                        }
                        IconButton(onClick = onOpenOnboarding) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = stringResource(R.string.onboarding_title),
                                tint = NotifilmColors.TextSecondary,
                            )
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = stringResource(R.string.action_settings),
                                tint = NotifilmColors.TextSecondary,
                            )
                        }
                    }
                }
            }

            if (state.isLoading) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            color = NotifilmColors.Primary,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
            } else if (state.totalTrackedCount == 0) {
                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    NotifilmEmptyState(
                        icon = Icons.Outlined.Movie,
                        title = "Belum ada tontonan disimpan",
                        subtitle = "Pilih film atau anime yang kamu tunggu lanjutannya — cukup ketuk posternya.",
                        actionLabel = "Bantu saya ingat",
                        onActionClick = onOpenOnboarding,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    NotifilmSecondaryButton(
                        text = "Cari judul langsung",
                        onClick = onOpenAdd,
                    )
                }
            } else {
                if (!canNotify && !bannerDismissed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    item(key = "notif_permission_banner") {
                        NotifilmCard(
                            containerColor = NotifilmColors.PrimaryContainer,
                            contentPadding = 14.dp,
                            onClick = {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.NotificationsActive,
                                        contentDescription = null,
                                        tint = NotifilmColors.Primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = "Aktifkan notifikasi rilis baru",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = NotifilmColors.OnPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Aktifkan",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = NotifilmColors.Primary,
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Nanti",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = NotifilmColors.TextSecondary,
                                    modifier = Modifier.clickable { bannerDismissed = true },
                                )
                            }
                        }
                    }
                }

                // Section 1: "• Siap ditonton (N)"
                if (state.readyItems.isNotEmpty()) {
                    item {
                        ReadySectionHeader(count = state.readyItems.size)
                    }

                    val heroItem = state.readyItems.first()
                    item(key = "hero_${heroItem.franchise.id}") {
                        HomeHeroReadyCard(
                            item = heroItem,
                            onOpenDetail = { onOpenFranchise(heroItem.franchise.id) },
                            onMarkWatched = {
                                val target = heroItem.summary.nextActionableEntry
                                if (target != null) {
                                    vm.markEntryWatched(heroItem.franchise.id, target.id, true)
                                    onShowUndoMessage(
                                        "${heroItem.franchise.title} · ${target.shortLabel} selesai",
                                    ) {
                                        vm.markEntryWatched(heroItem.franchise.id, target.id, false)
                                    }
                                }
                            },
                        )
                    }

                    val otherReady = state.readyItems.drop(1)
                    items(
                        items = otherReady,
                        key = { "ready_${it.franchise.id}" },
                    ) { item ->
                        HomeCompactReadyCard(
                            item = item,
                            onClick = { onOpenFranchise(item.franchise.id) },
                            onQuickWatched = {
                                val target = item.summary.nextActionableEntry
                                if (target != null) {
                                    vm.markEntryWatched(item.franchise.id, target.id, true)
                                    onShowUndoMessage(
                                        "${item.franchise.title} · ${target.shortLabel} selesai",
                                    ) {
                                        vm.markEntryWatched(item.franchise.id, target.id, false)
                                    }
                                }
                            },
                        )
                    }
                }

                // Section 2: "🕒 Segera rilis"
                if (state.upcomingItems.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(4.dp))
                        UpcomingSectionHeader()
                    }

                    items(
                        items = state.upcomingItems,
                        key = { "upcoming_${it.franchise.id}" },
                    ) { item ->
                        HomeUpcomingCard(
                            item = item,
                            onClick = { onOpenFranchise(item.franchise.id) },
                        )
                    }
                }

                // All tracked items are completed with no pending continuation
                if (state.readyItems.isEmpty() && state.upcomingItems.isEmpty()) {
                    item {
                        NotifilmEmptyState(
                            icon = Icons.Rounded.Check,
                            title = "Semua sudah kamu tonton",
                            subtitle = "Notifilm akan otomatis mengabari jika ada lanjutan baru diumumkan.",
                            actionLabel = stringResource(R.string.add_title),
                            onActionClick = onOpenAdd,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeroReadyCard(
    item: EvaluatedFranchise,
    onOpenDetail: () -> Unit,
    onMarkWatched: () -> Unit,
) {
    NotifilmHeroCard(onClick = onOpenDetail) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NotifilmPoster(
                title = item.franchise.title,
                posterUrl = item.summary.nextActionableEntry?.posterUrl ?: item.franchise.posterUrl,
                cornerRadius = NotifilmRadius.Poster,
                modifier = Modifier.size(width = 86.dp, height = 114.dp),
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = item.franchise.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = NotifilmColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.summary.readyHeadline ?: "Siap ditonton",
                    style = MaterialTheme.typography.bodyLarge,
                    color = NotifilmColors.TextPrimary.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        NotifilmPrimaryButton(
            text = stringResource(R.string.action_watched),
            leadingIcon = Icons.Rounded.Check,
            onClick = onMarkWatched,
        )
    }
}

@Composable
private fun HomeCompactReadyCard(
    item: EvaluatedFranchise,
    onClick: () -> Unit,
    onQuickWatched: () -> Unit,
) {
    NotifilmCard(
        onClick = onClick,
        contentPadding = 14.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NotifilmPoster(
                title = item.franchise.title,
                posterUrl = item.summary.nextActionableEntry?.posterUrl ?: item.franchise.posterUrl,
                cornerRadius = 12.dp,
                modifier = Modifier.size(width = 56.dp, height = 68.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = item.franchise.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = NotifilmColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.summary.readyHeadline ?: "Siap ditonton",
                    style = MaterialTheme.typography.bodyMedium,
                    color = NotifilmColors.ReadyGreen,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(NotifilmColors.SurfaceElevated)
                    .clickable(onClick = onQuickWatched),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = stringResource(R.string.action_watched),
                    tint = NotifilmColors.Primary,
                    modifier = Modifier.size(21.dp),
                )
            }
        }
    }
}

@Composable
private fun HomeUpcomingCard(
    item: EvaluatedFranchise,
    onClick: () -> Unit,
) {
    NotifilmCard(
        onClick = onClick,
        contentPadding = 14.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NotifilmPoster(
                title = item.franchise.title,
                posterUrl = item.summary.nextUpcomingEntry?.posterUrl ?: item.franchise.posterUrl,
                cornerRadius = 12.dp,
                modifier = Modifier.size(width = 54.dp, height = 64.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = item.franchise.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = NotifilmColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.summary.upcomingSubtitle ?: "Menunggu kabar",
                    style = MaterialTheme.typography.bodyMedium,
                    color = NotifilmColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            item.summary.countdownBadge?.let { badge ->
                Spacer(modifier = Modifier.width(10.dp))
                CountdownBadge(label = badge)
            }
        }
    }
}
