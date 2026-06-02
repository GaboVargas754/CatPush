package com.catpush.game.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val CatPushColors = lightColorScheme(
    primary = Color(0xFF7E57C2),
    secondary = Color(0xFFFF7043),
    tertiary = Color(0xFF26A69A),
    background = Color(0xFFFFF3E0),
    surface = Color(0xFFFFFFFF),
    onPrimary = Color.White,
    onSecondary = Color.White,
)

@Composable
fun CatPushTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CatPushColors,
        typography = Typography(),
        content = content,
    )
}
