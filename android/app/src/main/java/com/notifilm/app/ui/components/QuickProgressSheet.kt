package com.notifilm.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import com.notifilm.app.R
import com.notifilm.app.domain.model.EntryReleaseState
import com.notifilm.app.domain.model.FranchiseEntry
import com.notifilm.app.domain.model.TrackedFranchise
import com.notifilm.app.ui.theme.NotifilmColors
import com.notifilm.app.ui.theme.NotifilmRadius

/**
 * Screen 2 ("Terakhir nonton sampai mana?") implemented as a crisp ModalBottomSheet.
 * Supports:
 * - "Belum mulai (Ingin ditonton)" for new watchlist / upcoming titles
 * - Chronological Season & Canon Movie options
 * - Interactive "Saya lupa" memory-helper mode showing posters + release years + 1-line hints
 * - Multi-item batch progress label (e.g., "1 dari 3") for Onboarding
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickProgressSheet(
    titleFallback: String,
    posterFallback: String?,
    preview: TrackedFranchise?,
    isLoading: Boolean,
    stepLabel: String? = null,
    onRetry: (() -> Unit)? = null,
    onSave: (lastWatchedOrderIndex: Int?, progressUncertain: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val selectableEntries = remember(preview) {
        preview?.entries
            ?.sortedBy { it.orderIndex }
            ?.filter {
                it.releaseState == EntryReleaseState.RELEASED_COMPLETE ||
                    it.releaseState == EntryReleaseState.AIRING
            }
            .orEmpty()
    }

    // null means "Belum mulai (Ingin ditonton)"
    var selectedOrderIndex by remember(preview?.id) {
        val defaultIdx = preview?.entries
            ?.filter { it.watched }
            ?.maxOfOrNull { it.orderIndex }
        mutableStateOf(defaultIdx)
    }

    var forgotMode by remember(preview?.id) { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = NotifilmColors.Surface,
        contentColor = NotifilmColors.TextPrimary,
        shape = RoundedCornerShape(topStart = NotifilmRadius.Sheet, topEnd = NotifilmRadius.Sheet),
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Top visual banner
            Box(modifier = Modifier.fillMaxWidth()) {
                NotifilmPoster(
                    title = preview?.title ?: titleFallback,
                    posterUrl = preview?.backdropUrl ?: preview?.posterUrl ?: posterFallback,
                    cornerRadius = NotifilmRadius.Card,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.85f),
                )
                if (stepLabel != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .clip(CircleShape)
                            .background(NotifilmColors.Background.copy(alpha = 0.84f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = stepLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = NotifilmColors.TextPrimary,
                        )
                    }
                }
            }

            if (isLoading) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(
                        color = NotifilmColors.Primary,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        text = "Menyusun urutan tonton…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NotifilmColors.TextSecondary,
                    )
                }
            } else if (preview == null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Gagal memuat urutan tonton",
                        style = MaterialTheme.typography.titleMedium,
                        color = NotifilmColors.TextPrimary,
                    )
                    Text(
                        text = "Periksa koneksi internetmu lalu coba lagi.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = NotifilmColors.TextSecondary,
                    )
                    if (onRetry != null) {
                        NotifilmPrimaryButton(
                            text = "Coba lagi",
                            onClick = onRetry,
                        )
                    }
                    NotifilmSecondaryButton(
                        text = "Tutup",
                        onClick = onDismiss,
                    )
                }
            } else if (!forgotMode) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.progress_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = NotifilmColors.TextPrimary,
                    )
                    Text(
                        text = preview?.title ?: titleFallback,
                        style = MaterialTheme.typography.bodyMedium,
                        color = NotifilmColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Option 0: Not started yet (Watchlist / Upcoming)
                ProgressRadioRow(
                    label = stringResource(R.string.status_not_started),
                    trailingHint = if (selectableEntries.isEmpty()) "Belum rilis" else null,
                    selected = selectedOrderIndex == null,
                    onClick = { selectedOrderIndex = null },
                )

                // Released / Airing entries in chronological order
                selectableEntries.forEach { entry ->
                    val yearStr = entry.releaseDate.year?.toString()
                    val trailingHint = when {
                        entry.releaseState == EntryReleaseState.AIRING && yearStr != null -> "$yearStr · Tayang"
                        entry.releaseState == EntryReleaseState.AIRING -> "Tayang"
                        else -> yearStr
                    }
                    ProgressRadioRow(
                        label = entry.shortLabel,
                        trailingHint = trailingHint,
                        selected = selectedOrderIndex == entry.orderIndex,
                        onClick = { selectedOrderIndex = entry.orderIndex },
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                NotifilmPrimaryButton(
                    text = stringResource(R.string.action_save),
                    leadingIcon = Icons.Rounded.Check,
                    onClick = { onSave(selectedOrderIndex, false) },
                )

                if (selectableEntries.isNotEmpty()) {
                    NotifilmSecondaryButton(
                        text = stringResource(R.string.action_i_forgot),
                        onClick = { forgotMode = true },
                    )
                }
            } else {
                // Memory helper mode triggered by "Saya lupa"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Ingat poster yang ini?",
                        style = MaterialTheme.typography.titleLarge,
                        color = NotifilmColors.TextPrimary,
                    )
                    TextButton(onClick = { forgotMode = false }) {
                        Text(
                            text = "Kembali",
                            style = MaterialTheme.typography.labelLarge,
                            color = NotifilmColors.Primary,
                        )
                    }
                }

                Text(
                    text = "Ketuk bagian terakhir yang masih kamu ingat.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = NotifilmColors.TextSecondary,
                )

                selectableEntries.forEach { entry ->
                    MemoryCueEntryCard(
                        entry = entry,
                        onClick = { onSave(entry.orderIndex, false) },
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                NotifilmSecondaryButton(
                    text = "Simpan dulu, tentukan nanti",
                    onClick = { onSave(null, true) },
                )
            }
        }
    }
}

@Composable
private fun ProgressRadioRow(
    label: String,
    trailingHint: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(NotifilmRadius.Medium)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(NotifilmColors.SurfaceElevated)
            .then(
                if (selected) {
                    Modifier.border(1.5.dp, NotifilmColors.Primary.copy(alpha = 0.7f), shape)
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        // Custom clean radio dot matching Design Guideline
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .then(
                    if (selected) {
                        Modifier.border(2.dp, NotifilmColors.Primary, CircleShape)
                    } else {
                        Modifier.background(NotifilmColors.TextPrimary)
                    },
                ),
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(NotifilmColors.Primary),
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = NotifilmColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )

        if (!trailingHint.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = trailingHint,
                style = MaterialTheme.typography.bodySmall,
                color = NotifilmColors.TextSecondary,
            )
        }
    }
}

@Composable
private fun MemoryCueEntryCard(
    entry: FranchiseEntry,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(NotifilmRadius.Medium)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(NotifilmColors.SurfaceElevated)
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        NotifilmPoster(
            title = entry.title,
            posterUrl = entry.posterUrl,
            cornerRadius = 10.dp,
            modifier = Modifier.size(width = 48.dp, height = 64.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = entry.shortLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = NotifilmColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                entry.releaseDate.year?.let { year ->
                    Text(
                        text = "$year",
                        style = MaterialTheme.typography.labelMedium,
                        color = NotifilmColors.Primary,
                    )
                }
            }
            if (!entry.memoryHint.isNullOrBlank()) {
                Text(
                    text = entry.memoryHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = NotifilmColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = NotifilmColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
