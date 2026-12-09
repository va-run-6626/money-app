package com.moneytracker.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import com.moneytracker.ui.design.InstrumentSans
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyPalette
import com.moneytracker.ui.design.MoneyType

/**
 * Dark only, and that is a decision rather than an omission: the whole design is drawn on one
 * near-black page, and the ink levels, hairlines and the single gold accent are tuned for it.
 * A light mode would need a second set of nine colours and a second set of judgements.
 *
 * The palette and the type scale live in [com.moneytracker.ui.design]; this file wires them
 * into Compose and keeps Material 3 fed, because M3 is a dependency here, not a look.
 */

private val Palette = MoneyPalette()

/**
 * Carried over from the first build so the screens written before the redesign still compile.
 * New screens read [LocalMoney] instead.
 */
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

private val Finance = FinanceColors(
    positive = Palette.good,
    positiveContainer = Palette.good.copy(alpha = 0.12f),
    negative = Palette.owed,
    negativeContainer = Palette.owed.copy(alpha = 0.12f),
    warning = Palette.accent,
    warningContainer = Palette.accent.copy(alpha = 0.12f),
    cardSurface = Color(0xFF141417),
    trackBg = Palette.trackBase,
)

val LocalFinanceColors = staticCompositionLocalOf { Finance }

/** Applies tabular numerals so ₹ columns and balances align vertically. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

private val Scheme = darkColorScheme(
    primary = Palette.accent,
    onPrimary = Palette.page,
    primaryContainer = Palette.accent.copy(alpha = 0.14f),
    onPrimaryContainer = Palette.accent,
    secondary = Palette.muted,
    onSecondary = Palette.page,
    background = Palette.page,
    onBackground = Palette.ink,
    surface = Palette.page,
    onSurface = Palette.ink,
    surfaceVariant = Color(0xFF16161A),
    onSurfaceVariant = Palette.muted,
    outline = Palette.dim,
    outlineVariant = Palette.hairline,
    error = Palette.owed,
    onError = Palette.page,
)

/**
 * M3's own scale, pointed at our two faces. The screens that have been rebuilt read the styles
 * from [LocalMoneyType]; this keeps the ones that have not from rendering in Roboto.
 */
private val Material = MoneyType().let { money ->
    Typography(
        displayLarge = money.hero,
        displayMedium = money.figure,
        displaySmall = money.question,
        headlineMedium = money.question,
        headlineSmall = money.sectionQuestion,
        titleLarge = money.title,
        titleMedium = money.title.copy(fontSize = money.row.fontSize),
        bodyLarge = money.row,
        bodyMedium = money.secondary,
        bodySmall = money.footnote,
        labelLarge = money.button,
        labelMedium = money.footnote,
        labelSmall = money.caption,
    )
}

@Composable
fun MoneyTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalMoney provides Palette,
        LocalMoneyType provides MoneyType(),
        LocalFinanceColors provides Finance,
    ) {
        MaterialTheme(
            colorScheme = Scheme,
            typography = Material,
            content = content,
        )
    }
}
