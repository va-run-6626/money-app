package com.moneytracker.v1.domain

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class AccountKind { BANK, INVESTMENT, CARD }

enum class EntryType {
    OUT, IN, LOAN, MOVE,

    /** An investment is worth more or less than before. Neither earned nor spent. */
    VALUE,
}

/** What spending was for, in the sheet's own columns. */
enum class SpendGroup(val label: String) { DAILY("Daily"), FUN("Fun"), BILLS("Bills"), ONE_OFF("One-off") }

/** [open] is the balance on the day it was added. A card's is below zero when money is owed on it. */
@Entity(tableName = "accounts")
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: AccountKind,
    val name: String,
    val open: Long,
)

/** [paid] is what was paid back before the app; repayments since then are entries. */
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
)

/** One line in a list of entries. Exactly one of [entry] and [borrowed] is set. */
data class Row(val title: String, val sub: String, val amount: String, val entry: Entry?, val borrowed: Loan?)

/**
 * Everything the app knows, and everything it works out from that. Only what was typed is stored;
 * every balance and total here is worked out from it, so no two figures can disagree.
 */
data class Ledger(
    /** The day setup was finished. The starting balances already hold everything before it. */
    val since: LocalDate,
    val accounts: List<Account> = emptyList(),
    val loans: List<Loan> = emptyList(),
    val entries: List<Entry> = emptyList(),
) {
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
        val lines = listOfNotNull(account(e.from), account(e.to))
            .map { "${it.name} will be ${balanceText(it, after.balance(it.id))}." }.toMutableList()
        loan(e.loan)?.let { lines += "You will still owe ${it.name} ${Rupees.show(after.left(it))}." }
        lines += when (e.type) {
            EntryType.IN -> "Net worth goes up by ${Rupees.show(e.amount)}."
            EntryType.OUT -> "Net worth goes down by ${Rupees.show(e.amount)}."
            else -> "Net worth stays the same."
        }
        return lines.joinToString(" ")
    }

    /** Every entry and every loan taken while using the app, newest first. */
    fun rows(today: LocalDate): List<Row> {
        val items = entries.map { Triple(it.date, it.addedAt, row(it, today)) } +
            loans.filter { it.into != null }.map { Triple(it.date, it.addedAt, row(it, today)) }
        return items.sortedWith(compareByDescending<Triple<LocalDate, Long, Row>> { it.first }.thenByDescending { it.second })
            .map { it.third }
    }

    private fun row(e: Entry, today: LocalDate): Row {
        val from = account(e.from)?.name.orEmpty()
        val to = account(e.to)?.name.orEmpty()
        val (title, sub) = when (e.type) {
            EntryType.IN -> e.note.ifEmpty { "Came in" } to "into $to"
            EntryType.OUT -> e.note.ifEmpty { "Went out" } to "from $from"
            EntryType.LOAN -> "Repaid ${loan(e.loan)?.name.orEmpty()}" to "from $from"
            EntryType.MOVE -> "$from to $to" to e.note.ifEmpty { "moved" }
            EntryType.VALUE -> "$to value changed" to "not income or spending"
        }
        val amount = when (e.type) {
            EntryType.IN, EntryType.VALUE -> Rupees.signed(e.amount)
            EntryType.OUT -> Rupees.show(-e.amount)
            else -> Rupees.show(e.amount)
        }
        return Row(title, "${Days.show(e.date, today)}, $sub", amount, e, null)
    }

    private fun row(l: Loan, today: LocalDate) = Row(
        "Borrowed from ${l.name}",
        "${Days.show(l.date, today)}, into ${account(l.into)?.name.orEmpty()}",
        Rupees.show(l.total), null, l,
    )

    companion object {
        fun balanceText(a: Account, balance: Long): String = when {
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
}
