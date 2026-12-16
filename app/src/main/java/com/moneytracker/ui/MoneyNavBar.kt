package com.moneytracker.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.MoneyDims

/**
 * The tab bar, with no border and no fill: the page simply fades out underneath it. The add
 * button is a flat gold circle in the middle rather than a raised FAB, because nothing else in
 * this app casts a shadow.
 *
 * Icons are drawn here rather than shipped, so their weight matches the hairlines around them.
 */
@Composable
fun MoneyNavBar(
    current: String?,
    onSelect: (TopLevel) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMoney.current
    Row(
        modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.42f to palette.page,
                    1f to palette.page,
                ),
            )
            .navigationBarsPadding()
            .height(MoneyDims.navBar)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tab(TopLevel.HOME, current, onSelect, Modifier.weight(1f))
        Tab(TopLevel.ACTIVITY, current, onSelect, Modifier.weight(1f))
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(MoneyDims.navButton)
                    .background(palette.accent, CircleShape)
                    .clickable(onClick = onAdd)
                    .semantics { contentDescription = "Quick add" },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(16.dp)) {
                    val stroke = 1.8.dp.toPx()
                    drawLine(
                        palette.page,
                        Offset(size.width / 2, size.height * 0.19f),
                        Offset(size.width / 2, size.height * 0.81f),
                        stroke,
                        StrokeCap.Round,
                    )
                    drawLine(
                        palette.page,
                        Offset(size.width * 0.19f, size.height / 2),
                        Offset(size.width * 0.81f, size.height / 2),
                        stroke,
                        StrokeCap.Round,
                    )
                }
            }
        }
        Tab(TopLevel.TRACKERS, current, onSelect, Modifier.weight(1f))
        Tab(TopLevel.ACCOUNTS, current, onSelect, Modifier.weight(1f))
    }
}

@Composable
private fun Tab(
    destination: TopLevel,
    current: String?,
    onSelect: (TopLevel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMoney.current
    val chosen = TopLevel.tabFor(current) == destination
    val tint = if (chosen) palette.ink else palette.dim
    Column(
        modifier.clickable { onSelect(destination) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(17.dp)) { drawTabIcon(destination, tint) }
        Spacer(Modifier.height(5.dp))
        Text(
            destination.label,
            style = com.moneytracker.ui.design.LocalMoneyType.current.caption.copy(
                letterSpacing = androidx.compose.ui.unit.TextUnit(0.08f, androidx.compose.ui.unit.TextUnitType.Em),
            ),
            color = tint,
        )
    }
}

/** Coordinates are on an 18-unit grid, the same one the artboards use. */
private fun DrawScope.drawTabIcon(destination: TopLevel, tint: Color) {
    val unit = size.width / 18f
    val stroke = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun p(x: Float, y: Float) = Offset(x * unit, y * unit)
    when (destination) {
        TopLevel.HOME -> drawPath(
            Path().apply {
                moveTo(2.6f * unit, 7.6f * unit)
                lineTo(9f * unit, 2.6f * unit)
                lineTo(15.4f * unit, 7.6f * unit)
                lineTo(15.4f * unit, 15.4f * unit)
                lineTo(11.2f * unit, 15.4f * unit)
                lineTo(11.2f * unit, 10.8f * unit)
                lineTo(6.8f * unit, 10.8f * unit)
                lineTo(6.8f * unit, 15.4f * unit)
                lineTo(2.6f * unit, 15.4f * unit)
                close()
            },
            color = tint,
            style = stroke,
        )
        TopLevel.ACTIVITY -> {
            drawLine(tint, p(3f, 5.5f), p(15f, 5.5f), stroke.width, StrokeCap.Round)
            drawLine(tint, p(3f, 9f), p(15f, 9f), stroke.width, StrokeCap.Round)
            drawLine(tint, p(3f, 12.5f), p(10.5f, 12.5f), stroke.width, StrokeCap.Round)
        }
        TopLevel.MONTH -> {
            drawLine(tint, p(3.5f, 13.5f), p(3.5f, 8f), stroke.width, StrokeCap.Round)
            drawLine(tint, p(9f, 13.5f), p(9f, 4.5f), stroke.width, StrokeCap.Round)
            drawLine(tint, p(14.5f, 13.5f), p(14.5f, 10f), stroke.width, StrokeCap.Round)
        }
        TopLevel.ACCOUNTS -> {
            drawRoundRect(
                color = tint,
                topLeft = p(2.6f, 4.6f),
                size = Size(12.8f * unit, 8.8f * unit),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.2f * unit),
                style = stroke,
            )
            drawLine(tint, p(2.6f, 8f), p(15.4f, 8f), stroke.width)
        }
        TopLevel.TRACKERS -> {
            drawCircle(tint, radius = 6.3f * unit, center = p(9f, 9f), style = stroke)
            drawCircle(tint, radius = 2.6f * unit, center = p(9f, 9f), style = stroke)
        }
        TopLevel.SETTINGS -> {
            drawCircle(tint, radius = 2.4f * unit, center = p(9f, 9f), style = stroke)
            drawCircle(tint, radius = 6.2f * unit, center = p(9f, 9f), style = stroke)
        }
    }
}
