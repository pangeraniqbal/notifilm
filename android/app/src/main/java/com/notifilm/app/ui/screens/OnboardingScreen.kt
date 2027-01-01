package com.notifilm.app.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.notifilm.app.R
import com.notifilm.app.domain.model.MediaCandidate
import com.notifilm.app.domain.model.MediaType
import com.notifilm.app.ui.components.NotifilmEmptyState
import com.notifilm.app.ui.components.NotifilmFilterChip
import com.notifilm.app.ui.components.NotifilmPoster
import com.notifilm.app.ui.components.NotifilmPrimaryButton
import com.notifilm.app.ui.components.NotifilmSecondaryButton
import com.notifilm.app.ui.components.QuickProgressSheet
import com.notifilm.app.ui.theme.NotifilmColors
import com.notifilm.app.ui.theme.NotifilmRadius
import com.notifilm.app.ui.viewmodel.OnboardingViewModel
import com.notifilm.app.ui.viewmodel.rememberAppContainer
import com.notifilm.app.ui.viewmodel.viewModelFactory

private val QuickYearChips = listOf(2025, 2024, 2023)
private val QuickGenreChips = listOf("Aksi", "Fantasi", "Isekai", "Romansa", "Sci-Fi")

@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = rememberAppContainer()
    val vm: OnboardingViewModel = viewModel(
        factory = viewModelFactory {
            OnboardingViewModel(
                repository = container.repository,
                preferencesRepository = container.preferencesRepository,
            )
        },
    )
    val state by vm.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state.finished) {
        if (state.finished) {
            onFinished()
        }
    }

    val activeCandidate = state.activeQueueCandidate
    if (activeCandidate != null) {
        QuickProgressSheet(
            titleFallback = activeCandidate.title,
            posterFallback = activeCandidate.posterUrl,
            preview = state.activePreview,
            isLoading = state.isLoadingPreview,
            stepLabel = state.stepLabel,
            onSave = { orderIdx, uncertain ->
                vm.saveCurrentAndAdvance(orderIdx, uncertain)
            },
            onDismiss = { vm.dismissCurrentPreview() },
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 12.dp, top = 8.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = vm::skipOnboarding) {
                Text(
                    text = stringResource(R.string.action_skip),
                    style = MaterialTheme.typography.labelLarge,
                    color = NotifilmColors.TextSecondary,
                )
            }
        }

        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.onboarding_title),
                style = MaterialTheme.typography.headlineLarge,
                color = NotifilmColors.TextPrimary,
            )
            Text(
                text = stringResource(R.string.onboarding_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = NotifilmColors.TextSecondary,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                NotifilmFilterChip(
                    label = "Anime",
                    selected = state.activeMediaType == MediaType.ANIME,
                    onClick = { vm.selectMediaType(MediaType.ANIME) },
                )
            }
            item {
                NotifilmFilterChip(
                    label = "Film",
                    selected = state.activeMediaType == MediaType.MOVIE,
                    onClick = { vm.selectMediaType(MediaType.MOVIE) },
                )
            }
            item {
                NotifilmFilterChip(
                    label = "Serial",
                    selected = state.activeMediaType == MediaType.SERIES,
                    onClick = { vm.selectMediaType(MediaType.SERIES) },
                )
            }
            QuickYearChips.forEach { year ->
                item {
                    NotifilmFilterChip(
                        label = year.toString(),
                        selected = state.selectedYear == year,
                        onClick = { vm.toggleYear(year) },
                    )
                }
            }
            QuickGenreChips.forEach { genre ->
                item {
                    NotifilmFilterChip(
                        label = genre,
                        selected = state.selectedGenre == genre,
                        onClick = { vm.toggleGenre(genre) },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when {
                state.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            color = NotifilmColors.Primary,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }
                state.hasError -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        NotifilmEmptyState(
                            icon = Icons.Outlined.CloudOff,
                            title = "Gagal memuat poster",
                            subtitle = "Periksa koneksi internetmu, atau lewati dulu dan tambah nanti.",
                            actionLabel = "Coba lagi",
                            onActionClick = vm::retry,
                        )
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 20.dp,
                            end = 20.dp,
                            bottom = 16.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(
                            items = state.catalog,
                            key = { it.canonicalId },
                        ) { candidate ->
                            val isSelected = state.selectedById.containsKey(candidate.canonicalId)
                            VisualPosterGridTile(
                                candidate = candidate,
                                isSelected = isSelected,
                                onClick = { vm.toggleSelection(candidate) },
                            )
                        }

                        if (state.activeMediaType == MediaType.ANIME && state.catalog.isNotEmpty()) {
                            item(span = { GridItemSpan(3) }) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                ) {
                                    NotifilmSecondaryButton(
                                        text = if (state.isLoadingMore) "Memuat…" else "Tampilkan lainnya",
                                        enabled = !state.isLoadingMore,
                                        onClick = vm::loadMore,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom primary CTA matching Design Guideline: "Lanjut · 3 dipilih"
        val selectedCount = state.selectedById.size
        val buttonLabel = if (selectedCount > 0) {
            "Lanjut · $selectedCount dipilih"
        } else {
            "Lewati ke Beranda"
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            NotifilmPrimaryButton(
                text = buttonLabel,
                onClick = vm::startProgressFlow,
            )
        }
    }
}

@Composable
fun VisualPosterGridTile(
    candidate: MediaCandidate,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        NotifilmPoster(
            title = candidate.title,
            posterUrl = candidate.posterUrl,
            cornerRadius = NotifilmRadius.Poster,
            isSelected = isSelected,
            showSelectionBadge = true,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f),
        )
        Text(
            text = if (isSelected) "✓ ${candidate.title}" else candidate.title,
            style = MaterialTheme.typography.bodySmall,
            color = if (isSelected) NotifilmColors.Primary else NotifilmColors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
