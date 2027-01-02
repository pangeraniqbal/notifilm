package com.notifilm.app.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.notifilm.app.R
import com.notifilm.app.domain.logic.SmartQueryEngine
import com.notifilm.app.domain.model.MediaCandidate
import com.notifilm.app.domain.model.MediaType
import com.notifilm.app.ui.components.NotifilmCard
import com.notifilm.app.ui.components.NotifilmEmptyState
import com.notifilm.app.ui.components.NotifilmFilterChip
import com.notifilm.app.ui.components.NotifilmPoster
import com.notifilm.app.ui.components.NotifilmPrimaryButton
import com.notifilm.app.ui.components.NotifilmSecondaryButton
import com.notifilm.app.ui.components.QuickProgressSheet
import com.notifilm.app.ui.components.ShimmerCandidateCard
import com.notifilm.app.ui.components.ShimmerPosterGrid
import com.notifilm.app.ui.theme.NotifilmColors
import com.notifilm.app.ui.theme.NotifilmRadius
import com.notifilm.app.ui.viewmodel.AddMediaViewModel
import com.notifilm.app.ui.viewmodel.rememberAppContainer
import com.notifilm.app.ui.viewmodel.viewModelFactory

private val StoryGenres = listOf(
    "Sekolah", "Fantasi", "Isekai", "Aksi",
    "Sci-Fi", "Romansa", "Misteri", "Horor", "Komedi", "Petualangan",
)
private val ClueYears: List<Int?> = listOf(null, 2027, 2026, 2025, 2024, 2023, 2022, 2021, 2020, 2019, 2018, 2017, 2016, 2015)

@Composable
fun AddMediaScreen(
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = rememberAppContainer()
    val vm: AddMediaViewModel = viewModel(
        factory = viewModelFactory { AddMediaViewModel(container.repository) },
    )
    val state by vm.uiState.collectAsStateWithLifecycle()
    val keyboardController = LocalSoftwareKeyboardController.current

    BackHandler(enabled = state.showCluePosters) {
        vm.backToClueForm()
    }

    val activeCandidate = state.previewCandidate
    if (activeCandidate != null) {
        QuickProgressSheet(
            titleFallback = activeCandidate.title,
            posterFallback = activeCandidate.posterUrl,
            preview = state.previewFranchise,
            isLoading = state.isLoadingPreview,
            onRetry = vm::retryPreview,
            onSave = { orderIdx, uncertain ->
                vm.saveCandidatePreview(orderIdx, uncertain) { savedTitle ->
                    onShowMessage("$savedTitle ditambahkan ke koleksiku")
                }
            },
            onDismiss = vm::dismissPreview,
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        if (state.showCluePosters) vm.backToClueForm() else onBack()
                    },
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = NotifilmColors.TextPrimary,
                    )
                }
                Text(
                    text = if (state.showCluePosters) "Pilih posternya" else stringResource(R.string.add_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = NotifilmColors.TextPrimary,
                )
            }
            if (state.showCluePosters) {
                TextButton(onClick = vm::backToClueForm) {
                    Text(
                        text = "Ubah",
                        style = MaterialTheme.typography.labelLarge,
                        color = NotifilmColors.Primary,
                    )
                }
            }
        }

        if (state.showCluePosters) {
            when {
                state.isLoadingClues -> {
                    ShimmerPosterGrid(
                        count = 9,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                state.clueResults.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        NotifilmEmptyState(
                            icon = Icons.Outlined.SearchOff,
                            title = "Belum ada poster yang cocok",
                            subtitle = "Coba ubah tahun ke 'Semua' atau pilih jenis cerita lain.",
                            actionLabel = "Ubah petunjuk",
                            onActionClick = vm::backToClueForm,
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
                            top = 8.dp,
                            bottom = 28.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(
                            items = state.clueResults,
                            key = { it.canonicalId },
                        ) { candidate ->
                            val isSaved = state.trackedIds.contains(candidate.canonicalId)
                            VisualPosterGridTile(
                                candidate = candidate,
                                isSelected = isSaved,
                                onClick = { vm.openCandidatePreview(candidate) },
                            )
                        }

                        if (state.clueMediaType == MediaType.ANIME) {
                            item(span = { GridItemSpan(3) }) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp),
                                ) {
                                    NotifilmSecondaryButton(
                                        text = if (state.isLoadingMoreClues) "Memuat…" else "Tampilkan lainnya",
                                        enabled = !state.isLoadingMoreClues,
                                        onClick = vm::loadMoreCluePosters,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Smart Search Input
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .height(54.dp)
                            .clip(RoundedCornerShape(NotifilmRadius.Medium))
                            .background(NotifilmColors.Surface)
                            .padding(horizontal = 16.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = NotifilmColors.TextSecondary,
                        )
                        BasicTextField(
                            value = state.query,
                            onValueChange = vm::updateQuery,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = NotifilmColors.TextPrimary,
                            ),
                            cursorBrush = SolidColor(NotifilmColors.Primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    keyboardController?.hide()
                                    vm.submitQueryImmediate()
                                },
                            ),
                            decorationBox = { innerTextField ->
                                if (state.query.isEmpty()) {
                                    Text(
                                        text = "Cari judul atau singkatan (mis. jjk, dune)…",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = NotifilmColors.TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                innerTextField()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 12.dp),
                        )
                        if (state.isEnriching && state.query.trim().length >= 2) {
                            CircularProgressIndicator(
                                color = NotifilmColors.Primary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                        } else if (state.query.isNotEmpty()) {
                            IconButton(onClick = { vm.updateQuery("") }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = null,
                                    tint = NotifilmColors.TextSecondary,
                                )
                            }
                        }
                    }
                }

                // Instant 0ms predictive suggestions while typing (even from 1 character!)
                if (state.query.isNotBlank() && state.instantPredictions.isNotEmpty()) {
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(state.instantPredictions) { suggestion ->
                                PredictionPill(
                                    text = suggestion,
                                    onClick = {
                                        keyboardController?.hide()
                                        vm.applySuggestion(suggestion)
                                    },
                                )
                            }
                        }
                    }
                }

                // Typo / abbreviation correction hint pill
                val corrected = state.correctedSuggestion
                if (state.query.trim().length >= 2 &&
                    !corrected.isNullOrBlank() &&
                    !corrected.equals(state.query.trim(), ignoreCase = true)
                ) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .padding(horizontal = 20.dp)
                                .clip(CircleShape)
                                .background(NotifilmColors.PrimaryContainer)
                                .clickable {
                                    keyboardController?.hide()
                                    vm.applySuggestion(corrected)
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = NotifilmColors.Primary,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "Maksudmu: $corrected?",
                                style = MaterialTheme.typography.labelLarge,
                                color = NotifilmColors.OnPrimaryContainer,
                            )
                        }
                    }
                }

                if (state.query.trim().length >= 2) {
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            item {
                                NotifilmFilterChip(
                                    label = "Semua",
                                    selected = state.searchFilter == null,
                                    onClick = { vm.selectSearchFilter(null) },
                                )
                            }
                            item {
                                NotifilmFilterChip(
                                    label = "Anime",
                                    selected = state.searchFilter == MediaType.ANIME,
                                    onClick = { vm.selectSearchFilter(MediaType.ANIME) },
                                )
                            }
                            item {
                                NotifilmFilterChip(
                                    label = "Film",
                                    selected = state.searchFilter == MediaType.MOVIE,
                                    onClick = { vm.selectSearchFilter(MediaType.MOVIE) },
                                )
                            }
                            item {
                                NotifilmFilterChip(
                                    label = "Serial",
                                    selected = state.searchFilter == MediaType.SERIES,
                                    onClick = { vm.selectSearchFilter(MediaType.SERIES) },
                                )
                            }
                        }
                    }

                    if (state.isSearching && state.searchResults.isEmpty()) {
                        items(4) {
                            ShimmerCandidateCard(modifier = Modifier.padding(horizontal = 20.dp))
                        }
                    } else if (!state.isSearching && state.hasSearched && state.searchResults.isEmpty()) {
                        item {
                            NotifilmEmptyState(
                                icon = Icons.Outlined.SearchOff,
                                title = "Judul tidak ditemukan",
                                subtitle = "Coba ejaan lain, sebagian kata saja, atau periksa koneksi internetmu.",
                                actionLabel = "Coba lagi",
                                onActionClick = vm::submitQueryImmediate,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }
                    } else {
                        items(
                            items = state.searchResults,
                            key = { it.canonicalId },
                        ) { candidate ->
                            val isSaved = state.trackedIds.contains(candidate.canonicalId)
                            SearchCandidateCard(
                                candidate = candidate,
                                isSaved = isSaved,
                                onAddClick = {
                                    keyboardController?.hide()
                                    vm.openCandidatePreview(candidate)
                                },
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }
                    }
                } else if (state.query.isEmpty()) {
                    // Quick recent searches or trending chips for instant 1-tap search
                    val quickChips = state.recentSearches.ifEmpty { SmartQueryEngine.trendingQuickChips }
                    val isRecent = state.recentSearches.isNotEmpty()
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = if (isRecent) "Terakhir dicari" else "Pencarian cepat",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = NotifilmColors.TextSecondary,
                                )
                                if (isRecent) {
                                    Text(
                                        text = "Hapus",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = NotifilmColors.TextMuted,
                                        modifier = Modifier.clickable(onClick = vm::clearRecentSearches),
                                    )
                                }
                            }
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(quickChips) { chipText ->
                                    QuickSearchSuggestionChip(
                                        text = chipText,
                                        isHistory = isRecent,
                                        onClick = {
                                            keyboardController?.hide()
                                            vm.applySuggestion(chipText)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // "Lupa judulnya?" clue selector matching Design Guideline 6
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.forgot_title_header),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = NotifilmColors.TextPrimary,
                                )
                                Text(
                                    text = stringResource(R.string.forgot_title_subtitle),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = NotifilmColors.TextSecondary,
                                )
                            }

                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                item {
                                    NotifilmFilterChip(
                                        label = "Anime",
                                        selected = state.clueMediaType == MediaType.ANIME,
                                        onClick = { vm.selectClueMediaType(MediaType.ANIME) },
                                    )
                                }
                                item {
                                    NotifilmFilterChip(
                                        label = "Film",
                                        selected = state.clueMediaType == MediaType.MOVIE,
                                        onClick = { vm.selectClueMediaType(MediaType.MOVIE) },
                                    )
                                }
                                item {
                                    NotifilmFilterChip(
                                        label = "Serial",
                                        selected = state.clueMediaType == MediaType.SERIES,
                                        onClick = { vm.selectClueMediaType(MediaType.SERIES) },
                                    )
                                }
                            }

                            Text(
                                text = stringResource(R.string.forgot_genre_label),
                                style = MaterialTheme.typography.titleSmall,
                                color = NotifilmColors.TextPrimary,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )

                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(StoryGenres) { genre ->
                                    NotifilmFilterChip(
                                        label = genre,
                                        selected = genre == state.clueGenre,
                                        onClick = { vm.selectClueGenre(genre) },
                                    )
                                }
                            }

                            Text(
                                text = stringResource(R.string.forgot_year_label),
                                style = MaterialTheme.typography.titleSmall,
                                color = NotifilmColors.TextPrimary,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )

                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(ClueYears) { year ->
                                    NotifilmFilterChip(
                                        label = year?.toString() ?: "Semua",
                                        selected = year == state.clueYear,
                                        onClick = { vm.selectClueYear(year) },
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            NotifilmPrimaryButton(
                                text = stringResource(R.string.action_show_posters),
                                leadingIcon = Icons.Rounded.Search,
                                onClick = vm::showPostersFromClues,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PredictionPill(
    text: String,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(CircleShape)
            .background(NotifilmColors.SurfaceElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = NotifilmColors.TextPrimary,
            maxLines = 1,
        )
        Icon(
            imageVector = Icons.Rounded.NorthWest,
            contentDescription = null,
            tint = NotifilmColors.Primary,
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
private fun QuickSearchSuggestionChip(
    text: String,
    isHistory: Boolean,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(CircleShape)
            .background(NotifilmColors.Surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        if (isHistory) {
            Icon(
                imageVector = Icons.Outlined.History,
                contentDescription = null,
                tint = NotifilmColors.TextMuted,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = NotifilmColors.TextPrimary,
            maxLines = 1,
        )
    }
}

@Composable
private fun SearchCandidateCard(
    candidate: MediaCandidate,
    isSaved: Boolean,
    onAddClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NotifilmCard(
        modifier = modifier,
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
                modifier = Modifier.size(width = 54.dp, height = 68.dp),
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
                    text = candidate.subtitleHint.ifBlank { candidate.mediaType.name },
                    style = MaterialTheme.typography.bodyMedium,
                    color = NotifilmColors.TextSecondary,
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
                    .background(
                        if (isSaved) NotifilmColors.ReadyGreenContainer else NotifilmColors.Primary,
                    )
                    .clickable(onClick = onAddClick),
            ) {
                Icon(
                    imageVector = if (isSaved) Icons.Rounded.Check else Icons.Rounded.Add,
                    contentDescription = null,
                    tint = if (isSaved) NotifilmColors.ReadyGreen else NotifilmColors.OnPrimary,
                    modifier = Modifier.size(21.dp),
                )
            }
        }
    }
}
