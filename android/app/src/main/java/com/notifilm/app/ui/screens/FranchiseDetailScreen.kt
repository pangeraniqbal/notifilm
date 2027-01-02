package com.notifilm.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.notifilm.app.R
import com.notifilm.app.domain.logic.IndonesianDateFormatter
import com.notifilm.app.domain.model.EntryKind
import com.notifilm.app.domain.model.EntryReleaseState
import com.notifilm.app.domain.model.FranchiseEntry
import com.notifilm.app.domain.model.MediaType
import com.notifilm.app.ui.components.CountdownBadge
import com.notifilm.app.ui.components.NotifilmCard
import com.notifilm.app.ui.components.NotifilmPoster
import com.notifilm.app.ui.components.QuickProgressSheet
import com.notifilm.app.ui.theme.NotifilmColors
import com.notifilm.app.ui.theme.NotifilmRadius
import com.notifilm.app.ui.viewmodel.FranchiseDetailViewModel
import com.notifilm.app.ui.viewmodel.rememberAppContainer
import com.notifilm.app.ui.viewmodel.viewModelFactory

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FranchiseDetailScreen(
    franchiseId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = rememberAppContainer()
    val vm: FranchiseDetailViewModel = viewModel(
        key = "detail_$franchiseId",
        factory = viewModelFactory {
            FranchiseDetailViewModel(
                franchiseId = franchiseId,
                repository = container.repository,
            )
        },
    )
    val state by vm.uiState.collectAsStateWithLifecycle()
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showQuickProgressSheet by remember { mutableStateOf(false) }

    LaunchedEffect(state.isDeleted) {
        if (state.isDeleted) {
            onBack()
        }
    }

    val franchise = state.franchise

    if (showDeleteDialog && franchise != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = NotifilmColors.Surface,
            titleContentColor = NotifilmColors.TextPrimary,
            textContentColor = NotifilmColors.TextSecondary,
            title = { Text(text = "Hapus dari koleksi?") },
            text = { Text(text = "${franchise.title} tidak akan dipantau lagi.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        vm.deleteFranchise()
                    },
                ) {
                    Text(text = "Hapus", color = NotifilmColors.AlertCoral)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(text = "Batal", color = NotifilmColors.TextSecondary)
                }
            },
        )
    }

    if (showQuickProgressSheet && franchise != null) {
        QuickProgressSheet(
            titleFallback = franchise.title,
            posterFallback = franchise.posterUrl,
            preview = franchise,
            isLoading = false,
            onSave = { orderIdx, uncertain ->
                showQuickProgressSheet = false
                vm.updateQuickProgress(orderIdx, uncertain)
            },
            onDismiss = { showQuickProgressSheet = false },
        )
    }

    PullToRefreshBox(
        isRefreshing = state.isSyncing,
        onRefresh = vm::refreshNow,
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 8.dp,
                bottom = 36.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = NotifilmColors.TextPrimary,
                    )
                }
                if (franchise != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = vm::refreshNow,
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
                        IconButton(onClick = { showDeleteDialog = true }) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Hapus",
                                tint = NotifilmColors.TextSecondary,
                            )
                        }
                    }
                }
            }
        }

        if (state.isLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        color = NotifilmColors.Primary,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        } else if (franchise == null) {
            item {
                NotifilmCard {
                    Text(
                        text = "Tontonan tidak ditemukan di koleksi.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = NotifilmColors.TextSecondary,
                    )
                }
            }
        } else {
            item {
                NotifilmPoster(
                    title = franchise.title,
                    posterUrl = franchise.backdropUrl ?: franchise.posterUrl,
                    cornerRadius = NotifilmRadius.Card,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.62f),
                )
            }

            item {
                val typeLabel = when (franchise.mediaType) {
                    MediaType.ANIME -> "Anime"
                    MediaType.MOVIE -> "Film"
                    MediaType.SERIES -> "Serial"
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                ) {
                    Text(
                        text = franchise.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = NotifilmColors.TextPrimary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "$typeLabel · urutan tonton",
                            style = MaterialTheme.typography.bodyMedium,
                            color = NotifilmColors.TextSecondary,
                        )
                        if (franchise.entries.size > 1) {
                            Text(
                                text = "Atur cepat",
                                style = MaterialTheme.typography.labelLarge,
                                color = NotifilmColors.Primary,
                                modifier = Modifier.clickable { showQuickProgressSheet = true },
                            )
                        }
                    }
                }
            }

            if (franchise.progressUncertain) {
                item {
                    NotifilmCard(
                        containerColor = NotifilmColors.PrimaryContainer,
                        contentPadding = 14.dp,
                        onClick = { showQuickProgressSheet = true },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Belum yakin terakhir nonton?",
                                style = MaterialTheme.typography.bodyMedium,
                                color = NotifilmColors.OnPrimaryContainer,
                            )
                            Text(
                                text = "Atur cepat",
                                style = MaterialTheme.typography.labelLarge,
                                color = NotifilmColors.Primary,
                            )
                        }
                    }
                }
            }

            items(
                items = franchise.entries.sortedBy { it.orderIndex },
                key = { it.id },
            ) { entry ->
                WatchOrderEntryRow(
                    entry = entry,
                    onToggleWatched = { vm.toggleEntryWatched(entry.id, entry.watched) },
                    onIncrementEpisode = { vm.incrementEpisode(entry.id, entry.watchedEpisodes) },
                )
            }

            item {
                Spacer(modifier = Modifier.height(4.dp))
                NotifilmCard(
                    onClick = { vm.setNotifyOnRelease(!franchise.notifyOnRelease) },
                    contentPadding = 16.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.detail_remind_on_release),
                            style = MaterialTheme.typography.titleSmall,
                            color = NotifilmColors.TextPrimary,
                        )
                        Checkbox(
                            checked = franchise.notifyOnRelease,
                            onCheckedChange = vm::setNotifyOnRelease,
                            colors = CheckboxDefaults.colors(
                                checkedColor = NotifilmColors.Primary,
                                uncheckedColor = NotifilmColors.TextSecondary,
                                checkmarkColor = NotifilmColors.OnPrimary,
                            ),
                        )
                    }
                }
            }

            if (franchise.sources.isNotEmpty()) {
                item {
                    val sourceNames = franchise.sources.joinToString(" · ") { it.displayName }
                    val updatedLabel = formatRelativeSyncTime(franchise.lastSyncedEpochMs)
                    Text(
                        text = "Sumber: $sourceNames · $updatedLabel",
                        style = MaterialTheme.typography.labelMedium,
                        color = NotifilmColors.TextMuted,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun WatchOrderEntryRow(
    entry: FranchiseEntry,
    onToggleWatched: () -> Unit,
    onIncrementEpisode: () -> Unit,
) {
    val isReleasedOrAiring = entry.releaseState == EntryReleaseState.RELEASED_COMPLETE ||
        entry.releaseState == EntryReleaseState.AIRING

    val (icon, iconTint, statusText, statusColor) = when {
        entry.watched -> Quadruple(
            Icons.Rounded.Check,
            NotifilmColors.TextSecondary,
            stringResource(R.string.status_watched),
            NotifilmColors.TextSecondary,
        )
        entry.releaseState == EntryReleaseState.RELEASED_COMPLETE -> {
            val yearSuffix = entry.releaseDate.year?.let { " · rilis $it" }.orEmpty()
            Quadruple(
                Icons.Rounded.PlayArrow,
                NotifilmColors.ReadyGreen,
                "${stringResource(R.string.status_not_watched)}$yearSuffix",
                NotifilmColors.ReadyGreen,
            )
        }
        entry.releaseState == EntryReleaseState.AIRING -> {
            val epInfo = when {
                entry.airedEpisodes != null && entry.totalEpisodes != null ->
                    "Sedang tayang · Ep ${entry.airedEpisodes}/${entry.totalEpisodes}"
                entry.airedEpisodes != null ->
                    "Sedang tayang · Ep ${entry.airedEpisodes}"
                else -> "Sedang tayang"
            }
            Quadruple(
                Icons.Rounded.PlayArrow,
                NotifilmColors.ReadyGreen,
                epInfo,
                NotifilmColors.ReadyGreen,
            )
        }
        entry.releaseState == EntryReleaseState.UPCOMING_DATED -> {
            val dateText = IndonesianDateFormatter.formatCompactDate(
                date = entry.releaseDate,
                alwaysIncludeYear = true,
            )
            Quadruple(
                Icons.Outlined.CalendarToday,
                NotifilmColors.UpcomingAmber,
                if (dateText != null) "Rilis $dateText" else "Tanggal menyusul",
                NotifilmColors.UpcomingAmber,
            )
        }
        entry.releaseState == EntryReleaseState.ANNOUNCED_TBA -> Quadruple(
            Icons.Outlined.Notifications,
            NotifilmColors.Primary,
            stringResource(R.string.status_announced),
            NotifilmColors.TextSecondary,
        )
        else -> Quadruple(
            Icons.Outlined.Notifications,
            NotifilmColors.TextMuted,
            stringResource(R.string.status_no_news),
            NotifilmColors.TextMuted,
        )
    }

    val showEpisodeIncrement = !entry.watched &&
        isReleasedOrAiring &&
        entry.kind != EntryKind.MOVIE &&
        ((entry.totalEpisodes ?: 0) > 1 || entry.releaseState == EntryReleaseState.AIRING)

    NotifilmCard(
        onClick = if (isReleasedOrAiring) onToggleWatched else null,
        contentPadding = 16.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = entry.shortLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = NotifilmColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = statusColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (showEpisodeIncrement) {
                val epLabel = if (entry.totalEpisodes != null && entry.totalEpisodes > 0) {
                    "Ep ${entry.watchedEpisodes}/${entry.totalEpisodes}"
                } else {
                    "Ep ${entry.watchedEpisodes}"
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(NotifilmColors.SurfaceElevated)
                        .clickable(onClick = onIncrementEpisode)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = "$epLabel  +1",
                        style = MaterialTheme.typography.labelMedium,
                        color = NotifilmColors.Primary,
                    )
                }
            } else if (!entry.watched && entry.releaseState == EntryReleaseState.UPCOMING_DATED) {
                val countdown = IndonesianDateFormatter.formatCountdownBadge(entry.releaseDate)
                if (!countdown.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    CountdownBadge(label = countdown)
                }
            }
        }
    }
}

private data class Quadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
)

private fun formatRelativeSyncTime(epochMs: Long): String {
    if (epochMs <= 0L) return "Offline"
    val diffMinutes = ((System.currentTimeMillis() - epochMs) / 60_000L).coerceAtLeast(0L)
    return when {
        diffMinutes < 2L -> "Diperbarui baru saja"
        diffMinutes < 60L -> "Diperbarui $diffMinutes mnt lalu"
        diffMinutes < 24L * 60L -> "Diperbarui ${diffMinutes / 60L} jam lalu"
        else -> "Diperbarui ${diffMinutes / (24L * 60L)} hari lalu"
    }
}
