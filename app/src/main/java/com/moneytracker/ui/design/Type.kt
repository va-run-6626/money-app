package com.moneytracker.ui.design

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.moneytracker.R

/**
 * Instrument Sans ships as a variable font with weight and width axes, so one file covers
 * 400/500/600. Variation settings apply from API 26, which is this app's minSdk.
 */
@OptIn(ExperimentalTextApi::class)
private fun sans(weight: Int) = Font(
    resId = R.font.instrument_sans,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(
        FontVariation.weight(weight),
        FontVariation.width(100f),
    ),
)

val InstrumentSans = FontFamily(sans(400), sans(500), sans(600))

val InstrumentSerif = FontFamily(Font(R.font.instrument_serif, FontWeight.Normal))

/** Figures must never jitter as they change, so every numeric style asks for tabular digits. */
private const val TNUM = "tnum"

/**
 * Two faces. The serif carries money and the questions the app asks you; the sans carries
 * everything else. No third face, no bold serif, no italics.
 */
@Immutable
data class MoneyType(
    /** The one number a screen is about. */
    val hero: TextStyle = TextStyle(
        fontFamily = InstrumentSerif,
        fontSize = 54.sp,
        lineHeight = 56.sp,
        letterSpacing = (-0.01).em,
        fontFeatureSettings = TNUM,
    ),
    /** A section's own figure — a tracker's headline, a total. */
    val figure: TextStyle = TextStyle(
        fontFamily = InstrumentSerif,
        fontSize = 44.sp,
        lineHeight = 46.sp,
        letterSpacing = (-0.01).em,
        fontFeatureSettings = TNUM,
    ),
    /** What the app asks you: "Open your bank app. What does SBI say?" */
    val question: TextStyle = TextStyle(
        fontFamily = InstrumentSerif,
        fontSize = 30.sp,
        lineHeight = 37.sp,
        letterSpacing = (-0.01).em,
    ),
    /** A second question further down the same screen. */
    val sectionQuestion: TextStyle = TextStyle(
        fontFamily = InstrumentSerif,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.01).em,
    ),
    /** A figure sitting in a row rather than leading a screen. */
    val amount: TextStyle = TextStyle(
        fontFamily = InstrumentSerif,
        fontSize = 24.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.01).em,
        fontFeatureSettings = TNUM,
    ),
    /** A screen's name. Not a serif: it is a label, not a statement. */
    val title: TextStyle = TextStyle(
        fontFamily = InstrumentSans,
        fontSize = 21.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-0.02).em,
    ),
    /** The first line of a row. */
    val row: TextStyle = TextStyle(
        fontFamily = InstrumentSans,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
    ),
    /** The amount at the end of a row. */
    val rowAmount: TextStyle = TextStyle(
        fontFamily = InstrumentSans,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = (-0.025).em,
        fontFeatureSettings = TNUM,
    ),
    /** Supporting text, and the explanations that keep the app honest. */
    val secondary: TextStyle = TextStyle(
        fontFamily = InstrumentSans,
        fontSize = 12.5.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = TNUM,
    ),
    /** The second line of a row, and footnotes. */
    val footnote: TextStyle = TextStyle(
        fontFamily = InstrumentSans,
        fontSize = 11.sp,
        lineHeight = 16.5.sp,
        fontFeatureSettings = TNUM,
    ),
    /** Section labels. Always upper case, always tracked out. */
    val caption: TextStyle = TextStyle(
        fontFamily = InstrumentSans,
        fontSize = 9.sp,
        lineHeight = 12.sp,
        letterSpacing = 0.2.em,
    ),
    /** The one solid button a screen is allowed. */
    val button: TextStyle = TextStyle(
        fontFamily = InstrumentSans,
        fontSize = 14.5.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium,
    ),
)

val LocalMoneyType = staticCompositionLocalOf { MoneyType() }
