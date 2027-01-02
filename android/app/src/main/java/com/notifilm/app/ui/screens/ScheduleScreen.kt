package com.notifilm.app.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.notifilm.app.R
import com.notifilm.app.domain.model.MediaCandidate
import com.notifilm.app.ui.components.NotifilmCard
import com.notifilm.app.ui.components.NotifilmEmptyState
import com.notifilm.app.ui.components.NotifilmFilterChip
import com.notifilm.app.ui.components.NotifilmPoster
import com.notifilm.app.ui.components.QuickProgressSheet
import com.notifilm.app.ui.components.ShimmerCandidateCard
import com.notifilm.app.ui.theme.NotifilmColors
import com.notifilm.app.ui.viewmodel.ScheduleTab
import com.notifilm.app.ui.viewmodel.ScheduleViewModel
import com.notifilm.app.ui.viewmodel.rememberAppContainer
import com.notifilm.app.ui.viewmodel.viewModelFactory

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(
    onOpenFranchise: (String) -> Unit,
    onOpenAdd: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = rememberAppContainer()
    val vm: ScheduleViewModel = viewModel(
        factory = viewModelFactory { ScheduleViewModel(container.repository) },
    )
    val state by vm.uiState.collectAsStateWithLifecycle()

    val activeCandidate = state.previewCandidate
    if (activeCandidate != null) {
        QuickProgressSheet(
            titleFallback = activeCandidate.title,
            posterFallback = activeCandidate.posterUrl,
            preview = state.previewFranchise,
            isLoading = state.isLoadingPreview,
            onRetry = vm::retryPreview,
            onSave = vm::saveCandidatePreview,
            onDismiss = vm::dismissPreview,
        )
    }

    val isRefreshing = if (state.activeTab == ScheduleTab.MY_COLLECTION) {
        state.isRefreshingCollection
    } else {
        state.isLoadingPopular && state.popularUpcoming.isNotEmpty()
    }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { vm.refreshActiveTab(onShowMessage) },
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
                bottom = 40.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.schedule_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = NotifilmColors.TextPrimary,
                )
            }
        }

        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(bottom = 4.dp),
            ) {
                NotifilmFilterChip(
                    label = "Koleksiku",
                    selected = state.activeTab == ScheduleTab.MY_COLLECTION,
                    onClick = { vm.selectTab(ScheduleTab.MY_COLLECTION) },
                )
                NotifilmFilterChip(
                    label = "Populer mendatang",
                    selected = state.activeTab == ScheduleTab.POPULAR_UPCOMING,
                    onClick = { vm.selectTab(ScheduleTab.POPULAR_UPCOMING) },
                )
            }
        }

        if (state.activeTab == ScheduleTab.MY_COLLECTION) {
            if (state.monthGroups.isEmpty() && state.undatedItems.isEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    NotifilmEmptyState(
                        icon = Icons.Outlined.CalendarMonth,
                        title = "Belum ada jadwal rilis",
                        subtitle = "Tanggal rilis lanjutan dari koleksimu akan tersusun rapi per bulan di sini.",
                        actionLabel = stringResource(R.string.add_title),
                        onActionClick = onOpenAdd,
                    )
                }
            } else {
                state.monthGroups.forEach { group ->
                    item(key = "header_${group.header}") {
                        Text(
                            text = group.header,
                            style = MaterialTheme.typography.titleMedium,
                            color = NotifilmColors.TextPrimary,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    items(
                        items = group.items,
                        key = { "dated_${group.header}_${it.franchiseId}" },
                    ) { item ->
                        ScheduleEntryCard(
                            title = item.title,
                            posterUrl = item.posterUrl,
                            subtitle = item.subtitle,
                            isDated = true,
                            onClick = { onOpenFranchise(item.franchiseId) },
                        )
                    }
                }

                if (state.undatedItems.isNotEmpty()) {
                    item(key = "header_undated") {
                        Text(
                            text = stringResource(R.string.section_no_date),
                            style = MaterialTheme.typography.titleMedium,
                            color = NotifilmColors.TextPrimary,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    items(
                        items = state.undatedItems,
                        key = { "undated_${it.franchiseId}" },
                    ) { item ->
                        ScheduleEntryCard(
                            title = item.title,
                            posterUrl = item.posterUrl,
                            subtitle = item.subtitle,
                            isDated = false,
                            onClick = { onOpenFranchise(item.franchiseId) },
                        )
                    }
                }
            }
        } else {
            if (state.isLoadingPopular) {
                items(5) {
                    ShimmerCandidateCard()
                }
            } else if (state.popularUpcoming.isEmpty()) {
                item {
                    NotifilmEmptyState(
                        icon = Icons.Outlined.CalendarMonth,
                        title = "Belum bisa memuat rilis populer",
                        subtitle = "Periksa koneksi internet lalu coba muat ulang.",
                        actionLabel = "Coba lagi",
                        onActionClick = vm::refreshPopularUpcoming,
                    )
                }
            } else {
                items(
                    items = state.popularUpcoming,
                    key = { "pop_${it.canonicalId}" },
                ) { candidate ->
                    val isTracked = state.trackedIds.contains(candidate.canonicalId)
                    PopularUpcomingCandidateCard(
                        candidate = candidate,
                        isTracked = isTracked,
                        onAddClick = {
                            if (isTracked) {
                                onOpenFranchise(candidate.canonicalId)
                            } else {
                                vm.openCandidatePreview(candidate)
                            }
                        },
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun ScheduleEntryCard(
    title: String,
    posterUrl: String?,
    subtitle: String,
    isDated: Boolean,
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
                title = title,
                posterUrl = posterUrl,
                cornerRadius = 12.dp,
                modifier = Modifier.size(width = 54.dp, height = 66.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = NotifilmColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isDated) NotifilmColors.UpcomingAmber else NotifilmColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PopularUpcomingCandidateCard(
    candidate: MediaCandidate,
    isTracked: Boolean,
    onAddClick: () -> Unit,
) {
    NotifilmCard(
        onClick = onAddClick,
        contentPadding = 14.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NotifilmPoster(
                title = candidate.title,
                posterUrl = candidate.posterUrl,
                cornerRadius = 12.dp,
                modifier = Modifier.size(width = 54.dp, height = 66.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = candidate.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = NotifilmColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = candidate.subtitleHint.ifBlank { "Segera hadir" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = NotifilmColors.UpcomingAmber,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(
                        if (isTracked) NotifilmColors.ReadyGreenContainer else NotifilmColors.Primary,
                    )
                    .clickable(onClick = onAddClick),
            ) {
                Icon(
                    imageVector = if (isTracked) Icons.Rounded.Check else Icons.Rounded.Add,
                    contentDescription = null,
                    tint = if (isTracked) NotifilmColors.ReadyGreen else NotifilmColors.OnPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
