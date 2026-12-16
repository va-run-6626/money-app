package com.moneytracker.ui.trackers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.domain.Money
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.TextTabs
import com.moneytracker.ui.design.Track
import com.moneytracker.ui.design.gutter
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val monthName = DateTimeFormatter.ofPattern("MMMM")
private val monthShort = DateTimeFormatter.ofPattern("MMM")
private val monthShortYear = DateTimeFormatter.ofPattern("MMM yyyy")

/**
 * Everything you own, less what you owe. The figure is worked out from what the app already
 * keeps; the line is the month-end figures it has recorded this year.
 */
@Composable
fun NetWorthScreen(onBack: () -> Unit) {
    val appContainer = container()
    val viewModel: NetWorthViewModel = viewModel(factory = factoryOf { NetWorthViewModel(appContainer) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    var tab by remember { mutableIntStateOf(0) }

    MoneyScreen(washAtX = 0.2f) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            BackBar(back = "Trackers", title = "Net worth", onBack = onBack)

            Text(
                Money.formatSigned(state.totalMinor).removePrefix("+"),
                style = type.figure,
                color = if (state.totalMinor < 0) palette.owed else palette.ink,
                modifier = Modifier.gutter().padding(top = 26.dp),
            )
            Row(Modifier.gutter().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                val month = state.changeThisMonthMinor
                if (month != null) {
                    val up = month >= 0
                    Text(
                        (if (up) "↑ " else "↓ ") + Money.format(abs(month)) + " this month",
                        style = type.secondary,
                        color = if (up) palette.good else palette.owed,
                    )
                } else {
                    Text("first month on record", style = type.secondary, color = palette.dim)
                }
                state.changeThisYear?.let { year ->
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.width(1.dp).height(11.dp).background(palette.ink.copy(alpha = 0.12f)))
                    Spacer(Modifier.width(8.dp))
                    val since = if (year.from.monthValue == 12 && year.from.year == state.month.year - 1) {
                        "this year"
                    } else {
                        "since ${year.from.format(monthShort)}"
                    }
                    Text(Money.formatSigned(year.minor) + " " + since, style = type.secondary, color = palette.dim)
                }
            }

            Spacer(Modifier.height(22.dp))
            YearLine(points = state.yearLine, month = state.month)

            TextTabs(
                labels = listOf("By account", "By month"),
                selected = tab,
                onSelect = { tab = it },
                modifier = Modifier.gutter().padding(top = 18.dp),
            )
            Rule()

            if (tab == 0) {
                val widest = state.lines.maxOfOrNull { abs(it.amountMinor) }?.takeIf { it > 0 } ?: 1L
                state.lines.forEachIndexed { index, line ->
                    Column(Modifier.fillMaxWidth()) {
                        if (index > 0) Rule(faint = true)
                        Row(Modifier.fillMaxWidth().gutter().padding(top = 13.dp), verticalAlignment = Alignment.Bottom) {
                            Text(line.label, style = type.row, color = if (line.owed) palette.owed else palette.ink, modifier = Modifier.weight(1f))
                            Text(
                                Money.formatSigned(line.amountMinor).removePrefix("+"),
                                style = type.rowAmount,
                                color = if (line.owed) palette.owed else palette.ink,
                            )
                        }
                        Track(
                            fraction = abs(line.amountMinor).toFloat() / widest,
                            color = when {
                                line.owed -> palette.owed
                                line.spendable -> palette.accent
                                else -> palette.inkSoft
                            },
                            modifier = Modifier.gutter().padding(top = 9.dp, bottom = 13.dp),
                        )
                    }
                }
                if (state.lines.isEmpty() && state.loaded) {
                    Text(
                        "Nothing to add up yet. Add your accounts and it fills in.",
                        style = type.secondary,
                        color = palette.dim,
                        modifier = Modifier.gutter().padding(top = 16.dp),
                    )
                }
            } else {
                val months = state.yearLine.reversed()
                months.forEachIndexed { index, (month, value) ->
                    val before = state.yearLine.getOrNull(state.yearLine.size - 2 - index)?.second
                    Column(Modifier.fillMaxWidth()) {
                        if (index > 0) Rule(faint = true)
                        Row(Modifier.fillMaxWidth().gutter().padding(vertical = 13.dp), verticalAlignment = Alignment.Bottom) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    month.format(monthName) + if (month == state.month) " so far" else "",
                                    style = type.row,
                                    color = palette.ink,
                                )
                                before?.let {
                                    val change = value - it
                                    Text(
                                        Money.formatSigned(change) + " on the month before",
                                        style = type.caption,
                                        color = if (change >= 0) palette.good else palette.owed,
                                    )
                                }
                            }
                            Text(Money.formatSigned(value).removePrefix("+"), style = type.rowAmount, color = palette.ink)
                        }
                    }
                }
            }

            Rule(Modifier.padding(top = 14.dp))
            Text(
                "Investments and EPF are the two you type in yourself. Everything else follows from your " +
                    "payments and the monthly reconcile. The line keeps each month's last figure from the " +
                    "day you first open this screen.",
                style = type.footnote,
                color = palette.faint,
                modifier = Modifier.gutter().padding(top = 16.dp, end = 8.dp),
            )
            Spacer(Modifier.height(40.dp))
        }
    }
}

/** This year's month-end figures across January to December, ending on today's figure. */
@Composable
private fun YearLine(points: List<Pair<YearMonth, Long>>, month: YearMonth) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(124.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val values = points.map { it.second }
                val low = values.minOrNull() ?: return@Canvas
                val high = values.maxOrNull() ?: return@Canvas
                val span = (high - low).takeIf { it > 0 } ?: 1L
                val top = 20.dp.toPx()
                val bottom = size.height - 18.dp.toPx()
                val right = size.width - 2.dp.toPx()
                fun x(m: YearMonth) = right * (m.monthValue - 1) / 11f
                fun y(v: Long) = if (high == low) (top + bottom) / 2 else top + (bottom - top) * (1f - (v - low).toFloat() / span)

                val line = Path().apply {
                    points.forEachIndexed { i, (m, v) -> if (i == 0) moveTo(x(m), y(v)) else lineTo(x(m), y(v)) }
                }
                if (points.size > 1) {
                    val fill = Path().apply {
                        addPath(line)
                        lineTo(x(points.last().first), size.height)
                        lineTo(x(points.first().first), size.height)
                        close()
                    }
                    drawPath(fill, Brush.verticalGradient(listOf(palette.accent.copy(alpha = 0.22f), palette.accent.copy(alpha = 0f))))
                    drawPath(line, palette.accent, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                val (lastMonth, lastValue) = points.last()
                drawCircle(palette.accent, radius = 3.2.dp.toPx(), center = Offset(x(lastMonth), y(lastValue)))
            }
        }
        Row(Modifier.fillMaxWidth().gutter().padding(top = 9.dp)) {
            listOf(1, 4, 8, 12).forEachIndexed { index, m ->
                if (index > 0) Spacer(Modifier.weight(1f))
                val label = YearMonth.of(month.year, m)
                Caption(
                    label.format(monthShort),
                    color = if (label == month) palette.accentQuiet else palette.dim,
                )
            }
        }
        if (points.size < 2) {
            Text(
                "The line starts in ${month.format(monthShortYear)}: each month's closing figure is kept from here on.",
                style = type.caption,
                color = palette.faint,
                modifier = Modifier.gutter().padding(top = 8.dp),
            )
        }
    }
}
