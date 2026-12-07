package com.moneytracker.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle

@Immutable
data class FinanceColors(
    val positive: Color,
    val positiveContainer: Color,
    val negative: Color,
    val negativeContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val cardSurface: Color,
    val trackBg: Color,
)

private val LightFinanceColors = FinanceColors(
    positive = Color(0xFF0E8A4E),
    positiveContainer = Color(0xFFE3F7EC),
    negative = Color(0xFFD12F2F),
    negativeContainer = Color(0xFFFDEAEA),
    warning = Color(0xFFB45309),
    warningContainer = Color(0xFFFEF3C7),
    cardSurface = Color(0xFFF6F8FA),
    trackBg = Color(0xFFE2E8F0),
)

private val DarkFinanceColors = FinanceColors(
    positive = Color(0xFF4ADE80),
    positiveContainer = Color(0xFF132F22),
    negative = Color(0xFFF87171),
    negativeContainer = Color(0xFF3A1618),
    warning = Color(0xFFFBBF24),
    warningContainer = Color(0xFF33260E),
    cardSurface = Color(0xFF1A1F26),
    trackBg = Color(0xFF2B323C),
)

val LocalFinanceColors = staticCompositionLocalOf { LightFinanceColors }

/** Applies tabular numerals so ₹ columns and balances align vertically. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

private val LightScheme = lightColorScheme(
    primary = Color(0xFF0E8A4E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6F5E3),
    secondary = Color(0xFF1E40AF),
    background = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFF1F5F9),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF4ADE80),
    onPrimary = Color(0xFF052E16),
    primaryContainer = Color(0xFF14532D),
    secondary = Color(0xFF93C5FD),
    background = Color(0xFF0E1116),
    surface = Color(0xFF0E1116),
    surfaceVariant = Color(0xFF1A1F26),
)

@Composable
fun MoneyTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val scheme = if (dark) DarkScheme else LightScheme
    val finance = if (dark) DarkFinanceColors else LightFinanceColors
    CompositionLocalProvider(LocalFinanceColors provides finance) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
