package com.moneytracker.domain.text

/**
 * Payment apps (Slice, GPay, PhonePe) post a notification instead of sending an SMS, so a second
 * capture channel reads those. A notification source is linked to an account exactly like an SMS
 * sender, but stored with an `app:` prefix so the two channels can never match each other's
 * traffic: `app:in.slice.android` matches only that package, and the SMS sender `SLICE` matches
 * only SMS.
 */
object AppSource {

    const val PREFIX = "app:"

    data class AppPreset(val label: String, val packageName: String)

    /** The apps worth offering by name; anything else can be typed in as `app:<package>`. */
    val PRESETS: List<AppPreset> = listOf(
        // Slice still ships under its SlicePay/Indwin package name.
        AppPreset("Slice", "indwin.c3.shareapp"),
        AppPreset("Google Pay", "com.google.android.apps.nbu.paisa.user"),
        AppPreset("PhonePe", "com.phonepe.app"),
        AppPreset("Paytm", "net.one97.paytm"),
        AppPreset("CRED", "com.dreamplug.androidapp"),
        AppPreset("BHIM", "in.org.npci.upiapp"),
        AppPreset("Uni", "money.powerup.uni.invest.app"),
    )

    /** Builds the stored id for a package name. */
    fun link(packageName: String): String = PREFIX + packageName.trim().lowercase()

    fun isAppSource(linked: String): Boolean =
        linked.trim().startsWith(PREFIX, ignoreCase = true)

    fun packageOf(linked: String): String? =
        if (isAppSource(linked)) linked.trim().substring(PREFIX.length).lowercase().ifEmpty { null }
        else null

    /**
     * Exact, case-insensitive package match. Deliberately not fuzzy: `in.slice.android` must not
     * match `in.slice.android.debug` or some other app that merely contains the name.
     */
    fun matches(linked: String, packageName: String): Boolean =
        packageOf(linked)?.equals(packageName.trim().lowercase()) == true

    /** The only apps the screen reader is allowed to watch. */
    val WATCHED_PACKAGES: Set<String> = PRESETS.map { it.packageName }.toSet()

    fun presetFor(packageName: String): AppPreset? =
        PRESETS.firstOrNull { it.packageName.equals(packageName.trim(), ignoreCase = true) }

    /**
     * A notification's text is spread over title, text, big text and sub text, and apps repeat
     * themselves across those fields. Join what is actually different into one line for the parser.
     */
    fun bodyFrom(vararg parts: String?): String = parts
        .mapNotNull { it?.replace('\n', ' ')?.replace(Regex("\\s+"), " ")?.trim() }
        .filter { it.isNotEmpty() }
        .distinctBy { it.lowercase() }
        .filterIndexed { index, part ->
            // Drop a field that is merely contained in one already kept, e.g. title inside bigText.
            parts.mapNotNull { it?.trim() }.none { other ->
                other.length > part.length && other.contains(part, ignoreCase = true)
            } || index == 0
        }
        .joinToString(" · ")
}
