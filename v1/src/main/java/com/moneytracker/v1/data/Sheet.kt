package com.moneytracker.v1.data

import android.content.SharedPreferences
import androidx.core.content.edit
import com.moneytracker.v1.domain.EntryType
import com.moneytracker.v1.domain.Ledger
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What goes to the sheet: everything, every time, so the sheet can never drift from the app. */
@Serializable
data class Parcel(
    val v: Int,
    val sent: String,
    val since: String,
    val today: String,
    val accounts: List<A>,
    val loansLeft: Long,
    val entries: List<E>,
    val borrowed: List<B>,
    /** Days the person said they spent nothing. Any other day with no entry may have been forgotten. */
    val quiet: List<String> = emptyList(),
) {
    @Serializable data class A(val id: Long, val kind: String, val name: String, val balance: Long)
    @Serializable data class B(val name: String, val amount: Long, val to: Long, val date: String)

    @Serializable
    data class E(
        val id: Long, val type: String, val group: String, val amount: Long,
        val from: Long?, val to: Long?, val loan: String?, val note: String, val date: String,
    )

    companion object {
        fun of(l: Ledger, today: LocalDate, sent: String = "") = Parcel(
            v = 1, sent = sent, since = l.since.toString(), today = today.toString(),
            accounts = l.accounts.map { A(it.id, it.kind.name, it.name, l.balance(it.id)) },
            loansLeft = l.borrowed - l.cleared,
            entries = l.entries.map {
                E(it.id, it.type.name, it.group.name, it.amount, it.from, it.to, l.loan(it.loan)?.name, it.note, it.date.toString())
            },
            borrowed = l.loans.mapNotNull { loan -> loan.into?.let { B(loan.name, loan.total, it, loan.date.toString()) } },
            quiet = l.quiet.sorted().map { it.toString() },
        )
    }
}

@Serializable
data class Check(val name: String, val app: Long, val sheet: Long)

@Serializable
private data class Answer(
    val ok: Boolean, val error: String? = null, val checks: List<Check> = emptyList(), val skipped: List<String> = emptyList(),
)

@Serializable
data class SheetState(
    /** The address of the sheet's script. Whoever has it can write to the sheet, so it stays on the phone. */
    val url: String? = null,
    /** What was sent last, so that the same thing isn't sent again. */
    val mark: Int? = null,
    val sentAt: String? = null,
    val error: String? = null,
    val checks: List<Check> = emptyList(),
    val skipped: List<String> = emptyList(),
)

/**
 * Keeps the sheet up to date: after every change, and whenever the app is opened. Something that
 * could not be sent is simply still different next time, so nothing has to be queued.
 */
class SheetSync(
    private val store: Store,
    private val prefs: SharedPreferences,
    private val scope: CoroutineScope,
    private val clock: () -> LocalDate = LocalDate::now,
    private val post: suspend (url: String, body: String) -> String = ::postToSheet,
) {
    private val one = Mutex()
    private val now = MutableStateFlow(
        prefs.getString(KEY, null)?.let { runCatching { Json.decodeFromString<SheetState>(it) }.getOrNull() } ?: SheetState(),
    )
    val state: StateFlow<SheetState> = now.asStateFlow()
    private val busy = MutableStateFlow(false)
    val sending: StateFlow<Boolean> = busy.asStateFlow()

    private fun set(change: SheetState.() -> SheetState) {
        now.update(change)
        prefs.edit { putString(KEY, Json.encodeToString(SheetState.serializer(), now.value)) }
    }

    /** False when [link] can't be the address of a sheet's script. */
    fun connect(link: String): Boolean {
        val url = link.trim()
        if (!LINK.matches(url)) return false
        set { SheetState(url = url) }
        send()
        return true
    }

    fun disconnect() = set { SheetState() }

    fun send(evenIfSame: Boolean = false): Job = scope.launch {
        one.withLock {
            val url = now.value.url ?: return@launch
            val ledger = store.read() ?: return@launch
            val today = clock()
            val mark = Parcel.of(ledger, today).hashCode()
            if (!evenIfSame && mark == now.value.mark) return@launch
            busy.value = true
            try {
                val sent = LocalDateTime.now().format(STAMP)
                val body = Json.encodeToString(Parcel.serializer(), Parcel.of(ledger, today, sent))
                val answer = lenient.decodeFromString<Answer>(post(url, body))
                // The link may have been changed or taken off while this was on its way.
                if (now.value.url != url) return@launch
                if (answer.ok) set { copy(mark = mark, sentAt = sent, error = null, checks = answer.checks, skipped = answer.skipped) }
                else set { copy(mark = null, error = answer.error ?: "The sheet could not take it.") }
            } catch (_: SerializationException) {
                set { copy(mark = null, error = "That link opens, but the sheet\u2019s script didn\u2019t answer. Check that it is deployed with access for Anyone.") }
            } catch (_: IOException) {
                set { copy(mark = null, error = "Could not reach the sheet. It will be tried again when you next open the app.") }
            } finally {
                busy.value = false
            }
        }
    }

    private companion object {
        const val KEY = "sheet"
        val LINK = Regex("""https://script\.google\.com/macros/s/[A-Za-z0-9_-]{20,}/exec""")
        val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH)
        val lenient = Json { ignoreUnknownKeys = true }
    }
}

/** Google runs the script, then points to another address that holds its answer; that is followed here. */
private suspend fun postToSheet(url: String, body: String): String = withContext(Dispatchers.IO) {
    val line = URL(url).openConnection() as HttpURLConnection
    try {
        line.connectTimeout = 15_000
        line.readTimeout = 60_000
        line.doOutput = true
        line.setRequestProperty("Content-Type", "application/json")
        line.outputStream.use { it.write(body.toByteArray()) }
        if (line.responseCode !in 200..299) "" else line.inputStream.use { it.readBytes().decodeToString() }
    } finally {
        line.disconnect()
    }
}
