package com.notifilm.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

object NotifilmRadius {
    val Small = 12.dp
    val Poster = 14.dp
    val Medium = 18.dp
    val Card = 20.dp
    val HeroCard = 24.dp
    val Sheet = 28.dp
    val Pill = 100.dp
}

val NotifilmShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(NotifilmRadius.Small),
    medium = RoundedCornerShape(NotifilmRadius.Medium),
    large = RoundedCornerShape(NotifilmRadius.Card),
    extraLarge = RoundedCornerShape(NotifilmRadius.Sheet),
)
