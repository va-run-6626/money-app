package com.moneytracker.ui.quickadd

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.moneytracker.data.local.AccountEntity
import com.moneytracker.data.local.TransactionEntity
import com.moneytracker.data.repo.StateKeys
import com.moneytracker.domain.Money
import com.moneytracker.domain.MoneyClock
import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.IncomeKind
import com.moneytracker.domain.model.TxKind
import com.moneytracker.domain.model.TxSource
import com.moneytracker.ui.common.container
import com.moneytracker.ui.common.formatTime
import com.moneytracker.ui.common.label
import com.moneytracker.ui.design.Caption
import com.moneytracker.ui.design.LocalMoney
import com.moneytracker.ui.design.LocalMoneyType
import com.moneytracker.ui.design.MoneyScreen
import com.moneytracker.ui.design.PrimaryButton
import com.moneytracker.ui.design.QuietButton
import com.moneytracker.ui.design.Rule
import com.moneytracker.ui.design.TextTabs
import com.moneytracker.ui.design.gutter
import kotlinx.coroutines.launch

/** Amounts worth one tap, because most daily spending is small and round. */
private val QUICK_AMOUNTS = listOf(20L, 50L, 100L, 200L, 500L)

/** A payment this close to one already recorded, for the same account and amount, is suspicious. */
private const val DUPLICATE_WINDOW_MS = 90 * 60 * 1000L

/** How far back to look for the payees worth offering as one tap. */
private const val MEMORY_WINDOW_MS = 60L * 24 * 60 * 60 * 1000

/** A payee you have paid before, and what you usually pay them. */
private data class Regular(val payee: String, val amountMinor: Long)

/**
 * The fastest way in: three taps and no keyboard. There is no date field and no category menu,
 * because both can be guessed and neither is worth the seconds it would cost every single day.
 */
@Composable
fun QuickAddScreen(
    suggestedAccountId: Long?,
    suggestedTime: Long?,
    onClose: () -> Unit,
    inflow: Boolean = false,
    /** Opens the full form, for the entries quick add deliberately cannot express. */
    onMore: (() -> Unit)? = null,
    /** Who was paid, when the caller already knows: the app the nudge asked about. */
    suggestedPayee: String? = null,
) {
    val appContainer = container()
    val scope = rememberCoroutineScope()
    val palette = LocalMoney.current
    val type = LocalMoneyType.current

    val accounts by produceState(initialValue = emptyList<AccountEntity>()) {
        val all = appContainer.accounts.activeNow().filter { it.type != AccountType.DEPOSIT }
        // The accounts you said you spend from, in the order you picked them, first.
        val preferred = appContainer.state.get(StateKeys.QUICK_ADD_ACCOUNTS)
            ?.split(',')
            ?.mapNotNull { it.trim().toLongOrNull() }
            .orEmpty()
        value = all.sortedBy { account ->
            val index = preferred.indexOf(account.id)
            if (index >= 0) index else preferred.size + account.sortOrder
        }
    }

    val regulars by produceState(initialValue = emptyList<Regular>()) {
        val now = MoneyClock.now()
        value = appContainer.transactions
            .monthWindow(now - MEMORY_WINDOW_MS, now)
            .filter { it.kind == TxKind.SPENDING && !it.counterparty.isNullOrBlank() }
            .groupBy { it.counterparty!!.trim() }
            .entries
            .sortedByDescending { it.value.size }
            .take(3)
            .map { (payee, rows) ->
                val usual = rows.groupBy { it.amountMinor }.maxByOrNull { it.value.size }!!.key
                Regular(payee, usual)
            }
    }

    var digits by remember { mutableStateOf("") }
    var accountId by remember { mutableStateOf(suggestedAccountId) }
    var group by remember { mutableStateOf(CategoryGroup.DAILY) }
    var payee by remember { mutableStateOf(suggestedPayee) }
    var duplicate by remember { mutableStateOf<TransactionEntity?>(null) }
    var saving by remember { mutableStateOf(false) }
    /** How many days back this entry is. Missing a day and catching up is the common case. */
    var daysBack by remember { mutableIntStateOf(0) }

    val occurredAt = suggestedTime ?: (MoneyClock.now() - daysBack * 86_400_000L)
    val minor = Money.parse(digits)
    val account = accounts.firstOrNull { it.id == accountId } ?: accounts.firstOrNull()

    LaunchedEffect(accounts) {
        if (accountId == null) accountId = accounts.firstOrNull()?.id
    }

    fun save(force: Boolean) {
        val amount = minor ?: return
        val target = account ?: return
        saving = true
        scope.launch {
            if (!force) {
                val near = appContainer.transactions.monthWindow(
                    occurredAt - DUPLICATE_WINDOW_MS,
                    occurredAt + DUPLICATE_WINDOW_MS,
                )
                val clash = near.firstOrNull {
                    it.accountId == target.id && it.amountMinor == amount && it.inflow == inflow
                }
                if (clash != null) {
                    duplicate = clash
                    saving = false
                    return@launch
                }
            }
            appContainer.transactions.save(
                TransactionEntity(
                    kind = if (inflow) TxKind.MONEY_IN else TxKind.SPENDING,
                    amountMinor = amount,
                    accountId = target.id,
                    inflow = inflow,
                    occurredAt = occurredAt,
                    categoryGroup = if (inflow) null else group,
                    incomeKind = if (inflow) IncomeKind.OTHER_INCOME else null,
                    counterparty = payee,
                    source = TxSource.MANUAL,
                    needsCategory = false,
                    createdAt = MoneyClock.now(),
                ),
            )
            onClose()
        }
    }

    MoneyScreen(washAtX = 0.5f) {
        // sheet head
        Column(
            Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .width(32.dp)
                    .height(3.dp)
                    .background(palette.ink.copy(alpha = 0.16f), RoundedCornerShape(2.dp)),
            )
            Spacer(Modifier.height(15.dp))
            Row(Modifier.fillMaxWidth().gutter(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Cancel",
                    style = type.secondary,
                    color = palette.dim,
                    modifier = Modifier.weight(1f).clickable(onClick = onClose),
                )
                Caption(if (inflow) "Money in" else "Quick add")
                Text(
                    formatTime(occurredAt),
                    style = type.secondary,
                    color = palette.dim,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.End,
                )
            }
        }

        // the amount, and nothing around it
        Column(
            Modifier.fillMaxWidth().padding(top = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("₹", style = type.hero, color = palette.faint)
                Text(
                    digits.ifEmpty { "0" },
                    style = type.hero,
                    color = if (digits.isEmpty()) palette.faint else palette.ink,
                )
                Box(
                    Modifier
                        .padding(start = 4.dp)
                        .width(2.dp)
                        .height(46.dp)
                        .background(palette.accent),
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    account?.name ?: "No account",
                    style = type.secondary,
                    color = palette.muted,
                    modifier = Modifier
                        .clickable {
                            val index = accounts.indexOfFirst { it.id == account?.id }
                            if (accounts.isNotEmpty()) {
                                accountId = accounts[(index + 1).mod(accounts.size)].id
                            }
                        }
                        .padding(vertical = 6.dp),
                )
                Spacer(Modifier.width(10.dp))
                Box(Modifier.width(1.dp).height(10.dp).background(palette.ink.copy(alpha = 0.14f)))
                Spacer(Modifier.width(10.dp))
                Text(
                    whenLabel(daysBack, occurredAt),
                    style = type.secondary,
                    color = if (daysBack == 0) palette.muted else palette.accent,
                    modifier = Modifier
                        .clickable { daysBack = if (daysBack >= 6) 0 else daysBack + 1 }
                        .padding(vertical = 6.dp),
                )
            }
        }

        // one tap for the usual amounts
        Row(
            Modifier.fillMaxWidth().gutter().padding(top = 26.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            QUICK_AMOUNTS.forEach { rupees ->
                Text(
                    Money.format(rupees * 100),
                    style = type.secondary,
                    color = palette.muted,
                    modifier = Modifier
                        .clickable { digits = rupees.toString() }
                        .padding(vertical = 7.dp, horizontal = 4.dp),
                )
            }
        }

        if (regulars.isNotEmpty() && !inflow) {
            Spacer(Modifier.height(6.dp))
            Rule()
            Row(
                Modifier.fillMaxWidth().gutter().padding(vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Caption("Again")
                regulars.forEachIndexed { index, regular ->
                    Spacer(Modifier.width(if (index == 0) 16.dp else 12.dp))
                    if (index > 0) {
                        Box(Modifier.width(1.dp).height(11.dp).background(palette.ink.copy(alpha = 0.12f)))
                        Spacer(Modifier.width(12.dp))
                    }
                    Text(
                        "${regular.payee} ${Money.format(regular.amountMinor)}",
                        style = type.secondary,
                        color = if (index == 0) palette.accent else palette.muted,
                        maxLines = 1,
                        modifier = Modifier.clickable {
                            payee = regular.payee
                            digits = (regular.amountMinor / 100).toString()
                        },
                    )
                }
            }
        }

        Rule()

        if (!inflow) {
            val groups = listOf(
                CategoryGroup.DAILY,
                CategoryGroup.FUN,
                CategoryGroup.BILLS,
                CategoryGroup.ONE_OFF,
            )
            Row(Modifier.gutter().padding(top = 16.dp)) {
                TextTabs(
                    labels = groups.map { it.label() },
                    selected = groups.indexOf(group),
                    onSelect = { group = groups[it] },
                    spacing = 22.dp,
                )
            }
        }

        // The slack goes above the keys, never below them: the keys belong under the thumb.
        Spacer(Modifier.weight(1f))

        Keypad(
            onDigit = { digit ->
                if (digit == "." && digits.contains('.')) return@Keypad
                if (digits.length < 9) digits += digit
            },
            onBackspace = { digits = digits.dropLast(1) },
        )

        Column(Modifier.fillMaxWidth().gutter().padding(bottom = 20.dp)) {
            val clash = duplicate
            if (clash != null) {
                Text(
                    "There is already ${Money.format(clash.amountMinor)} on " +
                        "${account?.name} at ${formatTime(clash.occurredAt)}. Same payment?",
                    style = type.footnote,
                    color = palette.accentQuiet,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                PrimaryButton("Add it anyway", onClick = { duplicate = null; save(force = true) })
                QuietButton("No, that is the same one", onClick = onClose)
            } else {
                if (onMore != null) {
                    Text(
                        "Something else \u2014 a move, money in, an older date",
                        style = type.footnote,
                        color = palette.dim,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onMore)
                            .padding(bottom = 14.dp),
                    )
                }
                PrimaryButton(
                    label = when {
                        minor == null || minor <= 0 -> "Enter an amount"
                        inflow -> "Add ${Money.format(minor)} in"
                        else -> "Add ${Money.format(minor)} to ${group.label()}"
                    },
                    onClick = { save(force = false) },
                    enabled = minor != null && minor > 0 && account != null && !saving,
                )
                if (account == null) {
                    Text(
                        "Add an account first.",
                        style = type.footnote,
                        color = palette.faint,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }
        }
    }
}

/** Today, yesterday, or the day itself. Tapping walks back a week and then comes home. */
private fun whenLabel(daysBack: Int, occurredAt: Long): String = when (daysBack) {
    0 -> "today"
    1 -> "yesterday"
    else -> MoneyClock.dateOf(occurredAt)
        .format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM"))
}

/** Keys with no boxes: the digits are the buttons. */
@Composable
private fun Keypad(
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMoney.current
    val type = LocalMoneyType.current
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf(".", "0", "⌫"),
    )
    Column(modifier.fillMaxWidth().padding(top = 14.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { key ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(54.dp)
                            .clickable {
                                when (key) {
                                    "⌫" -> onBackspace()
                                    else -> onDigit(key)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            key,
                            style = type.amount.copy(fontSize = type.hero.fontSize * 0.48f),
                            color = if (key == "." || key == "⌫") palette.dim else palette.ink,
                        )
                    }
                }
            }
        }
    }
}
