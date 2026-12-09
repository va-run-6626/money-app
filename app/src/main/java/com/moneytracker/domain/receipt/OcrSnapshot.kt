package com.moneytracker.domain.receipt

import kotlinx.serialization.Serializable

/**
 * One line of recognised text and where it sat on the receipt.
 *
 * Coordinates are fractions of the image, never pixels: 0 is the left or top edge, 1 the right or
 * bottom. That is what lets one template read the same receipt on a 1080p phone, a tablet, a
 * cropped screenshot or a scaled-down share — the layout is the same shape at any size.
 */
@Serializable
data class OcrLine(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    /** Text height as a fraction of the image: the "how big is this" signal a template leans on. */
    val height: Float get() = (bottom - top).coerceAtLeast(0f)

    val centreY: Float get() = (top + bottom) / 2f

    val centreX: Float get() = (left + right) / 2f

    fun verticalGapTo(other: OcrLine): Float = other.top - bottom
}

/** Everything recognised in one receipt image, with the layout intact. */
@Serializable
data class OcrSnapshot(
    val lines: List<OcrLine>,
    val sourceWidth: Int = 0,
    val sourceHeight: Int = 0,
) {
    val isEmpty: Boolean get() = lines.isEmpty()

    /** Lines whose vertical centre falls inside a band, in reading order. */
    fun inBand(top: Float, bottom: Float): List<OcrLine> =
        lines.filter { it.centreY in top..bottom }.sortedBy { it.top }

    /** The tallest line matching a pattern — on a receipt, the amount is the biggest thing on it. */
    fun tallest(candidates: List<OcrLine> = lines): OcrLine? = candidates.maxByOrNull { it.height }

    /**
     * The whole receipt as one string, for the generic reader and for anything that only needs
     * the words. Noise and exact repeats are dropped; this is a fallback, not the main path.
     */
    fun flatten(): String = lines
        .asSequence()
        .map { it.text.replace('\n', ' ').replace(Regex("\\s+"), " ").trim() }
        .filter { it.isNotEmpty() }
        .filterNot { line -> NOISE.any { line.equals(it, ignoreCase = true) } }
        .distinctBy { it.lowercase() }
        .joinToString(SEPARATOR)

    companion object {
        const val SEPARATOR: String = " · "

        /** Buttons and furniture every receipt carries and none of it means anything. */
        private val NOISE = listOf(
            "share", "shareable", "download", "help", "contact support", "rate this",
            "view details", "done", "back", "close", "split expense", "repeat payment",
            "pay again", "details",
        )
    }
}
