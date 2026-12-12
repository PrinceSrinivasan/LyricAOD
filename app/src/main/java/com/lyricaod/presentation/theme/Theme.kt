package com.lyricaod.presentation.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val LyricAodDarkColorScheme = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF1E1E1E),
    onPrimaryContainer = Color(0xFFFFFFFF),
    secondary = Color(0xFF1DB954),
    onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFF12281A),
    onSecondaryContainer = Color(0xFF69F09C),
    tertiary = Color(0xFFB3B3B3),
    background = Color(0xFF070708),
    onBackground = Color(0xFFF5F5F5),
    surface = Color(0xFF0E0E11),
    onSurface = Color(0xFFF5F5F5),
    surfaceVariant = Color(0xFF17171B),
    onSurfaceVariant = Color(0xFFA0A0AA),
    outline = Color(0xFF2B2B32),
    outlineVariant = Color(0xFF1E1E24),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF1A0000)
)

private val DefaultTypography = Typography()

private val LyricAodTypography = Typography(
    displayLarge = DefaultTypography.displayLarge.copy(fontFamily = LyricFonts.GoogleSansFontFamily),
    displayMedium = DefaultTypography.displayMedium.copy(fontFamily = LyricFonts.GoogleSansFontFamily),
    displaySmall = DefaultTypography.displaySmall.copy(fontFamily = LyricFonts.GoogleSansFontFamily),
    headlineLarge = DefaultTypography.headlineLarge.copy(fontFamily = LyricFonts.GoogleSansFontFamily),
    headlineMedium = TextStyle(
        fontFamily = LyricFonts.GoogleSansFontFamily,
        fontSize = 26.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.5).sp
    ),
    headlineSmall = DefaultTypography.headlineSmall.copy(fontFamily = LyricFonts.GoogleSansFontFamily),
    titleLarge = TextStyle(
        fontFamily = LyricFonts.GoogleSansFontFamily,
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleMedium = TextStyle(
        fontFamily = LyricFonts.GoogleSansFontFamily,
        fontSize = 16.sp,
        fontWeight = FontWeight.Medium
    ),
    titleSmall = DefaultTypography.titleSmall.copy(fontFamily = LyricFonts.GoogleSansFontFamily),
    bodyLarge = DefaultTypography.bodyLarge.copy(fontFamily = LyricFonts.GoogleSansFontFamily),
    bodyMedium = TextStyle(
        fontFamily = LyricFonts.GoogleSansFontFamily,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = LyricFonts.GoogleSansFontFamily,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = DefaultTypography.labelLarge.copy(fontFamily = LyricFonts.GoogleSansFontFamily),
    labelMedium = DefaultTypography.labelMedium.copy(fontFamily = LyricFonts.GoogleSansFontFamily),
    labelSmall = DefaultTypography.labelSmall.copy(fontFamily = LyricFonts.GoogleSansFontFamily)
)

@Composable
fun LyricAodTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LyricAodDarkColorScheme,
        typography = LyricAodTypography,
        content = content
    )
}
