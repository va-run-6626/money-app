package com.moneytracker.v1.domain

/**
 * Notices a payment app being opened, from the phone's record of which app came to the front, and
 * says when to ask about it. Times are in milliseconds.
 */
class Openings(private val apps: Set<String>, private val self: String) {
    private var front: String? = null
    private val left = mutableMapOf<String, Long>()
    private val waiting = mutableMapOf<String, Long>()

    /** [app] came to the front, or the screen went off when it is null. Called in order of time. */
    fun front(app: String?, at: Long) {
        // Moving between an app's own screens is not opening it.
        if (app == front) return
        front?.let { left[it] = at }
        front = app
        if (app !in apps) return
        // Nor is coming back from the phone's PIN page, or from copying a code out of a message.
        val away = left[app]?.let { at - it }
        if (away == null || away >= SAME_VISIT) waiting[app!!] = at + WAIT
    }

    /** The apps to ask about now. Each opening is given once. */
    fun due(now: Long): List<String> {
        val due = waiting.filterValues { it <= now }.keys.toList()
        due.forEach(waiting::remove)
        // Already here, so probably typing it in.
        return if (front == self) emptyList() else due
    }

    companion object {
        const val WAIT = 8_000L
        const val SAME_VISIT = 60_000L
    }
}
