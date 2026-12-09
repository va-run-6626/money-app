package com.moneytracker.ui.activity

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.TxKind
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.daySpendMinor
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.common.txAmount
import com.moneytracker.ui.common.txAmountColor
import com.moneytracker.ui.common.txSub
import com.moneytracker.ui.common.txTitle
import com.moneytracker.ui.common.txTitleColor
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.LedgerRow
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.TextTabs
import com.moneytracker.ui.design.gutter
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val dayFormat = DateTimeFormatter.ofPattern("EEEE, d MMMM")
private val monthFormat = DateTimeFormatter.ofPattern("MMMM")

/** The ledger itself: every payment, newest first, grouped by the day it happened. */
@Composable
fun ActivityScreen(onEdit: (Long) -> Unit) {
    val container = container()
    val viewModel: ActivityViewModel = viewModel(factory = factoryOf { ActivityViewModel(container) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current

    var query by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableIntStateOf(0) }

    val filtered = state.transactions.filter { tx -> matchesTab(tx, tab) && matchesQuery(tx, query) }
    val today = MoneyClock.dateOf(MoneyClock.now())
    val rows = buildRows(filtered, today)

    MoneyScreen(washAtX = 0.5f, wash = false) {
        Row(
            Modifier.fillMaxWidth().gutter().padding(top = 22.dp, bottom = 16.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text("Activity", style = type.title, color = palette.ink, modifier = Modifier.weight(1f))
            Text(
                today.format(monthFormat),
                style = type.secondary,
                color = palette.muted,
            )
        }

        SearchLine(query = query, onQueryChange = { query = it })

        Row(Modifier.gutter().padding(top = 16.dp)) {
            TextTabs(
                labels = listOf(
                    "All",
                    if (state.needsCategory > 0) "Needs a category ${state.needsCategory}" else "Needs a category",
                    "Moves",
                    "In",
                ),
                selected = tab,
                onSelect = { tab = it },
                spacing = 18.dp,
            )
        }
        Rule()

        if (rows.isEmpty()) {
            Text(
                if (state.loaded) "Nothing here yet." else "",
                style = type.secondary,
                color = palette.faint,
                modifier = Modifier.gutter().padding(top = 22.dp),
            )
        }

        LazyColumn(Modifier.fillMaxSize()) {
            items(rows.size) { index ->
                when (val row = rows[index]) {
                    is Row.Day -> DayHeader(row, index == 0)
                    is Row.Entry -> LedgerRow(
                        name = txTitle(row.tx),
                        sub = txSub(row.tx, state.accounts.mapValues { it.value.name }),
                        amount = txAmount(row.tx),
                        nameColor = txTitleColor(row.tx),
                        subColor = if (row.tx.needsCategory) palette.accentQuiet else palette.dim,
                        amountColor = txAmountColor(row.tx),
                        flagged = row.tx.needsCategory,
                        onClick = { onEdit(row.tx.id) },
                    )
                }
            }
            items(1) { Spacer(Modifier.height(104.dp)) }
        }
    }
}

@Composable
private fun DayHeader(day: Row.Day, first: Boolean) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Column {
        if (!first) {
            Spacer(Modifier.height(8.dp))
            Rule()
        }
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth().gutter().padding(top = 17.dp, bottom = 3.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Caption(day.label, Modifier.weight(1f))
            if (day.spentMinor > 0) {
                Text(
                    "−" + Money.format(day.spentMinor),
                    style = type.footnote,
                    color = palette.dim,
                )
            }
        }
    }
}

/** A line, not a box. */
@Composable
private fun SearchLine(query: String, onQueryChange: (String) -> Unit) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Column(Modifier.gutter()) {
        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(13.dp)) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    drawCircle(
                        color = palette.dim,
                        radius = size.width * 0.33f,
                        center = androidx.compose.ui.geometry.Offset(size.width * 0.42f, size.height * 0.42f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2.dp.toPx()),
                    )
                    drawLine(
                        color = palette.dim,
                        start = androidx.compose.ui.geometry.Offset(size.width * 0.68f, size.height * 0.68f),
                        end = androidx.compose.ui.geometry.Offset(size.width, size.height),
                        strokeWidth = 1.2.dp.toPx(),
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.weight(1f),
                textStyle = type.row.copy(color = palette.ink),
                singleLine = true,
                cursorBrush = SolidColor(palette.accent),
                decorationBox = { inner ->
                    Box {
                        if (query.isEmpty()) {
                            Text(
                                "Search a payee, a note, an amount",
                                style = type.row,
                                color = palette.faint,
                            )
                        }
                        inner()
                    }
                },
            )
            if (query.isNotEmpty()) {
                Text(
                    "Clear",
                    style = type.footnote,
                    color = palette.dim,
                    modifier = Modifier.clickable { onQueryChange("") },
                )
            }
        }
        Spacer(Modifier.height(11.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.hairline))
    }
}

/* ------------------------------------------------------------------ the list */

private sealed interface Row {
    data class Day(val label: String, val spentMinor: Long) : Row
    data class Entry(val tx: TransactionEntity) : Row
}

private fun buildRows(transactions: List<TransactionEntity>, today: LocalDate): List<Row> {
    if (transactions.isEmpty()) return emptyList()
    val byDay = transactions
        .sortedByDescending { it.occurredAt }
        .groupBy { MoneyClock.dateOf(it.occurredAt) }
    val out = mutableListOf<Row>()
    byDay.forEach { (date, rows) ->
        out += Row.Day(label = dayLabel(date, today), spentMinor = daySpendMinor(rows))
        rows.forEach { out += Row.Entry(it) }
    }
    return out
}

private fun dayLabel(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> date.format(dayFormat)
}

private fun matchesTab(tx: TransactionEntity, tab: Int): Boolean = when (tab) {
    1 -> tx.needsCategory
    2 -> tx.kind == TxKind.MOVE
    3 -> tx.inflow && (tx.kind == TxKind.MONEY_IN || tx.kind == TxKind.PASS_THROUGH)
    else -> true
}

private fun matchesQuery(tx: TransactionEntity, query: String): Boolean {
    val q = query.trim()
    if (q.isEmpty()) return true
    return txTitle(tx).contains(q, ignoreCase = true) ||
        tx.note?.contains(q, ignoreCase = true) == true ||
        tx.counterparty?.contains(q, ignoreCase = true) == true ||
        Money.format(tx.amountMinor, withSymbol = false).contains(q)
}
