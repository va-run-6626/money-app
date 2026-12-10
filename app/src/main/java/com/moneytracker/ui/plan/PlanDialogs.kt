package com.moneytracker.ui.plan

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.moneytracker.data.local.BillEntity
import com.moneytracker.data.local.DayTypeEntity
import com.moneytracker.data.local.PlannedMoveEntity
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.BillSchedule
import com.moneytracker.domain.model.MoveAnchor
import com.moneytracker.domain.model.MoveKind
import com.moneytracker.domain.model.SalaryMode
import com.moneytracker.ui.common.SectionTitle
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.factoryOf
import com.moneytracker.ui.common.label
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

internal fun plainAmount(minor: Long): String =
    if (minor == 0L) "" else Money.format(minor, withSymbol = false).replace(",", "")

internal fun billSummary(bill: BillEntity): String = buildString {
    when (bill.schedule) {
        BillSchedule.DAY_OF_MONTH -> append("day ${bill.dayOfMonth ?: 1} of each month")
        BillSchedule.EVERY_N_DAYS -> append("every ${bill.everyNDays ?: 0} days")
    }
    if (!bill.peakMonths.isNullOrBlank() && bill.peakAmountMinor != null) {
        append(" · ${Money.format(bill.peakAmountMinor)} in months ${bill.peakMonths}")
    }
    if (!bill.enabled) append(" · off")
}

internal fun moveSummary(move: PlannedMoveEntity): String = buildString {
    append(move.moveKind.label())
    append(" · ")
    when (move.anchor) {
        MoveAnchor.FIXED_DAY -> {
            append("day ${move.dayOfMonth}")
            if (move.shiftSundayToMonday) append(" (Mon if Sun)")
        }
        MoveAnchor.ON_SALARY_DAY -> append("on salary day")
        MoveAnchor.SALARY_PLUS_DAYS -> append("salary + ${move.offsetDays}d")
    }
}

@Composable
internal fun DayTypeDialog(
    dayType: DayTypeEntity?,
    onDismiss: () -> Unit,
    onSave: (DayTypeEntity) -> Unit,
) {
    var name by remember { mutableStateOf(dayType?.name.orEmpty()) }
    var amount by remember { mutableStateOf(dayType?.let { plainAmount(it.amountMinor) }.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (dayType == null) "New day type" else "Edit day type") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Daily budget (₹)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val minor = Money.parse(amount) ?: 0
                if (name.isNotBlank()) {
                    onSave(DayTypeEntity(id = dayType?.id ?: 0, name = name.trim(), amountMinor = minor))
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun BillDialog(bill: BillEntity?, onDismiss: () -> Unit, onSave: (BillEntity) -> Unit) {
    var name by remember { mutableStateOf(bill?.name.orEmpty()) }
    var amount by remember { mutableStateOf(bill?.let { plainAmount(it.amountMinor) }.orEmpty()) }
    var schedule by remember { mutableStateOf(bill?.schedule ?: BillSchedule.DAY_OF_MONTH) }
    var day by remember { mutableStateOf(bill?.dayOfMonth?.toString().orEmpty()) }
    var everyN by remember { mutableStateOf(bill?.everyNDays?.toString().orEmpty()) }
    var peakAmount by remember {
        mutableStateOf(bill?.peakAmountMinor?.let { plainAmount(it) }.orEmpty())
    }
    var peakMonths by remember { mutableStateOf(bill?.peakMonths.orEmpty()) }
    var enabled by remember { mutableStateOf(bill?.enabled ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (bill == null) "New bill" else "Edit bill") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Amount (₹)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = schedule == BillSchedule.DAY_OF_MONTH,
                        onClick = { schedule = BillSchedule.DAY_OF_MONTH },
                        label = { Text("Day of month") },
                    )
                    FilterChip(
                        selected = schedule == BillSchedule.EVERY_N_DAYS,
                        onClick = { schedule = BillSchedule.EVERY_N_DAYS },
                        label = { Text("Every N days") },
                    )
                }
                if (schedule == BillSchedule.DAY_OF_MONTH) {
                    OutlinedTextField(
                        value = day,
                        onValueChange = { day = it.filter(Char::isDigit) },
                        label = { Text("Day of month (31 means last)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                } else {
                    OutlinedTextField(
                        value = everyN,
                        onValueChange = { everyN = it.filter(Char::isDigit) },
                        label = { Text("Every how many days") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
                OutlinedTextField(
                    value = peakAmount,
                    onValueChange = { peakAmount = it },
                    label = { Text("Peak month amount (₹, optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(
                    value = peakMonths,
                    onValueChange = { peakMonths = it },
                    label = { Text("Peak months, e.g. 4,5,6") },
                    singleLine = true,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Active", modifier = Modifier.weight(1f))
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isBlank()) return@TextButton
                onSave(
                    BillEntity(
                        id = bill?.id ?: 0,
                        name = name.trim(),
                        amountMinor = Money.parse(amount) ?: 0,
                        accountId = bill?.accountId,
                        schedule = schedule,
                        dayOfMonth = day.toIntOrNull(),
                        everyNDays = everyN.toIntOrNull(),
                        anchorAt = bill?.anchorAt ?: MoneyClock.now(),
                        peakAmountMinor = Money.parse(peakAmount),
                        peakMonths = peakMonths.trim().ifEmpty { null },
                        enabled = enabled,
                    ),
                )
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun MoveDialog(
    move: PlannedMoveEntity?,
    accountNames: Map<Long, String>,
    accountIds: List<Long>,
    onDismiss: () -> Unit,
    onSave: (PlannedMoveEntity) -> Unit,
) {
    var label by remember { mutableStateOf(move?.label.orEmpty()) }
    var amount by remember { mutableStateOf(move?.let { plainAmount(it.amountMinor) }.orEmpty()) }
    var kind by remember { mutableStateOf(move?.moveKind ?: MoveKind.HUB_TO_SPEND) }
    var anchor by remember { mutableStateOf(move?.anchor ?: MoveAnchor.ON_SALARY_DAY) }
    var day by remember { mutableStateOf(move?.dayOfMonth?.toString() ?: "1") }
    var offset by remember { mutableStateOf(move?.offsetDays?.toString() ?: "0") }
    var useFullCardOwed by remember { mutableStateOf(move?.useFullCardOwed ?: false) }
    var shiftSunday by remember { mutableStateOf(move?.shiftSundayToMonday ?: false) }
    var from by remember { mutableStateOf(move?.fromAccountId) }
    var to by remember { mutableStateOf(move?.toAccountId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (move == null) "New planned move" else "Edit planned move") },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Name, e.g. Pay card bill or SIP") },
                    singleLine = true,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MoveKind.entries.forEach { option ->
                        FilterChip(
                            selected = option == kind,
                            onClick = { kind = option },
                            label = { Text(option.label()) },
                        )
                    }
                }
                if (kind == MoveKind.CARD_PAYMENT) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Pay full current card owed", modifier = Modifier.weight(1f))
                        Switch(checked = useFullCardOwed, onCheckedChange = { useFullCardOwed = it })
                    }
                }
                if (!useFullCardOwed || kind != MoveKind.CARD_PAYMENT) {
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text("Amount (₹)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
                Text("When", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = anchor == MoveAnchor.ON_SALARY_DAY,
                        onClick = { anchor = MoveAnchor.ON_SALARY_DAY },
                        label = { Text("On salary day") },
                    )
                    FilterChip(
                        selected = anchor == MoveAnchor.FIXED_DAY,
                        onClick = { anchor = MoveAnchor.FIXED_DAY },
                        label = { Text("Fixed day") },
                    )
                    FilterChip(
                        selected = anchor == MoveAnchor.SALARY_PLUS_DAYS,
                        onClick = { anchor = MoveAnchor.SALARY_PLUS_DAYS },
                        label = { Text("Salary + N days") },
                    )
                }
                when (anchor) {
                    MoveAnchor.FIXED_DAY -> {
                        OutlinedTextField(
                            value = day,
                            onValueChange = { day = it.filter(Char::isDigit) },
                            label = { Text("Day of month") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Shift Sunday to Monday", modifier = Modifier.weight(1f))
                            Switch(checked = shiftSunday, onCheckedChange = { shiftSunday = it })
                        }
                    }
                    MoveAnchor.SALARY_PLUS_DAYS -> {
                        OutlinedTextField(
                            value = offset,
                            onValueChange = { offset = it.filter(Char::isDigit) },
                            label = { Text("Days after salary") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                    }
                    MoveAnchor.ON_SALARY_DAY -> Unit
                }
                Text("From", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    accountIds.forEach { id ->
                        FilterChip(
                            selected = from == id,
                            onClick = { from = id },
                            label = { Text(accountNames[id].orEmpty()) },
                        )
                    }
                }
                Text("To", style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    accountIds.forEach { id ->
                        FilterChip(
                            selected = to == id,
                            onClick = { to = id },
                            label = { Text(accountNames[id].orEmpty()) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (label.isBlank()) return@TextButton
                onSave(
                    PlannedMoveEntity(
                        id = move?.id ?: 0,
                        label = label.trim(),
                        moveKind = kind,
                        amountMinor = Money.parse(amount) ?: 0,
                        dayOfMonth = day.toIntOrNull()?.coerceIn(1, 31) ?: 1,
                        anchor = anchor,
                        offsetDays = offset.toIntOrNull()?.coerceIn(0, 28) ?: 0,
                        useFullCardOwed = kind == MoveKind.CARD_PAYMENT && useFullCardOwed,
                        shiftSundayToMonday = anchor == MoveAnchor.FIXED_DAY && shiftSunday,
                        fromAccountId = from,
                        toAccountId = to,
                        enabled = true,
                    ),
                )
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
