package com.notifilm.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.notifilm.app.ui.theme.NotifilmColors
import com.notifilm.app.ui.theme.NotifilmRadius

/**
 * Deterministic poster accent color so missing/loading posters always look harmonious
 * and match the geometric circle motif in the Notifilm Design Guideline.
 * Masks the sign bit to guarantee a non-negative index even for Int.MIN_VALUE hash codes.
 */
fun fallbackPosterColor(seed: String): Color {
    val palette = NotifilmColors.PosterFallbackPalette
    val index = (seed.hashCode() and 0x7FFFFFFF) % palette.size
    return palette[index]
}

@Composable
fun PosterPlaceholderArt(
    seed: String,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = NotifilmRadius.Poster,
) {
    val baseColor = remember(seed) { fallbackPosterColor(seed) }
    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .clip(shape)
            .background(baseColor),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val circleRadius = size.minDimension * 0.42f
            drawCircle(
                color = Color.White.copy(alpha = 0.18f),
                radius = circleRadius,
                center = Offset(
                    x = size.width * 0.80f,
                    y = size.height * 0.42f,
                ),
            )
        }
    }
}

@Composable
fun NotifilmPoster(
    title: String,
    posterUrl: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = NotifilmRadius.Poster,
    isSelected: Boolean = false,
    showSelectionBadge: Boolean = false,
) {
    val shape = RoundedCornerShape(cornerRadius)
    var imageLoaded by remember(posterUrl) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .clip(shape)
            .then(
                if (isSelected) {
                    Modifier.border(
                        width = 2.5.dp,
                        color = NotifilmColors.Primary,
                        shape = shape,
                    )
                } else {
                    Modifier
                },
            ),
    ) {
        if (!imageLoaded) {
            PosterPlaceholderArt(
                seed = title,
                cornerRadius = cornerRadius,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (!posterUrl.isNullOrBlank()) {
            AsyncImage(
                model = posterUrl,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                onSuccess = { imageLoaded = true },
                onError = { imageLoaded = false },
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (isSelected && showSelectionBadge) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(NotifilmColors.Primary),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = NotifilmColors.OnPrimary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
