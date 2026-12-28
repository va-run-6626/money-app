package com.moneytracker.ui.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.data.local.BillEntity
import com.moneytracker.data.local.DayTypeEntity
import com.moneytracker.data.local.PlannedMoveEntity
import com.moneytracker.domain.Money
import com.moneytracker.domain.model.SalaryMode
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.SerifInput
import com.moneytracker.ui.design.TextTabs
import com.moneytracker.ui.design.gutter

/**
 * The plan: what a day costs, what repeats, and what always moves. It is read far more often
 * than it is changed, so it reads as a statement of how your month works rather than a form —
 * every line is editable, but nothing looks like a field until you touch it.
 */
@Composable
fun PlanSettingsScreen(onBack: () -> Unit) {
    val appContainer = container()
    val vm: PlanSettingsViewModel = viewModel(factory = factoryOf { PlanSettingsViewModel(appContainer) })
    val settings by vm.settings.collectAsStateWithLifecycle()
    val dayTypes by vm.dayTypes.collectAsStateWithLifecycle()
    val weekdays by vm.weekdays.collectAsStateWithLifecycle()
    val bills by vm.bills.collectAsStateWithLifecycle()
    val moves by vm.moves.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val planned by vm.plannedThisMonthMinor.collectAsStateWithLifecycle()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current

    var salary by remember { mutableStateOf("") }
    var salaryMode by remember { mutableStateOf(SalaryMode.FIXED) }
    var salaryDay by remember { mutableStateOf("") }
    var windowStart by remember { mutableStateOf("") }
    var windowEnd by remember { mutableStateOf("") }
    var funPerMonth by remember { mutableStateOf("") }

    LaunchedEffect(settings) {
        settings?.let {
            if (salary.isBlank()) salary = plainAmount(it.netSalaryMinor)
            salaryMode = it.salaryMode
            if (salaryDay.isBlank()) salaryDay = it.salaryDay.toString()
            if (windowStart.isBlank()) windowStart = it.salaryWindowStart.toString()
            if (windowEnd.isBlank()) windowEnd = it.salaryWindowEnd.toString()
            if (funPerMonth.isBlank()) funPerMonth = plainAmount(it.funPerMonthMinor)
        }
    }

    fun persist() {
        vm.saveSettings(
            netSalaryMinor = Money.parse(salary) ?: 0L,
            salaryDay = salaryDay.toIntOrNull() ?: 1,
            salaryMode = salaryMode,
            salaryWindowStart = windowStart.toIntOrNull() ?: 1,
            salaryWindowEnd = windowEnd.toIntOrNull() ?: 1,
            funPerMonthMinor = Money.parse(funPerMonth) ?: 0L,
        )
    }

    var editingDayType by remember { mutableStateOf<DayTypeEntity?>(null) }
    var newDayType by remember { mutableStateOf(false) }
    var editingBill by remember { mutableStateOf<BillEntity?>(null) }
    var newBill by remember { mutableStateOf(false) }
    var editingMove by remember { mutableStateOf<PlannedMoveEntity?>(null) }
    var newMove by remember { mutableStateOf(false) }

    MoneyScreen(washAtX = 0.2f) {
        Column(Modifier.verticalScroll(rememberScrollState())) {

            Row(
                Modifier.fillMaxWidth().gutter().padding(top = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Settings",
                    style = type.secondary,
                    color = palette.dim,
                    modifier = Modifier.weight(1f).clickable(onClick = onBack),
                )
                Caption("The plan")
                Spacer(Modifier.weight(1f))
            }

            Spacer(Modifier.height(22.dp))
            Caption("Planned to go out this month", Modifier.gutter())
            Spacer(Modifier.height(7.dp))
            Text(
                Money.format(planned),
                style = type.figure,
                color = palette.ink,
                modifier = Modifier.gutter(),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "day types, bills and the fun pot, across the real calendar",
                style = type.footnote,
                color = palette.faint,
                modifier = Modifier.gutter(),
            )

            Spacer(Modifier.height(20.dp))
            Rule()

            /* ------------------------------------------------------- the month */
            Caption("The month", Modifier.gutter().padding(top = 16.dp))
            EditRow("What you are paid") {
                SerifInput(
                    value = salary,
                    onValueChange = { salary = it; persist() },
                    placeholder = "0",
                    style = type.row,
                )
            }
            Rule(faint = true)
            Row(Modifier.gutter().padding(top = 14.dp)) {
                TextTabs(
                    labels = listOf("A fixed day", "A window of days"),
                    selected = if (salaryMode == SalaryMode.FIXED) 0 else 1,
                    onSelect = {
                        salaryMode = if (it == 0) SalaryMode.FIXED else SalaryMode.WINDOW
                        persist()
                    },
                )
            }
            if (salaryMode == SalaryMode.FIXED) {
                EditRow("Salary lands on") {
                    SerifInput(
                        value = salaryDay,
                        onValueChange = { salaryDay = it; persist() },
                        placeholder = "1",
                        prefix = null,
                        style = type.row,
                    )
                }
            } else {
                EditRow("Somewhere between") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SerifInput(
                            value = windowStart,
                            onValueChange = { windowStart = it; persist() },
                            placeholder = "1",
                            prefix = null,
                            style = type.row,
                        )
                        Text(
                            "  and  ",
                            style = type.secondary,
                            color = palette.faint,
                        )
                        SerifInput(
                            value = windowEnd,
                            onValueChange = { windowEnd = it; persist() },
                            placeholder = "7",
                            prefix = null,
                            style = type.row,
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Rule()

            /* -------------------------------------------- what a day costs */
            Caption("What a day costs", Modifier.gutter().padding(top = 16.dp))
            dayTypes.forEach { dayType ->
                Rule(faint = true)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { editingDayType = dayType }
                        .gutter()
                        .padding(vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .width(14.dp)
                            .height(2.dp)
                            .background(dayTypeColour(dayType, dayTypes, palette)),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(dayType.name, style = type.row, color = palette.ink, modifier = Modifier.weight(1f))
                    Text(Money.format(dayType.amountMinor), style = type.row, color = palette.muted)
                    Remove { vm.deleteDayType(dayType) }
                }
            }
            if (dayTypes.isEmpty()) {
                Text(
                    "No day types yet — without them the app has no line to measure you against.",
                    style = type.footnote,
                    color = palette.faint,
                    modifier = Modifier.gutter().padding(top = 12.dp),
                )
            }
            Text(
                "+  Add a kind of day",
                style = type.secondary,
                color = palette.accent,
                modifier = Modifier.gutter().clickable { newDayType = true }.padding(top = 16.dp),
            )

            if (dayTypes.isNotEmpty()) {
                Spacer(Modifier.height(20.dp))
                WeekdayStrip(
                    dayTypes = dayTypes,
                    mapping = weekdays.associate { it.weekday to it.dayTypeId },
                    onCycle = { weekday, next -> vm.mapWeekday(weekday, next) },
                )
            }

            Spacer(Modifier.height(20.dp))
            Rule()

            /* ----------------------------------------------------------- pots */
            Caption("Pots", Modifier.gutter().padding(top = 16.dp))
            EditRow("Fun, each month") {
                SerifInput(
                    value = funPerMonth,
                    onValueChange = { funPerMonth = it; persist() },
                    placeholder = "0",
                    style = type.row,
                )
            }
            Text(
                "whatever is left of it rolls into next month",
                style = type.footnote,
                color = palette.faint,
                modifier = Modifier.gutter().padding(top = 2.dp),
            )

            Spacer(Modifier.height(18.dp))
            Rule()

            /* ---------------------------------------------------------- bills */
            Caption("Bills that repeat", Modifier.gutter().padding(top = 16.dp))
            bills.forEach { bill ->
                Rule(faint = true)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { editingBill = bill }
                        .gutter()
                        .padding(vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            bill.name,
                            style = type.row,
                            color = if (bill.enabled) palette.ink else palette.faint,
                        )
                        Text(billSummary(bill), style = type.footnote, color = palette.faint)
                    }
                    Text(
                        Money.format(bill.amountMinor),
                        style = type.row,
                        color = if (bill.enabled) palette.muted else palette.faint,
                    )
                    Remove { vm.deleteBill(bill) }
                }
            }
            Text(
                "+  Add a bill",
                style = type.secondary,
                color = palette.accent,
                modifier = Modifier.gutter().clickable { newBill = true }.padding(top = 16.dp),
            )

            Spacer(Modifier.height(18.dp))
            Rule()

            /* ---------------------------------------------------------- moves */
            Caption("Moves you always make", Modifier.gutter().padding(top = 16.dp))
            moves.forEach { move ->
                Rule(faint = true)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { editingMove = move }
                        .gutter()
                        .padding(vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            move.label,
                            style = type.row,
                            color = if (move.enabled) palette.ink else palette.faint,
                        )
                        Text(moveSummary(move), style = type.footnote, color = palette.faint)
                    }
                    Text(
                        Money.format(move.amountMinor),
                        style = type.row,
                        color = if (move.enabled) palette.muted else palette.faint,
                    )
                    Remove { vm.deleteMove(move) }
                }
            }
            Text(
                "+  Add a move",
                style = type.secondary,
                color = palette.accent,
                modifier = Modifier.gutter().clickable { newMove = true }.padding(top = 16.dp),
            )

            Spacer(Modifier.height(40.dp))
        }
    }

    if (editingDayType != null || newDayType) {
        DayTypeDialog(
            dayType = editingDayType,
            onDismiss = { editingDayType = null; newDayType = false },
            onSave = { vm.saveDayType(it); editingDayType = null; newDayType = false },
        )
    }
    if (editingBill != null || newBill) {
        BillDialog(
            bill = editingBill,
            onDismiss = { editingBill = null; newBill = false },
            onSave = { vm.saveBill(it); editingBill = null; newBill = false },
        )
    }
    if (editingMove != null || newMove) {
        MoveDialog(
            move = editingMove,
            accountNames = accounts.associate { it.id to it.name },
            accountIds = accounts.map { it.id },
            onDismiss = { editingMove = null; newMove = false },
            onSave = { vm.saveMove(it); editingMove = null; newMove = false },
        )
    }
}

/** Quiet enough not to invite a mis-tap, present enough that nothing is a one-way door. */
@Composable
private fun Remove(onClick: () -> Unit) {
    val palette = LocalMoney.current
    Text(
        "Remove",
        style = LocalMoneyType.current.footnote,
        color = palette.faint,
        modifier = Modifier.clickable(onClick = onClick).padding(start = 14.dp, top = 4.dp, bottom = 4.dp),
    )
}

/** A label on the left, something you can type into on the right. */
@Composable
private fun EditRow(label: String, field: @Composable () -> Unit) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    Row(
        Modifier.fillMaxWidth().gutter().padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = type.secondary, color = palette.dim, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        field()
    }
}

/**
 * The week, as seven marks. Tapping a day moves it to the next kind of day and round to none,
 * which is quicker than any menu and shows the whole shape of a week at once.
 */
@Composable
private fun WeekdayStrip(
    dayTypes: List<DayTypeEntity>,
    mapping: Map<Int, Long?>,
    onCycle: (weekday: Int, next: Long?) -> Unit,
) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    val letters = listOf("M", "T", "W", "T", "F", "S", "S")
    Column(Modifier.gutter()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            letters.forEachIndexed { index, letter ->
                val weekday = index + 1
                val current = mapping[weekday]
                val dayType = dayTypes.firstOrNull { it.id == current }
                Column(
                    Modifier
                        .weight(1f)
                        .clickable { onCycle(weekday, nextDayType(current, dayTypes)) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(letter, style = type.secondary, color = palette.muted)
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(
                                if (dayType != null) {
                                    dayTypeColour(dayType, dayTypes, palette)
                                } else {
                                    palette.trackBase
                                },
                            ),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        dayType?.let { Money.format(it.amountMinor, withSymbol = false) } ?: "—",
                        style = type.caption,
                        color = palette.faint,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        Text(
            "tap a day to change what it costs · a day with no mark plans nothing",
            style = type.footnote,
            color = palette.faint,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

private fun nextDayType(current: Long?, dayTypes: List<DayTypeEntity>): Long? {
    if (dayTypes.isEmpty()) return null
    val index = dayTypes.indexOfFirst { it.id == current }
    return if (index + 1 >= dayTypes.size) null else dayTypes[index + 1].id
}

/** Gold marks the dearest kind of day; the rest are ink, so the week reads at a glance. */
@Composable
private fun dayTypeColour(
    dayType: DayTypeEntity,
    all: List<DayTypeEntity>,
    palette: com.moneytracker.ui.design.MoneyPalette,
) = if (all.maxByOrNull { it.amountMinor }?.id == dayType.id) palette.accent else palette.inkSoft
