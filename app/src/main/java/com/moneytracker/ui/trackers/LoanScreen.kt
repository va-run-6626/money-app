package com.moneytracker.ui.trackers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.domain.Money
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.FieldRow
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.PrimaryButton
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.gutter
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private val monthYear = DateTimeFormatter.ofPattern("MMMM yyyy")
private val shortMonthYear = DateTimeFormatter.ofPattern("MMM yyyy")
private val monthName = DateTimeFormatter.ofPattern("MMMM")

/**
 * One loan, read the way a borrower thinks about it: what is still owed, when it ends, what
 * it has cost, and what paying a little more would change. The EMI is logged from here.
 */
@Composable
fun LoanScreen(loanId: Long, onBack: () -> Unit, onEdit: () -> Unit) {
    val appContainer = container()
    val viewModel: LoanViewModel = viewModel(
        key = "loan-$loanId",
        factory = factoryOf { LoanViewModel(appContainer, loanId) },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current

    MoneyScreen(washAtX = 0.18f) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                BackBar(back = "Trackers", title = "Loan repayment", onBack = onBack, action = "Edit", onAction = onEdit)

                val loan = state.loan
                val standing = state.standing
                if (loan == null || standing == null) {
                    if (state.loaded) {
                        Text(
                            "This loan has been removed.",
                            style = type.question,
                            color = palette.ink,
                            modifier = Modifier.gutter().padding(top = 40.dp),
                        )
                    }
                    return@Column
                }

                Caption("Still to repay", Modifier.gutter().padding(top = 22.dp))
                Spacer(Modifier.height(8.dp))
                Text(Money.format(standing.outstandingMinor), style = type.figure, color = palette.ink, modifier = Modifier.gutter())
                Row(Modifier.gutter().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${standing.paymentsMade} of ${loan.months} EMIs paid",
                        style = type.secondary,
                        color = palette.muted,
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.width(1.dp).height(11.dp).background(palette.ink.copy(alpha = 0.12f)))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        state.clearsIn?.let { "clears ${it.format(monthYear)}" } ?: "cleared",
                        style = type.secondary,
                        color = palette.dim,
                    )
                }

                Spacer(Modifier.height(20.dp))
                OwedChart(state.curve, standing.paymentsMade)
                Row(Modifier.fillMaxWidth().gutter().padding(top = 8.dp)) {
                    Text(
                        state.firstMonth?.format(shortMonthYear).orEmpty(),
                        style = type.caption,
                        color = palette.faint,
                        modifier = Modifier.weight(1f),
                    )
                    Text("what you still owe", style = type.caption, color = palette.faint)
                    Text(
                        state.firstMonth?.plusMonths((loan.months - 1).toLong().coerceAtLeast(0))
                            ?.format(shortMonthYear).orEmpty(),
                        style = type.caption,
                        color = palette.faint,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(Modifier.height(16.dp))
                Rule()
                Caption("The loan", Modifier.gutter().padding(top = 16.dp, bottom = 2.dp))
                FieldRow("Borrowed", Money.format(loan.principalMinor), divider = false)
                FieldRow("Rate", "${formatRate(loan.annualRatePercent)}% a year")
                FieldRow("EMI", "${Money.format(loan.emiMinor)} on the ${ordinalDay(loan.emiDay)}")
                FieldRow("Principal paid off", Money.format(standing.principalPaidMinor))
                FieldRow("Interest paid so far", Money.format(standing.interestPaidMinor), valueColor = palette.owed)
                FieldRow("Interest still to come", Money.format(standing.interestRemainingMinor), valueColor = palette.owed)

                if (standing.paymentsLeft > 0) {
                    Spacer(Modifier.height(14.dp))
                    Rule()
                    Caption("What if you paid a little more", Modifier.gutter().padding(top = 16.dp))
                    Row(Modifier.gutter().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        RoundStep("−", "Less") { viewModel.stepExtra(up = false) }
                        Spacer(Modifier.width(16.dp))
                        Text(
                            "+" + Money.format(state.extraMinor),
                            style = type.amount.copy(fontSize = 28.sp),
                            color = palette.ink,
                        )
                        Spacer(Modifier.width(16.dp))
                        RoundStep("+", "More") { viewModel.stepExtra(up = true) }
                        Spacer(Modifier.width(16.dp))
                        Text(
                            "a month, on top of the EMI",
                            style = type.caption,
                            color = palette.faint,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(Modifier.gutter().padding(top = 16.dp, end = 8.dp)) {
                        Box(
                            Modifier.padding(top = 6.dp).size(5.dp)
                                .background(if (state.payoff != null) palette.good else palette.faint, CircleShape),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            payoffSentence(state.payoff, state.clearsIn),
                            style = type.secondary,
                            color = palette.muted,
                        )
                    }
                }

                // Room for the button that sits over the bottom of the screen.
                Spacer(Modifier.height(110.dp))
            }

            val loan = state.loan
            val standing = state.standing
            if (loan != null && standing != null) {
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(palette.page).gutter().padding(bottom = 20.dp, top = 8.dp)) {
                    val month = state.thisMonth.format(monthName)
                    when {
                        standing.paymentsLeft <= 0 -> PrimaryButton("This loan is cleared", onClick = {}, enabled = false)
                        state.paidThisMonth -> PrimaryButton("$month’s EMI is logged", onClick = {}, enabled = false)
                        state.payFrom == null -> PrimaryButton("Add an account to pay it from", onClick = {}, enabled = false)
                        else -> PrimaryButton("Log $month’s EMI", onClick = viewModel::logEmi)
                    }
                    state.payFrom?.takeIf { standing.paymentsLeft > 0 && !state.paidThisMonth }?.let { from ->
                        Text(
                            "${Money.format(loan.emiMinor)} out of ${from.name}",
                            style = type.caption,
                            color = palette.faint,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

/** What owing looks like over the whole loan: paid so far in gold, still to come dashed. */
@Composable
private fun OwedChart(curve: List<Long>, paymentsMade: Int) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    if (curve.size < 2) return
    val peak = curve.maxOrNull()?.takeIf { it > 0 } ?: return
    Box(Modifier.fillMaxWidth().height(112.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val top = 20.dp.toPx()
            val bottom = size.height - 12.dp.toPx()
            val last = curve.size - 1
            fun x(i: Int) = size.width * i / last
            fun y(v: Long) = top + (bottom - top) * (1f - v.toFloat() / peak)
            val today = paymentsMade.coerceIn(0, last)

            val paid = Path().apply {
                moveTo(x(0), y(curve[0]))
                for (i in 1..today) lineTo(x(i), y(curve[i]))
            }
            val fill = Path().apply {
                addPath(paid)
                lineTo(x(today), size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(fill, Brush.verticalGradient(listOf(palette.accent.copy(alpha = 0.2f), palette.accent.copy(alpha = 0f))))
            drawPath(paid, palette.accent, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            val ahead = Path().apply {
                moveTo(x(today), y(curve[today]))
                for (i in today + 1..last) lineTo(x(i), y(curve[i]))
            }
            drawPath(
                ahead,
                palette.ink.copy(alpha = 0.22f),
                style = Stroke(1.4.dp.toPx(), join = StrokeJoin.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx()))),
            )
            drawLine(
                palette.accent.copy(alpha = 0.28f),
                Offset(x(today), y(curve[today]) + 4.dp.toPx()),
                Offset(x(today), size.height - 5.dp.toPx()),
                strokeWidth = 1.dp.toPx(),
            )
            drawCircle(palette.accent, radius = 3.2.dp.toPx(), center = Offset(x(today), y(curve[today])))
        }
        // The TODAY label, placed over the chart where its marker is.
        val fraction = paymentsMade.toFloat() / (curve.size - 1)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            if (fraction < 0.8f) {
                Spacer(Modifier.fillMaxWidth(fraction.coerceIn(0f, 0.8f)))
                Text("  TODAY", style = type.caption.copy(fontSize = 8.5.sp), color = palette.accent)
            }
        }
    }
}

@Composable
private fun RoundStep(glyph: String, label: String, onClick: () -> Unit) {
    val palette = LocalMoney.current
    Box(
        Modifier
            .size(30.dp)
            .border(1.dp, palette.outline, CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, style = LocalMoneyType.current.row, color = palette.muted)
    }
}

private fun payoffSentence(payoff: com.moneytracker.domain.track.Payoff?, clearsIn: YearMonth?): String {
    if (payoff == null || clearsIn == null) return "Add a little each month to see how much sooner it clears."
    val newEnd = clearsIn.minusMonths(payoff.monthsSaved.toLong())
    val sooner = when (payoff.monthsSaved) {
        0 -> "no sooner"
        1 -> "a month sooner"
        else -> "${payoff.monthsSaved} months sooner"
    }
    return "Clears in ${newEnd.format(monthYear)}, $sooner, and saves ${Money.format(payoff.interestSavedMinor)} of interest."
}

internal fun formatRate(rate: Double): String =
    if (rate == Math.floor(rate)) rate.toLong().toString() else rate.toString()
