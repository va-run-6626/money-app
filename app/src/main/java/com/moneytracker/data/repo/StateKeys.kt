package com.moneytracker.data.repo

/**
 * Keys in the key-value table, in one place so two features cannot pick the same string.
 * Values are always text: this table is for small facts and settings, never for money.
 */
object StateKeys {
    /** "1" once the six setup screens have been completed. Nothing else gates the app. */
    const val SETUP_DONE = "setup_done"

    /** Typed on the first setup screen. Used to greet you and for nothing else. */
    const val PROFILE_NAME = "profile_name"

    /**
     * Written by Google sign-in, which the app no longer has. Nothing reads it now, but a phone
     * or a backup may still hold it, so the name is not to be used for anything else.
     */
    const val PROFILE_PICTURE = "profile_picture"

    /** Account ids quick add offers first, in order — the answer to "what do you spend from". */
    const val QUICK_ADD_ACCOUNTS = "quickadd_accounts"

    /** Whether the four-minute nudge is on. */
    const val NUDGE_AFTER_PAYMENT = "nudge_after_payment"

    /**
     * Whether Quick add is offered when the app icon is long-pressed. Absent means on; "0" is
     * off, switched from Settings.
     */
    const val HOME_SHORTCUT = "home_shortcut"

    /** Whether the end-of-day prompt is on. */
    const val NUDGE_END_OF_DAY = "nudge_end_of_day"

    /**
     * "Fast nudges": keep a foreground service watching, so the nudge arrives a few seconds
     * after a payment app is closed instead of minutes later. Costs a permanent notification.
     * Absent means on.
     */
    const val FAST_NUDGES = "fast_nudges"
    /** The date (yyyy-mm-dd) the end-of-day screen was last closed with the day done. */
    const val END_OF_DAY_DONE = "end_of_day_done"

    /**
     * "1" when setup ended on "Set it up now": the app opens the plan once, then removes this.
     */
    const val OPEN_PLAN_ONCE = "open_plan_once"

    /**
     * A card's statement and due day of month. The account table has no columns for these
     * because only the card bill planner needs them.
     */
    fun cardStatementDay(accountId: Long) = "card_statement_day_$accountId"

    fun cardDueDay(accountId: Long) = "card_due_day_$accountId"

    /**
     * Net worth as it stood at the end of each month, one key per month ("net_worth_2026-12").
     * Written whenever net worth is worked out, so the month's last figure wins. Kept in backups.
     */
    const val NET_WORTH_PREFIX = "net_worth_"
    fun netWorthMonth(month: java.time.YearMonth) = "$NET_WORTH_PREFIX$month"
}
