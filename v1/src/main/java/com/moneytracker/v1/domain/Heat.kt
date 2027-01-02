@file:UseSerializers(DaySerializer::class)

package com.moneytracker.v1.domain

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

/**
 * The daily budget from a day on. Changing it adds another, so days already past keep their colour.
 * [days] holds the weekdays that differ from [base], and [forFun] is a month's amount for Fun.
 */
@Serializable
@Entity(tableName = "budgets")
data class Budget(
    @PrimaryKey val from: LocalDate,
    val base: Long,
    val days: Map<DayOfWeek, Long> = emptyMap(),
    val forFun: Long = 0,
) {
    fun on(day: LocalDate): Long = days[day.dayOfWeek] ?: base
}

/** A day the person said they spent nothing on, so that it isn't taken for one they forgot. */
@Entity(tableName = "quiet_days")
data class QuietDay(@PrimaryKey val date: LocalDate)

/** How a day went against its budget. */
enum class Heat(val words: String) {
    WITHIN("within budget"), LITTLE("a little over"), OVER("over"), FAR("far over"),

    /** Nothing was entered, which may only mean it was forgotten. */
    EMPTY("nothing entered"),

    /** Not a day to colour: still to come, before the app, or today with nothing entered yet. */
    NONE("");

    val counts: Boolean get() = this < EMPTY
}

data class Tally(val good: Int, val all: Int, val empty: Int) {
    val count: String get() = "$good of $all"
}

/** What was free for Fun in a month, what was left ([carried] above zero) or overspent before it, and what was used. */
data class FunMonth(val carried: Long, val free: Long, val used: Long)

fun Ledger.budgetOn(day: LocalDate): Budget? = budgets.filter { it.from <= day }.maxByOrNull { it.from }

/** Only Daily spending colours a day. Bills, Fun and one-offs are planned somewhere else. */
fun Ledger.heat(day: LocalDate, today: LocalDate): Heat {
    val budget = budgetOn(day)?.on(day)
    if (day > today || day < since || budget == null) return Heat.NONE
    val spent = daily[day]
        ?: return if (day in quiet) Heat.WITHIN else if (day == today) Heat.NONE else Heat.EMPTY
    return when {
        spent <= budget -> Heat.WITHIN
        spent * 100 <= budget * 125 -> Heat.LITTLE
        spent * 100 <= budget * 150 -> Heat.OVER
        else -> Heat.FAR
    }
}

fun YearMonth.dates(): List<LocalDate> = (1..lengthOfMonth()).map(::atDay)

fun Ledger.tally(month: YearMonth, today: LocalDate): Tally {
    val days = month.dates().map { heat(it, today) }
    return Tally(days.count { it == Heat.WITHIN }, days.count { it.counts }, days.count { it == Heat.EMPTY })
}

/** As in the sheet, unspent Fun is added to the next month, and overspent Fun is taken off it. */
fun Ledger.funIn(month: YearMonth): FunMonth {
    var carried = 0L
    var m = YearMonth.from(since)
    while (true) {
        val own = budgets.filter { YearMonth.from(it.from) <= m }.maxByOrNull { it.from }?.forFun ?: 0
        val used = entries.filter { it.type == EntryType.OUT && it.group == SpendGroup.FUN && YearMonth.from(it.date) == m }.sumOf { it.amount }
        if (m >= month) return FunMonth(carried, own + carried, used)
        carried += own - used
        m = m.plusMonths(1)
    }
}
