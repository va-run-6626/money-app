package com.moneytracker.ui.design

import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every colour that carries words has to be readable on the page.
 *
 * This is a rule rather than a matter of taste: WCAG asks 4.5:1 of normal text, and the palette
 * used to miss it twice — the greys that carried every explanatory line in the app sat at 3.6:1
 * and 2.4:1, so the sentences telling you what a screen meant were the hardest thing on it to
 * read. A test rather than a note, because a palette drifts a shade at a time.
 */
class ContrastTest {

    private fun channel(c: Float): Double {
        val v = c.toDouble()
        return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(color: Color): Double =
        0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)

    private fun ratio(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private val palette = MoneyPalette()

    @Test
    fun `every text colour is readable on the page`() {
        val carriesText = mapOf(
            "ink" to palette.ink,
            "muted" to palette.muted,
            "dim" to palette.dim,
            "faint" to palette.faint,
            "accent" to palette.accent,
            "accentQuiet" to palette.accentQuiet,
            "good" to palette.good,
            "owed" to palette.owed,
        )
        val failing = carriesText
            .mapValues { (_, color) -> ratio(color, palette.page) }
            .filterValues { it < 4.5 }
        assertTrue(
            "these text colours fall below 4.5:1 on the page: " +
                failing.entries.joinToString { "%s at %.2f:1".format(it.key, it.value) },
            failing.isEmpty(),
        )
    }

    @Test
    fun `the greys stay far enough apart to read as a hierarchy`() {
        // Three steps of grey only work if each is visibly a step. Without this they drift
        // together as contrast is raised, and the hierarchy quietly disappears.
        val steps = listOf(palette.ink, palette.muted, palette.dim, palette.faint)
        steps.zipWithNext().forEach { (brighter, dimmer) ->
            assertTrue(
                "two greys are too close to tell apart",
                ratio(brighter, palette.page) / ratio(dimmer, palette.page) >= 1.1,
            )
        }
    }
}
