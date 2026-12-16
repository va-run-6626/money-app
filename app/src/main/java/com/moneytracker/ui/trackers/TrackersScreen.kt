package com.moneytracker.ui.trackers

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.domain.Money
import com.moneytracker.domain.track.Lending
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.LedgerRow
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.Track
import com.moneytracker.ui.design.gutter
import java.time.format.DateTimeFormatter

private val monthYear = DateTimeFormatter.ofPattern("MMMM yyyy")

/**
 * Everything that runs on its own clock rather than the month's: the loan, the card bill and,
 * as they arrive, the SIP, EPF and goals. The figure at the top is what all of it takes out
 * of each month before a rupee is spent.
 */
@Composable
fun TrackersScreen(
    onBack: () -> Unit,
    onLoan: (Long) -> Unit,
    onAddLoan: () -> Unit,
    onCardBill: () -> Unit,
    onNetWorth: () -> Unit,
    onLending: () -> Unit,
) {
    val appContainer = container()
    val viewModel: TrackersViewModel = viewModel(factory = factoryOf { TrackersViewModel(appContainer) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current

    MoneyScreen(washAtX = 0.18f) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            BackBar(back = "Accounts", title = "Trackers", onBack = onBack)

            Caption("Committed before you spend a rupee", Modifier.gutter().padding(top = 24.dp))
            Spacer(Modifier.height(8.dp))
            Text(whole(state.committedMinor), style = type.figure, color = palette.ink, modifier = Modifier.gutter())
            Text(
                "the EMI, the SIP, the bills and the FD move, every month, whatever else happens",
                style = type.footnote,
                color = palette.dim,
                modifier = Modifier.gutter().padding(top = 10.dp, end = 24.dp),
            )

            Spacer(Modifier.height(22.dp))
            Rule()

            state.loans.forEachIndexed { index, line ->
                if (index > 0) Spacer(Modifier.height(15.dp))
                TrackRow(
                    name = line.loan.name,
                    amount = whole(line.standing.outstandingMinor),
                    suffix = "left",
                    fraction = if (line.loan.months > 0) line.standing.paymentsMade.toFloat() / line.loan.months else 0f,
                    trackColor = palette.accent,
                    sub = buildString {
                        append("${line.standing.paymentsMade} of ${line.loan.months} EMIs paid")
                        append(" · ${Money.format(line.loan.emiMinor)} on the ${ordinalDay(line.loan.emiDay)}")
                        line.clearsIn?.let { append(" · clears ${it.format(monthYear)}") } ?: append(" · cleared")
                    },
                    onClick = { onLoan(line.loan.id) },
                    divider = index > 0,
                )
            }

            state.card?.let { card ->
                if (state.loans.isNotEmpty()) Spacer(Modifier.height(15.dp))
                TrackRow(
                    name = "This month’s card bill",
                    amount = Money.format(card.spentThisCycleMinor),
                    amountColor = palette.owed,
                    suffix = "so far",
                    fraction = card.limitMinor?.takeIf { it > 0 }
                        ?.let { card.spentThisCycleMinor.toFloat() / it } ?: 0f,
                    trackColor = palette.owed,
                    sub = "statement on the ${ordinalDay(card.statementDay)} · due the ${ordinalDay(card.dueDay)} · " +
                        if (card.covered) "the money for it is there" else "the money for it isn’t there yet",
                    onClick = onCardBill,
                    divider = state.loans.isNotEmpty(),
                )
            }

            if (state.loans.isNotEmpty() || state.card != null) Spacer(Modifier.height(16.dp))
            Rule(faint = true)
            LedgerRow(
                name = if (state.loans.isEmpty()) "Add a loan" else "Add another loan",
                sub = "the EMI, what is left and when it clears",
                flagged = state.loans.isEmpty() && state.loaded,
                onClick = onAddLoan,
            )

            state.netWorth?.let { worth ->
                Rule(faint = true)
                FigureRow(
                    name = "Net worth",
                    sub = "everything you own, less what you owe",
                    amount = whole(worth.totalMinor),
                    amountColor = if (worth.totalMinor < 0) palette.owed else palette.ink,
                    change = worth.changeThisMonthMinor?.let { wholeSigned(it) },
                    changeColor = if ((worth.changeThisMonthMinor ?: 0) >= 0) palette.good else palette.owed,
                    onClick = onNetWorth,
                )
            }
            Rule(faint = true)
            FigureRow(
                name = "Lent to friends",
                sub = if (state.lent.people == 0) {
                    "nobody owes you right now"
                } else {
                    "${Lending.people(state.lent.people)} · oldest ${state.lent.oldestDays ?: 0} days"
                },
                amount = Money.format(state.lent.outMinor),
                onClick = onLending,
            )

            Rule()
            Caption("Not built yet", Modifier.gutter().padding(top = 16.dp))
            Text(
                "SIP · EPF · goals · FD and RD maturity ladder · insurance premiums · " +
                    "subscriptions that renew · tax saving against the 80C limit",
                style = type.footnote,
                color = palette.faint,
                modifier = Modifier.gutter().padding(top = 9.dp, end = 12.dp),
            )
            Spacer(Modifier.height(40.dp))
        }
    }
}

/** A tracker with a bar: name and figure on one line, the bar, then the facts behind it. */
@Composable
private fun TrackRow(
    name: String,
    amount: String,
    suffix: String,
    fraction: Float,
    trackColor: Color,
    sub: String,
    onClick: () -> Unit,
    divider: Boolean,
    amountColor: Color? = null,
) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        if (divider) Rule(faint = true)
        Row(
            Modifier.fillMaxWidth().gutter().padding(top = if (divider) 17.dp else 15.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(name, style = type.row, color = palette.ink, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = amountColor ?: palette.ink)) { append(amount) }
                    withStyle(SpanStyle(color = palette.faint)) { append(" $suffix") }
                },
                style = type.rowAmount,
            )
        }
        Track(fraction = fraction.coerceIn(0f, 1f), color = trackColor, modifier = Modifier.gutter().padding(top = 10.dp))
        Text(sub, style = type.caption, color = palette.faint, modifier = Modifier.gutter().padding(top = 7.dp))
    }
}

/** A tracker without a bar: name and a line under it, the figure and its change on the right. */
@Composable
private fun FigureRow(
    name: String,
    sub: String,
    amount: String,
    onClick: () -> Unit,
    amountColor: Color? = null,
    change: String? = null,
    changeColor: Color? = null,
) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).gutter().padding(vertical = 16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = type.row, color = palette.ink)
            Text(sub, style = type.caption, color = palette.faint, modifier = Modifier.padding(top = 3.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(amount, style = type.rowAmount, color = amountColor ?: palette.ink)
            if (change != null) {
                Text(change, style = type.caption, color = changeColor ?: palette.good, modifier = Modifier.padding(top = 3.dp))
            }
        }
    }
}

/** The bar at the top of a tracker screen: where Back goes, and what this screen is. */
@Composable
internal fun BackBar(back: String, title: String, onBack: () -> Unit, action: String? = null, onAction: () -> Unit = {}) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Row(
        Modifier.fillMaxWidth().gutter().padding(top = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("‹  $back", style = type.secondary, color = palette.dim, modifier = Modifier.weight(1f).clickable(onClick = onBack))
        Caption(title)
        Row(Modifier.weight(1f)) {
            Spacer(Modifier.weight(1f))
            if (action != null) {
                Text(action, style = type.secondary, color = palette.dim, modifier = Modifier.clickable(onClick = onAction))
            }
        }
    }
}

internal fun ordinalDay(day: Int): String {
    val suffix = when {
        day % 100 in 11..13 -> "th"
        day % 10 == 1 -> "st"
        day % 10 == 2 -> "nd"
        day % 10 == 3 -> "rd"
        else -> "th"
    }
    return "$day$suffix"
}

/**
 * A tracker's summary figure, to the nearest rupee. The maths behind a loan or net worth runs
 * in paise, but "₹1,05,250.63 still to repay" is false precision on a figure that is an estimate.
 */
internal fun whole(minor: Long): String = Money.format(Math.floorDiv(minor + 50, 100L) * 100)

internal fun wholeSigned(minor: Long): String = Money.formatSigned(Math.floorDiv(minor + 50, 100L) * 100)
