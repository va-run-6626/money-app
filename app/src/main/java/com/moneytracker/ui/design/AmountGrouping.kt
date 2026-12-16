package com.moneytracker.ui.design

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

/**
 * Shows a typed amount the way the app prints one — `₹1,00,000.50` — while the field keeps
 * holding exactly what was typed (`100000.50`), so parsing never has to undo the display.
 *
 * Only the rupee part is grouped, in Indian style. Text that is not a plain amount (a minus sign,
 * a stray letter, commas the user typed themselves) is shown as typed, behind the symbol.
 */
class AmountGrouping(private val symbol: String = "₹") : VisualTransformation {

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (raw.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val shown = display(raw)
        // Where each typed character sits in the shown text.
        val at = IntArray(raw.length)
        var j = symbol.length
        for (i in raw.indices) {
            while (j < shown.length && shown[j] != raw[i]) j++
            at[i] = j
            j++
        }
        return TransformedText(
            AnnotatedString(shown),
            object : OffsetMapping {
                // A cursor sits right after the character before it.
                override fun originalToTransformed(offset: Int): Int {
                    val o = offset.coerceIn(0, raw.length)
                    return if (o == 0) symbol.length else at[o - 1] + 1
                }

                // The typed characters shown before this point.
                override fun transformedToOriginal(offset: Int): Int {
                    val o = offset.coerceIn(0, shown.length)
                    return at.count { it < o }
                }
            },
        )
    }

    /** What the user sees for [raw]. Public for tests. */
    fun display(raw: String): String {
        if (raw.isEmpty()) return ""
        val dot = raw.indexOf('.')
        val whole = if (dot < 0) raw else raw.substring(0, dot)
        val rest = if (dot < 0) "" else raw.substring(dot)
        val plain = whole.all { it.isDigit() } && rest.drop(1).all { it.isDigit() }
        return if (plain) symbol + groupIndian(whole) + rest else symbol + raw
    }

    private fun groupIndian(digits: String): String {
        if (digits.length <= 3) return digits
        val head = digits.substring(0, digits.length - 3)
        val tail = digits.substring(digits.length - 3)
        val out = StringBuilder()
        head.forEachIndexed { i, c ->
            if (i > 0 && (head.length - i) % 2 == 0) out.append(',')
            out.append(c)
        }
        return out.append(',').append(tail).toString()
    }

    override fun equals(other: Any?): Boolean = other is AmountGrouping && other.symbol == symbol
    override fun hashCode(): Int = symbol.hashCode()
}
