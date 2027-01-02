package com.notifilm.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.notifilm.app.R
import com.notifilm.app.domain.model.FranchiseBucket
import com.notifilm.app.ui.components.CompletedStatusLine
import com.notifilm.app.ui.components.NotifilmCard
import com.notifilm.app.ui.components.NotifilmChipRow
import com.notifilm.app.ui.components.NotifilmEmptyState
import com.notifilm.app.ui.components.NotifilmPoster
import com.notifilm.app.ui.components.ReadyStatusLine
import com.notifilm.app.ui.components.WaitingStatusLine
import com.notifilm.app.ui.theme.NotifilmColors
import com.notifilm.app.ui.theme.NotifilmRadius
import com.notifilm.app.ui.viewmodel.EvaluatedFranchise
import com.notifilm.app.ui.viewmodel.LibraryFilter
import com.notifilm.app.ui.viewmodel.LibraryViewModel
import com.notifilm.app.ui.viewmodel.rememberAppContainer
import com.notifilm.app.ui.viewmodel.viewModelFactory

@Composable
fun LibraryScreen(
    onOpenFranchise: (String) -> Unit,
    onOpenAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = rememberAppContainer()
    val vm: LibraryViewModel = viewModel(
        factory = viewModelFactory { LibraryViewModel(container.repository) },
    )
    val state by vm.uiState.collectAsStateWithLifecycle()
    var showSearchBar by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.library_title),
                style = MaterialTheme.typography.headlineLarge,
                color = NotifilmColors.TextPrimary,
            )

            if (state.totalCount > 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(NotifilmColors.Surface)
                            .clickable(onClick = vm::cycleSortMode)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Sort,
                                contentDescription = "Urutkan",
                                tint = NotifilmColors.TextSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = state.sortMode.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = NotifilmColors.TextSecondary,
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            showSearchBar = !showSearchBar
                            if (!showSearchBar) vm.updateSearchQuery("")
                        },
                    ) {
                        Icon(
                            imageVector = if (showSearchBar) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = "Cari koleksi",
                            tint = NotifilmColors.TextSecondary,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = showSearchBar) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, bottom = 12.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(NotifilmRadius.Medium))
                    .background(NotifilmColors.Surface)
                    .padding(horizontal = 14.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = NotifilmColors.TextMuted,
                    modifier = Modifier.size(20.dp),
                )
                BasicTextField(
                    value = state.searchQuery,
                    onValueChange = vm::updateSearchQuery,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = NotifilmColors.TextPrimary,
                    ),
                    cursorBrush = SolidColor(NotifilmColors.Primary),
                    decorationBox = { inner ->
                        if (state.searchQuery.isEmpty()) {
                            Text(
                                text = "Filter judul di koleksiku…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = NotifilmColors.TextMuted,
                            )
                        }
                        inner()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp),
                )
                if (state.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { vm.updateSearchQuery("") }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            tint = NotifilmColors.TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        NotifilmChipRow(
            items = LibraryFilter.entries,
            selectedItem = state.selectedFilter,
            labelOf = { filter ->
                val base = stringResource(filter.labelRes)
                val count = when (filter) {
                    LibraryFilter.ALL -> state.totalCount
                    LibraryFilter.READY -> state.readyCount
                    LibraryFilter.WAITING -> state.waitingCount
                    LibraryFilter.COMPLETED -> state.completedCount
                }
                if (state.totalCount > 0 && count > 0) "$base ($count)" else base
            },
            onSelect = vm::selectFilter,
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 18.dp,
                bottom = 104.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.items.isEmpty()) {
                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    NotifilmEmptyState(
                        icon = Icons.Outlined.Bookmarks,
                        title = when {
                            state.searchQuery.isNotBlank() -> "Judul tidak ditemukan"
                            state.selectedFilter == LibraryFilter.ALL -> "Koleksimu masih kosong"
                            state.selectedFilter == LibraryFilter.READY -> "Belum ada yang siap ditonton"
                            state.selectedFilter == LibraryFilter.WAITING -> "Belum ada yang ditunggu"
                            else -> "Belum ada yang tamat"
                        },
                        subtitle = if (state.searchQuery.isNotBlank()) {
                            "Coba kata kunci lain atau ubah filter di atas."
                        } else {
                            "Tambahkan film atau anime agar Notifilm memantau lanjutannya untukmu."
                        },
                        actionLabel = if (state.searchQuery.isBlank()) stringResource(R.string.add_title) else null,
                        onActionClick = if (state.searchQuery.isBlank()) onOpenAdd else null,
                    )
                }
            } else {
                items(
                    items = state.items,
                    key = { it.franchise.id },
                ) { item ->
                    LibraryItemCard(
                        item = item,
                        onClick = { onOpenFranchise(item.franchise.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryItemCard(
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
                posterUrl = item.franchise.posterUrl,
                cornerRadius = 12.dp,
                modifier = Modifier.size(width = 54.dp, height = 66.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = item.franchise.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = NotifilmColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                when (item.summary.bucket) {
                    FranchiseBucket.READY -> ReadyStatusLine(text = item.summary.libraryStatusText)
                    FranchiseBucket.WAITING -> WaitingStatusLine(text = item.summary.libraryStatusText)
                    FranchiseBucket.COMPLETED -> CompletedStatusLine(text = item.summary.libraryStatusText)
                }
            }
        }
    }
}
