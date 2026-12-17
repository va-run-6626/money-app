package com.moneytracker.ui.trackers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.track.Sip
import com.moneytracker.domain.track.SipMonth
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.FieldRow
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.PrimaryButton
import com.moneytracker.ui.design.QuietButton
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.gutter
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val monthName = DateTimeFormatter.ofPattern("MMMM")
private val dayMonth = DateTimeFormatter.ofPattern("d MMMM")

/**
 * One SIP, planned against actual: what went in against what was promised, what it is worth by
 * the last figure typed in, and the month that was missed if one was. The month's instalment is
 * logged from here.
 */
@Composable
fun SipScreen(sipId: Long, onBack: () -> Unit, onEdit: () -> Unit) {
    val appContainer = container()
    val viewModel: SipViewModel = viewModel(key = "sip-$sipId", factory = factoryOf { SipViewModel(appContainer, sipId) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val worth by viewModel.worth.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current

    MoneyScreen(washAtX = 0.18f) {
        Box(Modifier.fillMaxSize().imePadding()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                BackBar(back = "Trackers", title = "SIP", onBack = onBack, action = "Edit", onAction = onEdit)

                val sip = state.sip
                if (sip == null) {
                    if (state.loaded) {
                        Text(
                            "This SIP has been removed.",
                            style = type.question,
                            color = palette.ink,
                            modifier = Modifier.gutter().padding(top = 40.dp),
                        )
                    }
                    return@Column
                }

                Row(Modifier.fillMaxWidth().gutter().padding(top = 22.dp)) {
                    Column(Modifier.weight(1f)) {
                        Caption("You put in")
                        Spacer(Modifier.height(8.dp))
                        Text(whole(sip.investedMinor), style = type.figure.copy(fontSize = 38.sp), color = palette.ink)
                    }
                    Column(Modifier.weight(1f)) {
                        Caption("It is worth")
                        Spacer(Modifier.height(8.dp))
                        Text(whole(sip.valueMinor), style = type.figure.copy(fontSize = 38.sp), color = palette.ink)
                    }
                }
                Row(Modifier.fillMaxWidth().gutter().padding(top = 8.dp)) {
                    Text(
                        "of ${whole(sip.monthlyMinor * sip.monthsPlanned)} planned",
                        style = type.footnote,
                        color = palette.dim,
                        modifier = Modifier.weight(1f),
                    )
                    val gain = Sip.gainMinor(sip.investedMinor, sip.valueMinor)
                    val percent = Sip.gainPercent(sip.investedMinor, sip.valueMinor)
                    Text(
                        wholeSigned(gain) + (percent?.let { " · " + signedPercent(it) } ?: ""),
                        style = type.footnote,
                        color = if (gain >= 0) palette.good else palette.owed,
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(Modifier.height(26.dp))
                YearBars(state.year, sip.monthlyMinor)
                Row(Modifier.fillMaxWidth().gutter().padding(top = 8.dp)) {
                    Text("Jan", style = type.secondary, color = palette.muted, modifier = Modifier.weight(1f))
                    Text(
                        "dashed · the ${Money.format(sip.monthlyMinor)} you said you would",
                        style = type.caption,
                        color = palette.faint,
                    )
                    Text("Dec", style = type.secondary, color = palette.muted, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                }

                Spacer(Modifier.height(18.dp))
                Rule()
                if (state.missed.isNotEmpty()) {
                    MissedRow(
                        title = if (state.missed.size == 1) {
                            "${state.missed.first().format(monthName)} was missed"
                        } else {
                            "${state.missed.size} months were missed"
                        },
                        sub = "${whole(sip.monthlyMinor * state.missed.size)} never went in · " +
                            if (state.missed.size == 1) "the only gap so far" else "catching up fills the oldest first",
                        canCatchUp = state.payFrom != null,
                        onCatchUp = viewModel::catchUp,
                    )
                    Rule()
                }

                Caption("The plan", Modifier.gutter().padding(top = 16.dp, bottom = 2.dp))
                FieldRow("Every month", "${Money.format(sip.monthlyMinor)} on the ${ordinalDay(sip.onDay)}", divider = false)
                FieldRow("Paid", "${sip.monthsPaid} of ${sip.monthsPlanned} months")
                FieldRow("Out of", state.payFrom?.name ?: "no account yet")
                FieldRow("Value last updated", checkedText(sip.valueUpdatedAt))

                Spacer(Modifier.height(14.dp))
                Rule()
                Text(
                    "This app has no market data and never will. It holds no connection for it. The value " +
                        "is a figure you type after you check the fund, and the trackers list asks you for it once a month.",
                    style = type.footnote,
                    color = palette.faint,
                    modifier = Modifier.gutter().padding(top = 17.dp, end = 8.dp),
                )

                // Room for the buttons that sit over the bottom of the screen.
                Spacer(Modifier.height(if (worth != null) 200.dp else 150.dp))
            }

            val sip = state.sip
            if (sip != null) {
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(palette.page)
                        .padding(bottom = 16.dp, top = 8.dp),
                ) {
                    val typing = worth
                    if (typing != null) {
                        InputRow(
                            "What it is worth today",
                            "as the fund shows it",
                            typing,
                            "SIP value today",
                            "₹0",
                            grouped = true,
                        ) { viewModel.typeWorth(it) }
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton(
                            "Save what it is worth",
                            onClick = viewModel::saveWorth,
                            enabled = Money.parse(typing) != null,
                            modifier = Modifier.gutter(),
                        )
                        QuietButton("Not now", onClick = viewModel::cancelWorth, modifier = Modifier.gutter())
                    } else {
                        val month = state.thisMonth.format(monthName)
                        val amount = Money.format(sip.monthlyMinor)
                        when {
                            state.paidThisMonth -> PrimaryButton("$month’s $amount is in", onClick = {}, enabled = false, modifier = Modifier.gutter())
                            state.payFrom == null -> PrimaryButton("Add an account to pay it from", onClick = {}, enabled = false, modifier = Modifier.gutter())
                            else -> PrimaryButton("Log $month’s $amount", onClick = viewModel::log, modifier = Modifier.gutter())
                        }
                        QuietButton("Update what it is worth", onClick = viewModel::startWorth, modifier = Modifier.gutter())
                    }
                }
            }
        }
    }
}

/** Twelve months of instalments against the line of what was promised. */
@Composable
private fun YearBars(year: List<SipMonth>, monthlyMinor: Long) {
    val palette = LocalMoney.current
    val paidCount = year.count { it.paidMinor > 0 }
    val missedCount = year.count { it.missed }
    Canvas(
        Modifier.fillMaxWidth().gutter().height(70.dp)
            .semantics { contentDescription = "This year: $paidCount months paid, $missedCount missed" },
    ) {
        if (year.isEmpty() || monthlyMinor <= 0) return@Canvas
        val slot = size.width / year.size
        val barWidth = 5.dp.toPx()
        val promised = size.height * 0.78f
        val baseline = size.height
        drawLine(
            palette.ink.copy(alpha = 0.18f),
            Offset(0f, baseline - promised),
            Offset(size.width, baseline - promised),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())),
        )
        year.forEachIndexed { index, month ->
            val x = slot * index + (slot - barWidth) / 2f
            when {
                month.paidMinor > 0 -> {
                    val h = (promised * month.paidMinor / monthlyMinor).coerceAtMost(size.height)
                    drawRect(palette.accent, Offset(x, baseline - h), Size(barWidth, h))
                }
                month.missed -> drawRect(palette.owed, Offset(x, baseline - 3.dp.toPx()), Size(barWidth, 2.dp.toPx()))
            }
        }
    }
}

@Composable
private fun MissedRow(title: String, sub: String, canCatchUp: Boolean, onCatchUp: () -> Unit) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Row(Modifier.fillMaxWidth().gutter().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.padding(top = 2.dp).size(5.dp).background(palette.owed, CircleShape))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = type.row, color = palette.ink)
            Text(sub, style = type.footnote, color = palette.dim)
        }
        if (canCatchUp) {
            Spacer(Modifier.width(10.dp))
            Text("Catch up", style = type.secondary, color = palette.accent, modifier = Modifier.clickable(onClick = onCatchUp))
        }
    }
}

internal fun signedPercent(value: Double): String =
    (if (value >= 0) "+" else "−") + String.format(Locale.ROOT, "%.1f%%", kotlin.math.abs(value))

/** "today", "yesterday", "3 days ago", past a month "on 12 November", or "not yet". */
internal fun checkedText(at: Long, today: LocalDate = MoneyClock.dateOf(MoneyClock.now())): String {
    if (at <= 0) return "not yet"
    val date = MoneyClock.dateOf(at)
    val days = ChronoUnit.DAYS.between(date, today)
    return when {
        days <= 0 -> "today"
        days == 1L -> "yesterday"
        days <= 30 -> "$days days ago"
        else -> "on ${date.format(dayMonth)}"
    }
}
