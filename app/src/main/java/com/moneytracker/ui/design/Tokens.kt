package com.moneytracker.ui.design

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * A short, fixed list. Anything that is not in here does not belong on a screen.
 *
 * The rule the palette exists to enforce: exactly one gold thing per screen, meaning either
 * *this is what to do next* or *this is the figure you came for*. Everything else is ink at
 * four levels. [good] is only for under-plan, money in and on-track; [owed] only for what you
 * owe or what you missed.
 *
 * Kept in step with docs/DESIGN_LANGUAGE.md and res/values/colors.xml.
 */
@Immutable
data class MoneyPalette(
    val page: Color = Color(0xFF0A0A0B),
    val ink: Color = Color(0xFFF5F5F3),
    val muted: Color = Color(0xFF9B9B94),
    val dim: Color = Color(0xFF85857F),
    val faint: Color = Color(0xFF7A7A74),
    val accent: Color = Color(0xFFD9A94C),
    /** The accent held back, for text that must not shout — "needs a category". */
    val accentQuiet: Color = Color(0xFFC9A961),
    val good: Color = Color(0xFF5FB487),
    val owed: Color = Color(0xFFD96A5E),
    /** A small surface lifted off the page: the avatar on Home. */
    val raised: Color = Color(0xFF1A1A1C),
    /**
     * Labels and footnotes as the Dec 16 redesign draws them, lighter than [dim] so they pass
     * 4.5:1. Only the redesigned screens use it so far; when the redesign's foundations land
     * it replaces [dim] everywhere and this goes.
     */
    val label: Color = Color(0xFF85857F),
    /** A bottom sheet's surface, a step up from the page: the end-of-day sheet. */
    val sheet: Color = Color(0xFF121214),
) {
    /** Divides sections, and bleeds to both screen edges. */
    val hairline: Color get() = ink.copy(alpha = 0.07f)

    /** Divides rows inside one section, so a list reads as a list and not as a stack of parts. */
    val hairlineFaint: Color get() = ink.copy(alpha = 0.045f)

    /** The unfilled part of a 2dp meter or a ring. */
    val trackBase: Color get() = ink.copy(alpha = 0.08f)

    /** A filled meter that is *not* the one the screen is about. */
    val inkSoft: Color get() = ink.copy(alpha = 0.45f)

    /** The outline on a quiet, bordered button, and on a radio that is not chosen. */
    val outline: Color get() = ink.copy(alpha = 0.16f)
}

/** The measurements the layout keeps repeating. Everything else is a one-off and inline. */
object MoneyDims {
    /** Side margin on every screen. Hairlines ignore it, on purpose. */
    val gutter = 20.dp

    /** A ledger row. Two lines of text fit without crowding. */
    val row = 48.dp

    /** A settings or field row, which carries less. */
    val fieldRow = 44.dp

    /** Meters and rings. */
    val track = 2.dp
    val ring = 3.dp

    /** The flag on a row that needs one tap from you. */
    val flagDot = 5.dp

    /** Corner on the one solid button a screen is allowed. */
    val buttonRadius = 14.dp

    /** The unboxed tab bar, and the flat circle in the middle of it. */
    val navBar = 72.dp
    val navButton = 48.dp
}

val LocalMoney = staticCompositionLocalOf { MoneyPalette() }
