package app.ripple.backup

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import androidx.core.content.edit
import androidx.core.net.toUri
import app.ripple.data.summarize
import java.io.IOException
import java.time.Clock
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The folder that gets a backup every week. [last] is the day of the newest whole one in it, [since] the day the folder
 * was chosen. [failed] is about the last try.
 */
data class BackupFolder(val name: String, val since: LocalDate, val last: LocalDate?, val failed: Boolean) {
    /** Whether the user should hear of it: two weeks have gone by without one, whatever the reason. */
    fun isLate(today: LocalDate): Boolean = ChronoUnit.DAYS.between(last ?: since, today) >= 14
}

/**
 * Exports everything to a folder the user chose, once a week, and keeps those of the last two days it made one. The
 * record is never rewritten, so an older one would hold nothing that these don't. If one does hold more entries, the
 * record has lost some, and that one is kept too.
 *
 * It deletes only files that it made itself and remembers, so whatever else is in the folder is safe. There must be only
 * one of these in the app.
 */
class WeeklyBackup(
    private val context: Context,
    private val backup: Backup,
    private val clock: Clock,
    private val preferences: SharedPreferences
) {
    private val files = context.contentResolver
    private val oneByOne = Mutex()
    private val _folder = MutableStateFlow(read())

    /** Null while it is off. */
    val folder: StateFlow<BackupFolder?> = _folder.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    /** Uses [tree] from now on, and has the next [keepUp] make a backup. Throws when Android doesn't let it. */
    suspend fun use(tree: Uri) = alone {
        files.takePersistableUriPermission(tree, READ_AND_WRITE)
        // What is in another folder stays there, for the user to keep or delete.
        if (preferences.getString(TREE, null) != "$tree") {
            val name = nameOf(tree)
            letGo()
            preferences.edit {
                ALL.forEach(::remove)
                putString(TREE, "$tree")
                putString(NAME, name)
                putString(SINCE, "${today()}")
            }
        }
        preferences.edit { putBoolean(WANTED, true) }
        _folder.value = read()
    }

    /** The backups that are there stay. */
    suspend fun turnOff() = alone {
        letGo()
        preferences.edit { ALL.forEach(::remove) }
        _folder.value = read()
    }

    /** Makes a backup if one is due. After one that failed it tries again the next day. */
    suspend fun keepUp() = alone {
        val tree = preferences.getString(TREE, null)?.toUri()
        if (tree == null || !isDue()) return@alone
        _isRunning.value = true
        try {
            preferences.edit(commit = true) {
                putString(TRIED, "${today()}")
                remove(WANTED)
                // Until it is whole. When the app is ended in the middle, nobody is left to write this down.
                putBoolean(FAILED, true)
            }
            // Left when the app was ended in the middle of one.
            dropUnfinished()
            val all = (listOf(write(tree)) + wholeOnes().filter { isThere(it.file) }).distinctBy { it.file }
            val kept = (all.distinctBy { it.day }.take(KEPT) + all.maxBy { it.entries }).distinct()
            // Written down before the old one goes, so that the new one is never dropped as unfinished.
            preferences.edit(commit = true) {
                putString(WHOLE, kept.joinToString("\n"))
                remove(UNFINISHED)
                putString(LAST, "${today()}")
                putBoolean(FAILED, false)
            }
            (all - kept.toSet()).forEach { delete(it.file) }
        } catch (e: Exception) {
            // The folder may be gone, or belong to an app that fails in any way it likes.
            Log.w("Backup", "Could not make the weekly backup", e)
            dropUnfinished()
        } finally {
            _folder.value = read()
            _isRunning.value = false
        }
    }

    /** One backup that is whole, written down as a line of text. */
    private data class Whole(val day: String, val entries: Int, val file: Uri) {
        override fun toString() = "$day $entries $file"
    }

    private suspend fun write(tree: Uri): Whole {
        var made: Uri? = null
        var entries = 0
        // A damaged record must not push out the backups from before it was.
        backup.write(check = { entries = summarize(context, it).entries }) {
            val folder = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val file =
                DocumentsContract.createDocument(files, folder, "application/zip", "ripple-weekly-${today()}.zip")
                    ?: throw IOException("Could not make a file in the folder")
            made = file
            // Before anything is in it, so that half a backup is never taken for a whole one.
            preferences.edit(commit = true) { putString(UNFINISHED, "$file") }
            files.openFileDescriptor(file, "w")?.let(::OnStorage)
        }
        return Whole("${today()}", entries, checkNotNull(made))
    }

    /** Has the phone put everything on storage before it is closed, in case it switches off right after. */
    private class OnStorage(file: ParcelFileDescriptor) : ParcelFileDescriptor.AutoCloseOutputStream(file) {
        override fun close() {
            try {
                Os.fsync(fd)
            } catch (e: ErrnoException) {
                // Not every app that keeps files can do that. Anything else means that it didn't arrive.
                if (e.errno != OsConstants.EINVAL && e.errno != OsConstants.ENOTSUP) throw IOException(e)
            } finally {
                super.close()
            }
        }
    }

    private fun isDue(): Boolean {
        if (preferences.getBoolean(WANTED, false)) return true
        if (day(TRIED) == today()) return false
        if (preferences.getBoolean(FAILED, false)) return true
        // Also when the last one seems to be from the future, because the phone's clock was wrong.
        return day(LAST)?.let { ChronoUnit.DAYS.between(it, today()) !in 0..<7 } ?: true
    }

    private fun wholeOnes() = preferences.getString(WHOLE, null)?.lines().orEmpty().map { line ->
        val (day, entries, file) = line.split(" ", limit = 3)
        Whole(day, entries.toInt(), file.toUri())
    }

    /** False for one that the user deleted, which must not count as one of those that are kept. */
    private fun isThere(file: Uri): Boolean = try {
        files.query(file, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), Bundle.EMPTY, null)
            ?.use { it.moveToFirst() } ?: false
    } catch (e: Exception) {
        Log.w("Backup", "Could not ask for an old backup", e)
        true
    }

    private fun dropUnfinished() {
        val file = preferences.getString(UNFINISHED, null)?.toUri() ?: return
        // If it can't be deleted now, perhaps it can the next time.
        if (delete(file)) preferences.edit { remove(UNFINISHED) }
    }

    private fun delete(file: Uri): Boolean = try {
        DocumentsContract.deleteDocument(files, file)
    } catch (e: Exception) {
        // Most likely the user already did.
        Log.w("Backup", "Could not delete an old backup", e)
        false
    }

    private fun nameOf(tree: Uri): String = try {
        val folder = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        files.query(folder, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), Bundle.EMPTY, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (e: Exception) {
        Log.w("Backup", "Could not ask for the name of the folder", e)
        null
    } ?: DocumentsContract.getTreeDocumentId(tree).substringAfterLast('/').substringAfterLast(':')

    /** Leaves the folder it has used so far, if any, with only whole backups in it. */
    private fun letGo() {
        dropUnfinished()
        preferences.getString(TREE, null)?.let {
            try {
                files.releasePersistableUriPermission(it.toUri(), READ_AND_WRITE)
            } catch (e: SecurityException) {
                Log.w("Backup", "The folder was no longer Ripple's to use", e)
            }
        }
    }

    private fun read(): BackupFolder? {
        if (preferences.getString(TREE, null) == null) return null
        return BackupFolder(
            preferences.getString(NAME, null).orEmpty(),
            since = day(SINCE) ?: today(),
            last = day(LAST),
            failed = preferences.getBoolean(FAILED, false)
        )
    }

    private fun day(key: String) = preferences.getString(key, null)?.let(LocalDate::parse)

    private fun today() = LocalDate.now(clock)

    /** To its end, also when Android stops the job meanwhile, so that what was written is not left unaccounted for. */
    private suspend fun alone(job: suspend () -> Unit) =
        oneByOne.withLock { withContext(NonCancellable + Dispatchers.IO) { job() } }

    private companion object {
        const val KEPT = 2
        const val READ_AND_WRITE = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        const val TREE = "weekly_tree"
        const val NAME = "weekly_name"
        const val SINCE = "weekly_since"
        const val LAST = "weekly_last"
        const val TRIED = "weekly_tried"
        const val WANTED = "weekly_wanted"
        const val FAILED = "weekly_failed"
        const val WHOLE = "weekly_whole"
        const val UNFINISHED = "weekly_unfinished"
        val ALL = listOf(TREE, NAME, SINCE, LAST, TRIED, WANTED, FAILED, WHOLE, UNFINISHED)
    }
}
