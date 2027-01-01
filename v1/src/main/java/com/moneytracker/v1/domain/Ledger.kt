@file:UseSerializers(DaySerializer::class)

package com.moneytracker.v1.domain

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

enum class AccountKind { BANK, INVESTMENT, CARD }

enum class EntryType {
    OUT, IN, LOAN, MOVE,

    /** An investment is worth more or less than before. Neither earned nor spent. */
    VALUE,
}

/** What spending was for, in the sheet's own columns. */
enum class SpendGroup(val label: String) { DAILY("Daily"), FUN("Fun"), BILLS("Bills"), ONE_OFF("One-off") }

/** [open] is the balance on the day it was added. A card's is below zero when money is owed on it. */
@Serializable
@Entity(tableName = "accounts")
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: AccountKind,
    val name: String,
    val open: Long,
)

/** [paid] is what was paid back before the app; repayments since then are entries. */
@Serializable
@Entity(
    tableName = "loans",
    foreignKeys = [ForeignKey(Account::class, ["id"], ["into"])],
    indices = [Index("into")],
)
data class Loan(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val total: Long,
    val paid: Long,
    /** The account the borrowed money arrived in, when it was borrowed while using the app. */
    val into: Long? = null,
    val date: LocalDate,
    val addedAt: Long = 0,
)

/** [amount] is always above zero, except for [EntryType.VALUE], where the sign is the direction. */
@Serializable
@Entity(
    tableName = "entries",
    foreignKeys = [
        ForeignKey(Account::class, ["id"], ["from"]),
        ForeignKey(Account::class, ["id"], ["to"]),
        ForeignKey(Loan::class, ["id"], ["loan"]),
    ],
    indices = [Index("from"), Index("to"), Index("loan")],
)
data class Entry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: EntryType,
    val amount: Long,
    val from: Long? = null,
    val to: Long? = null,
    val loan: Long? = null,
    val note: String = "",
    val date: LocalDate,
    val addedAt: Long = 0,
    /** Only means something for [EntryType.OUT]. */
    @ColumnInfo(name = "grp", defaultValue = "DAILY") val group: SpendGroup = SpendGroup.DAILY,
) {
    val isDaily: Boolean get() = type == EntryType.OUT && group == SpendGroup.DAILY
}

/** A likely reason for a balance that is off, ready to become an entry. */
data class Guess(val words: String, val type: EntryType, val from: Long?, val to: Long? = null, val loan: Long? = null)

/** One line in a list of entries. Exactly one of [entry] and [borrowed] is set. */
data class Row(val title: String, val date: LocalDate, val amount: String, val entry: Entry?, val borrowed: Loan?)

/**
 * Everything the app knows, and everything it works out from that. Only what was typed is stored;
 * every balance and total here is worked out from it, so no two figures can disagree.
 */
@Serializable
data class Ledger(
    /** The day setup was finished. The starting balances already hold everything before it. */
    val since: LocalDate,
    val accounts: List<Account> = emptyList(),
    val loans: List<Loan> = emptyList(),
    val entries: List<Entry> = emptyList(),
    val budgets: List<Budget> = emptyList(),
    val quiet: Set<LocalDate> = emptySet(),
    /** Null until the game begins, which is as soon as setup is done. */
    val game: Game? = null,
    val nights: Set<LocalDate> = emptySet(),
) {
    /** What was spent on each day out of the daily budget. A day with no such entry is not in it. */
    val daily: Map<LocalDate, Long> by lazy {
        entries.filter { it.isDaily }.groupBy { it.date }.mapValues { (_, es) -> es.sumOf { it.amount } }
    }

    fun account(id: Long?): Account? = accounts.find { it.id == id }
    fun loan(id: Long?): Loan? = loans.find { it.id == id }

    fun balance(id: Long): Long =
        (account(id)?.open ?: 0) +
            entries.filter { it.to == id }.sumOf { it.amount } -
            entries.filter { it.from == id }.sumOf { it.amount } +
            loans.filter { it.into == id }.sumOf { it.total }

    fun repaidInApp(loan: Loan): Long = entries.filter { it.loan == loan.id }.sumOf { it.amount }
    fun repaid(loan: Loan): Long = loan.paid + repaidInApp(loan)
    fun left(loan: Loan): Long = loan.total - repaid(loan)

    val borrowed: Long get() = loans.sumOf { it.total }
    val cleared: Long get() = loans.sumOf { repaid(it) }
    val netWorth: Long get() = accounts.sumOf { balance(it.id) } - (borrowed - cleared)

    fun sum(type: EntryType, month: YearMonth? = null): Long = entries
        .filter { it.type == type && (month == null || YearMonth.from(it.date) == month) }
        .sumOf { it.amount }

    /** Earned minus spent since the start. Market changes and borrowed money are not in it. */
    val gain: Long get() = sum(EntryType.IN) - sum(EntryType.OUT)

    /** True when something points at this account, so that deleting it would break that. */
    fun isUsed(id: Long): Boolean =
        entries.any { it.from == id || it.to == id } || loans.any { it.into == id }

    fun without(entryId: Long): Ledger = copy(entries = entries.filter { it.id != entryId })

    /**
     * What a balance that is off by [gap] most likely was: something that happened before with the same
     * amount, or the card's whole bill. Null when nothing fits. It is only ever offered, never assumed.
     */
    fun guess(id: Long, gap: Long): Guess? {
        val n = abs(gap)
        if (n == 0L) return null
        val before = entries.sortedByDescending { it.addedAt }.filter { it.amount == n }
        if (gap > 0) return before.find { it.type == EntryType.MOVE && it.to == id }?.let { Guess("Moved from ${account(it.from)?.name}, like before", EntryType.MOVE, it.from, id) }
        before.find { it.from == id && (it.type == EntryType.MOVE || it.type == EntryType.LOAN && left(loan(it.loan)!!) >= n) }?.let {
            return if (it.type == EntryType.MOVE) Guess("Moved to ${account(it.to)?.name}, like before", EntryType.MOVE, id, it.to)
            else Guess("Repaid ${loan(it.loan)?.name}, like before", EntryType.LOAN, id, loan = it.loan)
        }
        return accounts.find { it.kind == AccountKind.CARD && it.id != id && balance(it.id) == -n }
            ?.let { Guess("Paid the ${it.name} bill", EntryType.MOVE, id, it.id) }
    }

    /** What stops [e] from being saved, in words for the person, or null when nothing does. */
    fun problem(e: Entry, today: LocalDate): String? {
        val loan = loan(e.loan)
        return when {
            e.amount <= 0 -> "Type how much first."
            e.date > today -> "Pick today or an earlier day."
            e.date < since -> "Pick ${Days.show(since, today)} or later. Your starting amounts already include anything before that."
            e.type == EntryType.LOAN && loan == null -> "Pick a loan. Add one on the Loans page if there is none."
            e.type != EntryType.IN && account(e.from) == null -> "Pick where the money came from."
            e.type in listOf(EntryType.IN, EntryType.MOVE) && account(e.to) == null -> "Pick where the money went."
            e.type == EntryType.MOVE && e.from == e.to -> "Pick two different accounts."
            loan != null && e.amount > without(e.id).left(loan) ->
                "Only ${Rupees.show(without(e.id).left(loan))} is left on this loan."
            else -> null
        }
    }

    /** What saving [e] will change, or null while it can't be saved yet. */
    fun preview(e: Entry, today: LocalDate): String? {
        if (problem(e, today) != null) return null
        val after = without(e.id).let { it.copy(entries = it.entries + e) }
        val lines = mutableListOf(
            listOfNotNull(account(e.from), account(e.to)).joinToString { "${it.name} ${balanceText(it, after.balance(it.id))}" } + " after this.",
        )
        if (e.type == EntryType.MOVE) lines += "Net worth stays the same."
        loan(e.loan)?.let { lines += "${Rupees.show(after.left(it))} left to ${it.name}." }
        val budget = budgetOn(e.date)
        if (e.isDaily && budget != null) {
            val day = if (e.date == today) "Today" else Days.show(e.date, today)
            lines += "$day ${Rupees.show(after.daily.getValue(e.date))} of ${Rupees.show(budget.on(e.date))}."
        }
        if (e.type == EntryType.OUT && e.group == SpendGroup.FUN) {
            val month = after.funIn(YearMonth.from(e.date))
            lines += "Fun ${Rupees.show(month.used)}${if (month.free > 0) " of ${Rupees.show(month.free)}" else ""} this month."
        }
        return lines.joinToString(" ")
    }

    /** The colour [e]'s day will have once it is saved, when it is one that colours the day. */
    fun heatAfter(e: Entry, today: LocalDate): Heat? =
        if (!e.isDaily || problem(e, today) != null) null
        else without(e.id).let { it.copy(entries = it.entries + e) }.heat(e.date, today).takeIf { it.counts }

    /** Every entry and every loan taken while using the app, newest first. */
    val rows: List<Row> by lazy {
        val items = entries.map { it.addedAt to row(it) } +
            loans.filter { it.into != null }.map { it.addedAt to Row("Borrowed from ${it.name}", it.date, Rupees.show(it.total), null, it) }
        items.sortedWith(compareByDescending<Pair<Long, Row>> { it.second.date }.thenByDescending { it.first }).map { it.second }
    }

    private fun row(e: Entry): Row {
        val from = account(e.from)?.name.orEmpty()
        val to = account(e.to)?.name.orEmpty()
        val title = when (e.type) {
            EntryType.IN -> e.note.ifEmpty { "Came in" }
            EntryType.OUT -> e.note.ifEmpty { "Went out" }
            EntryType.LOAN -> "Repaid ${loan(e.loan)?.name.orEmpty()}"
            EntryType.MOVE -> e.note.ifEmpty { "$from to $to" }
            EntryType.VALUE -> "$to value changed"
        }
        val amount = when (e.type) {
            EntryType.IN, EntryType.VALUE -> Rupees.signed(e.amount)
            EntryType.OUT -> Rupees.show(-e.amount)
            else -> Rupees.show(e.amount)
        }
        return Row(title, e.date, amount, e, null)
    }

    companion object {
        fun balanceText(a: Account, balance: Long): String = when {
            // A chit paid out early: the instalments still to come are owed.
            a.kind == AccountKind.INVESTMENT && balance < 0 -> "${Rupees.show(-balance)} owed"
            a.kind != AccountKind.CARD -> Rupees.show(balance)
            balance > 0 -> "${Rupees.show(balance)} extra paid"
            else -> "${Rupees.show(-balance)} owed"
        }
    }
}

object Days {
    private val short = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)
    private val long = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)

    /** `20 January`, with the year only when it isn't this one. */
    fun show(day: LocalDate, today: LocalDate): String = day.format(if (day.year == today.year) short else long)

    private val brief = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
    fun name(day: DayOfWeek): String = day.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    fun name(month: YearMonth): String = month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    fun brief(day: LocalDate): String = day.format(brief)
}
