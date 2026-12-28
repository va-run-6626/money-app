package com.moneytracker.ui.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Three charts, one question each. Drawn by hand because every chart library in the ecosystem
 * brings axes, grids, legends and rounded bars we would then have to switch off one by one.
 *
 * All three take fractions, never rupees: the caller has already done the arithmetic, so a
 * chart cannot disagree with the figure printed above it.
 */

/**
 * *Am I ahead of the plan today?* — your cumulative spending against a straight plan line.
 *
 * @param spent one value per elapsed day, each the share of the whole month's plan spent by the
 *   end of that day. 0.52 on day 24 means "by the 24th you had spent 52% of the month's plan".
 * @param daysInMonth so the curve stops where today is, and the rest stays empty.
 */
@Composable
fun PlanCurve(
    spent: List<Float>,
    daysInMonth: Int,
    modifier: Modifier = Modifier,
    height: Dp = 112.dp,
    /** The first day the plan counts: its line leaves the ground there, not on the 1st. */
    planFromDay: Int = 1,
) {
    val palette = LocalMoney.current
    Canvas(modifier.fillMaxWidth().height(height)) {
        if (spent.isEmpty() || daysInMonth <= 1) return@Canvas

        val top = size.height * 0.18f
        val baseline = size.height * 0.90f
        val span = baseline - top
        fun x(day: Int) = size.width * (day.toFloat() / (daysInMonth - 1))
        fun y(fraction: Float) = baseline - span * fraction.coerceIn(0f, 1.2f)

        // the plan: a straight dashed line reaching the full month's budget on the last day
        drawLine(
            color = palette.ink.copy(alpha = 0.16f),
            start = Offset(x((planFromDay - 1).coerceIn(0, daysInMonth - 2)), baseline),
            end = Offset(size.width, y(1f)),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 4.dp.toPx())),
        )

        val lastIndex = spent.lastIndex
        val line = Path().apply {
            moveTo(0f, baseline)
            spent.forEachIndexed { day, fraction -> lineTo(x(day), y(fraction)) }
        }
        val area = Path().apply {
            addPath(line)
            lineTo(x(lastIndex), size.height)
            lineTo(0f, size.height)
            close()
        }

        drawPath(
            path = area,
            brush = Brush.verticalGradient(
                colors = listOf(palette.accent.copy(alpha = 0.20f), Color.Transparent),
                startY = top,
                endY = size.height,
            ),
        )
        drawPath(
            path = line,
            color = palette.accent,
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
        )

        // today
        val todayX = x(lastIndex)
        val todayY = y(spent.last())
        drawLine(
            color = palette.accent.copy(alpha = 0.28f),
            start = Offset(todayX, todayY + 4.dp.toPx()),
            end = Offset(todayX, size.height),
            strokeWidth = 1.dp.toPx(),
        )
        drawCircle(color = palette.accent, radius = 3.2.dp.toPx(), center = Offset(todayX, todayY))
    }
}

/**
 * *Which days did the drift come from?* — one thin bar per day of the month, days still to come
 * left faint, with the daily plan as a dashed line across.
 *
 * @param spent one value per day of the month, as a share of the biggest day in it.
 * @param elapsed how many of those days have happened. The rest draw faint.
 * @param planFraction the daily plan, on the same scale as [spent].
 */
@Composable
fun DayBars(
    spent: List<Float>,
    elapsed: Int,
    planFraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = 66.dp,
) {
    val palette = LocalMoney.current
    Canvas(modifier.fillMaxWidth().height(height)) {
        if (spent.isEmpty()) return@Canvas
        val barWidth = 3.dp.toPx()
        val gap = if (spent.size > 1) (size.width - barWidth * spent.size) / (spent.size - 1) else 0f
        val minHeight = 2.dp.toPx()

        drawLine(
            color = palette.ink.copy(alpha = 0.13f),
            start = Offset(0f, size.height - size.height * planFraction),
            end = Offset(size.width, size.height - size.height * planFraction),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 4.dp.toPx())),
        )

        spent.forEachIndexed { day, fraction ->
            val happened = day < elapsed
            // A day you lived through and spent nothing on draws nothing: a row of stubs across
            // an empty month reads as a dotted rule, not as data. Days still to come keep a
            // faint stub, so the month's remaining shape is still there.
            if (happened && fraction <= 0f) return@forEachIndexed
            val barHeight = (size.height * fraction.coerceIn(0f, 1f)).coerceAtLeast(minHeight)
            val left = day * (barWidth + gap)
            drawRoundRect(
                color = if (happened) palette.accent else palette.ink.copy(alpha = 0.10f),
                topLeft = Offset(left, size.height - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2),
            )
        }
    }
}

/** One goal: how far along, and in which colour. The first in the list draws outermost. */
data class RingSpec(val fraction: Float, val color: Color)

/**
 * *How do all the goals stand at a glance?* — concentric rings, one per goal, the one that
 * matters outermost. Never a donut with slices: a donut would imply the goals add up to
 * something, and they do not.
 */
@Composable
fun ConcentricRings(
    rings: List<RingSpec>,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = MoneyDims.ring,
    gap: Dp = 8.dp,
) {
    val palette = LocalMoney.current
    Canvas(modifier) {
        val stroke = strokeWidth.toPx()
        val step = stroke + gap.toPx()
        val outer = (size.minDimension - stroke) / 2f
        rings.forEachIndexed { index, ring ->
            val radius = outer - index * step
            if (radius <= stroke) return@forEachIndexed
            ringAt(radius, stroke, palette.trackBase, 1f)
            ringAt(radius, stroke, ring.color, ring.fraction)
        }
    }
}

private fun DrawScope.ringAt(radius: Float, stroke: Float, color: Color, fraction: Float) {
    if (fraction <= 0f) return
    val diameter = radius * 2
    val topLeft = Offset(center.x - radius, center.y - radius)
    drawArc(
        color = color,
        startAngle = -90f,
        sweepAngle = 360f * fraction.coerceIn(0f, 1f),
        useCenter = false,
        topLeft = topLeft,
        size = Size(diameter, diameter),
        style = Stroke(width = stroke, cap = StrokeCap.Round),
    )
}

/**
 * A streak is not a percentage, so it never gets a ring: it gets one segment per month, lit for
 * the months you managed it.
 */
@Composable
fun StreakBar(
    total: Int,
    done: Int,
    modifier: Modifier = Modifier,
    color: Color? = null,
    height: Dp = 3.dp,
) {
    val palette = LocalMoney.current
    val lit = color ?: palette.good
    Canvas(modifier.fillMaxWidth().height(height)) {
        if (total <= 0) return@Canvas
        val gap = 4.dp.toPx()
        val segment = (size.width - gap * (total - 1)) / total
        repeat(total) { index ->
            drawRoundRect(
                color = if (index < done) lit else palette.ink.copy(alpha = 0.10f),
                topLeft = Offset(index * (segment + gap), 0f),
                size = Size(segment, size.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
            )
        }
    }
}
