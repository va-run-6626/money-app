package com.moneytracker.domain.nudge

/** The visits already asked about, as one stored text value. */
object AskedVisits {

    fun format(visits: Set<AppVisit>): String =
        visits.joinToString(",") { "${it.packageName}|${it.startedAt}|${it.endedAt}" }

    /** Reads [format]. A bare number is how the first build to store these wrote a visit's end. */
    fun parse(stored: String?): Set<AppVisit> = stored.orEmpty().split(',').mapNotNull { entry ->
        val parts = entry.split('|')
        val end = parts.last().toLongOrNull() ?: return@mapNotNull null
        if (parts.size == 3) AppVisit(parts[0], parts[1].toLongOrNull() ?: end, end) else AppVisit("", end, end)
    }.toSet()
}
