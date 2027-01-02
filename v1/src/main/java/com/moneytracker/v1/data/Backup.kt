package com.moneytracker.v1.data

import android.content.ContentResolver
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.core.content.edit
import com.moneytracker.v1.domain.Ledger
import java.io.IOException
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
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The whole backup file. The sheet's link is a password, so it is not in here. */
@Serializable
data class BackupFile(val app: String = APP, val v: Int = VERSION, val saved: String, val ledger: Ledger) {
    fun write(): String = json.encodeToString(serializer(), this)

    companion object {
        private const val APP = "Money V1"
        private const val VERSION = 1
        private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

        @Serializable private data class Head(val app: String? = null, val v: Int = 0)

        /** The ledger in [text]. Throws [BackupProblem], in words for the person, when it holds none. */
        fun read(text: String): Ledger {
            try {
                val head = json.decodeFromString(Head.serializer(), text)
                if (head.app != APP) throw BackupProblem("That isn\u2019t a Money V1 backup. Pick another file.")
                if (head.v > VERSION) throw BackupProblem("This backup is from a newer version of the app. Update the app first.")
                return json.decodeFromString(serializer(), text).ledger
            } catch (_: IllegalArgumentException) {
                throw BackupProblem("That isn\u2019t a whole Money V1 backup. Pick another file.")
            }
        }
    }
}

class BackupProblem(message: String) : Exception(message)

@Serializable
data class BackupState(
    /** The file, as Android's own file picker named it. */
    val uri: String? = null,
    val mark: Int? = null,
    val savedAt: String? = null,
    val error: String? = null,
) {
    private val host: String get() = uri?.substringAfter("://")?.substringBefore("/").orEmpty()
    val inDrive: Boolean get() = host == "com.google.android.apps.docs.storage"

    /** A file on the phone is lost with the phone. */
    val onPhone: Boolean get() = host.startsWith("com.android.")
}

/** Reading and writing one picked file, apart so that tests need no file picker. */
interface Files {
    /** Keeps the right to use [uri] after a restart. */
    fun keep(uri: String)
    fun read(uri: String): String
    fun write(uri: String, text: String)
}

class PickedFiles(private val resolver: ContentResolver) : Files {
    override fun keep(uri: String) = resolver.takePersistableUriPermission(
        Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
    )
    override fun read(uri: String): String =
        (resolver.openInputStream(Uri.parse(uri)) ?: throw IOException()).use { it.readBytes().decodeToString() }
    override fun write(uri: String, text: String) =
        // "t" empties the file first; without it a shorter backup would keep the end of a longer one.
        (resolver.openOutputStream(Uri.parse(uri), "wt") ?: throw IOException()).use { it.write(text.encodeToByteArray()) }
}

/** Writes everything to one file the person picked, after every change, and reads it back to be sure. */
class Backup(
    private val store: Store,
    private val prefs: SharedPreferences,
    private val scope: CoroutineScope,
    private val files: Files,
) {
    private val one = Mutex()
    private val now = MutableStateFlow(
        prefs.getString(KEY, null)?.let { runCatching { Json.decodeFromString<BackupState>(it) }.getOrNull() } ?: BackupState(),
    )
    val state: StateFlow<BackupState> = now.asStateFlow()

    private fun set(change: BackupState.() -> BackupState) {
        now.update(change)
        prefs.edit { putString(KEY, Json.encodeToString(BackupState.serializer(), now.value)) }
    }

    /** From now on, backups go to the file at [uri]. */
    fun use(uri: String): Job {
        val kept = runCatching { files.keep(uri) }.isSuccess
        // Without that right it would work today and quietly stop after a restart.
        set { if (kept) BackupState(uri) else copy(error = "That place can\u2019t be used. Pick Google Drive.") }
        return save()
    }

    fun save(evenIfSame: Boolean = false): Job = scope.launch {
        one.withLock {
            val uri = now.value.uri ?: return@launch
            val ledger = store.read() ?: return@launch
            val mark = ledger.hashCode()
            if (!evenIfSame && mark == now.value.mark && now.value.error == null) return@launch
            val at = LocalDateTime.now()
            val text = BackupFile(saved = at.toString(), ledger = ledger).write()
            val good = withContext(Dispatchers.IO) {
                try {
                    files.write(uri, text)
                    files.read(uri) == text
                } catch (_: IOException) {
                    false
                } catch (_: RuntimeException) {
                    // A deleted file, a removed account or a right taken back; each storage app throws its own.
                    false
                }
            }
            if (now.value.uri != uri) return@launch
            set {
                if (good) copy(mark = mark, savedAt = at.format(STAMP), error = null)
                else copy(mark = null, error = "The backup file could not be updated. Try again, or pick a new place.")
            }
        }
    }

    /** What the backup at [uri] holds. Throws [BackupProblem] when it can't be read. */
    suspend fun open(uri: String): Ledger = withContext(Dispatchers.IO) {
        val text = try {
            files.read(uri)
        } catch (_: IOException) {
            throw BackupProblem("That file could not be opened. Check your internet and try again.")
        } catch (_: RuntimeException) {
            throw BackupProblem("That file could not be opened. Pick it again.")
        }
        BackupFile.read(text)
    }

    companion object {
        private const val KEY = "backup"
        const val NAME = "Money V1 backup.json"
        private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH)
    }
}
