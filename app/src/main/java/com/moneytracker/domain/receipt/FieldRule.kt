package com.moneytracker.domain.receipt

/** A horizontal slice of the receipt, as fractions of its height. */
data class Band(val top: Float, val bottom: Float) {
    companion object {
        val WHOLE = Band(0f, 1f)
        val UPPER_HALF = Band(0f, 0.5f)
    }
}

/**
 * How to find one field on a receipt.
 *
 * These are deliberately about **place**, not just words. "The amount is the biggest text near the
 * top" reads Slice's `Self transfer of 100`, which carries no rupee symbol at all, without
 * loosening any pattern to the point where dates and reference numbers start looking like money.
 */
sealed interface FieldRule {

    /** The tallest line in a band that matches — on a receipt the amount is the biggest thing. */
    data class LargestTextIn(val band: Band, val pattern: Regex) : FieldRule

    /** `To: Example Payee` — label and value share a line. */
    data class SameLineAfter(val label: Regex, val pattern: Regex? = null) : FieldRule

    /** `To:` on one line, `Example Payee` on the next. */
    data class LineBelow(val label: Regex, val maxGap: Float = 0.06f, val pattern: Regex? = null) :
        FieldRule

    /** Label on the left, value on the same row to the right — common in two-column receipts. */
    data class LineRightOf(val label: Regex, val maxGap: Float = 0.5f) : FieldRule

    /** Anywhere on the receipt. The last resort. */
    data class FirstMatching(val pattern: Regex) : FieldRule

    /** Try each in turn; the first that finds anything wins. */
    data class Fallback(val rules: List<FieldRule>) : FieldRule
}

/** A value, and the line it was read from — the line matters for judging a mangled currency sign. */
data class FieldHit(val value: String, val sourceText: String)

object FieldRules {

    fun apply(rule: FieldRule, snapshot: OcrSnapshot): String? = find(rule, snapshot)?.value

    /** Applies a rule and returns what it found, with its source line. */
    fun find(rule: FieldRule, snapshot: OcrSnapshot): FieldHit? = when (rule) {
        is FieldRule.LargestTextIn -> snapshot
            .inBand(rule.band.top, rule.band.bottom)
            .mapNotNull { line -> capture(rule.pattern, line.text)?.let { line to it } }
            .maxByOrNull { (line, _) -> line.height }
            ?.let { (line, value) -> FieldHit(value, line.text) }

        is FieldRule.SameLineAfter -> snapshot.lines.firstNotNullOfOrNull { line ->
            val match = rule.label.find(line.text) ?: return@firstNotNullOfOrNull null
            val rest = line.text.substring(match.range.last + 1).trim(' ', ':', '·', '-')
            if (rest.isBlank()) {
                null
            } else {
                val value = rule.pattern?.let { capture(it, rest) } ?: rest
                value?.let { FieldHit(it, line.text) }
            }
        }

        is FieldRule.LineBelow -> {
            val labelLine = snapshot.lines.firstOrNull { rule.label.containsMatchIn(it.text) }
            labelLine?.let { label ->
                snapshot.lines
                    .filter { it.top >= label.bottom - 0.002f && label.verticalGapTo(it) <= rule.maxGap }
                    .minByOrNull { it.top }
                    ?.let { below ->
                        val value = rule.pattern?.let { capture(it, below.text) } ?: below.text.trim()
                        value?.let { FieldHit(it, below.text) }
                    }
            }
        }

        is FieldRule.LineRightOf -> {
            val labelLine = snapshot.lines.firstOrNull { rule.label.containsMatchIn(it.text) }
            labelLine?.let { label ->
                snapshot.lines
                    .filter { other ->
                        other !== label &&
                            other.left >= label.right &&
                            other.left - label.right <= rule.maxGap &&
                            kotlin.math.abs(other.centreY - label.centreY) < label.height
                    }
                    .minByOrNull { it.left }
                    ?.let { FieldHit(it.text.trim(), it.text) }
            }
        }

        is FieldRule.FirstMatching -> snapshot.lines.firstNotNullOfOrNull { line ->
            capture(rule.pattern, line.text)?.let { FieldHit(it, line.text) }
        }

        is FieldRule.Fallback -> rule.rules.firstNotNullOfOrNull { find(it, snapshot) }
    }?.takeIf { it.value.isNotBlank() }

    /** A pattern with a group returns that group; otherwise the whole match. */
    private fun capture(pattern: Regex, text: String): String? {
        val match = pattern.find(text) ?: return null
        val group = match.groups.drop(1).firstOrNull { it != null }?.value
        return (group ?: match.value).trim()
    }
}
