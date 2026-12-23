package app.ripple.backup

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import app.ripple.data.MadeByNewerApp
import app.ripple.data.Photos
import app.ripple.data.RecordSummary
import app.ripple.data.RippleDatabase
import app.ripple.data.copyTo
import app.ripple.data.summarize
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Clock
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What was found in a file the user wants to restore from. */
sealed interface Found {
    data class Export(val holds: RecordSummary) : Found

    /** A later version of the app made it. */
    data object TooNew : Found

    /** Not an export, not a whole one, or there is no room for it. */
    data object Unusable : Found
}

/**
 * Exports everything to one zip, `photos/…` and then `ripple.db`, and restores from it. The Claude key is in neither.
 *
 * A restore has three steps, so that what is on the phone stays whole until the new record is. [look] unpacks the zip
 * beside it and checks it. [replace] marks it as the one to use and [restart]s the app. [finishRestore] puts it in
 * place, before anything has opened the database.
 *
 * There must be only one of these in the app. A job may go on when the screen that asked for it is gone, so another
 * screen may ask for something meanwhile. That then waits its turn, as they share their files.
 */
class Backup(
    private val context: Context,
    private val database: RippleDatabase,
    private val photos: Photos,
    private val clock: Clock,
    private val preferences: SharedPreferences,
    private val restart: () -> Unit
) {
    private val _lastExport = MutableStateFlow(preferences.getString(LAST_EXPORT, null)?.let(LocalDate::parse))
    val lastExport: StateFlow<LocalDate?> = _lastExport.asStateFlow()
    private val oneByOne = Mutex()

    /** What the last [look] found, as long as it is unpacked. */
    private var unpackedRecord: RecordSummary? = null

    /** Has the user's own export written to what [open] opens, and remembers its day. Throws when that fails. */
    suspend fun export(open: () -> OutputStream?) {
        write(open = open)
        val today = LocalDate.now(clock)
        preferences.edit { putString(LAST_EXPORT, today.toString()) }
        _lastExport.value = today
    }

    /**
     * Writes the zip to what [open] opens. Throws when that fails, and then there is no whole export. [check] is given
     * the copy of the database that goes into it, and throws to call it off before anything is opened.
     */
    suspend fun write(check: suspend (File) -> Unit = {}, open: () -> OutputStream?) = alone {
        val copy = File(context.cacheDir, "export.db")
        try {
            val names = database.copyTo(copy)
            check(copy)
            val out = open() ?: throw IOException("Could not open the file to export to")
            ZipOutputStream(out.buffered()).use { zip ->
                val (there, missing) = names.map(photos::file).partition { it.exists() }
                if (missing.isNotEmpty()) Log.w("Backup", "Exported without ${missing.size} photos that are gone")
                there.forEach { zip.add("$PHOTOS/${it.name}", it) }
                // Last, so that a zip that was cut short has no database and is refused.
                zip.add(DATABASE, copy)
            }
        } finally {
            copy.delete()
        }
    }

    /** Unpacks and checks what [open] opens. Nothing on the phone changes yet. */
    suspend fun look(open: () -> InputStream?): Found = alone {
        val folder = unpacked(context)
        try {
            drop()
            (open() ?: throw IOException("Could not open the file")).use { unpack(it, folder) }
            Found.Export(summarize(context, File(folder, DATABASE)).also { unpackedRecord = it })
        } catch (_: MadeByNewerApp) {
            drop()
            Found.TooNew
        } catch (e: Exception) {
            // The file may come from another app and hold anything at all.
            Log.w("Backup", "Could not use a file to restore from", e)
            drop()
            Found.Unusable
        }
    }

    /** Drops what [look] unpacked and found to be [shown], if it is still there. */
    suspend fun forget(shown: RecordSummary) = alone { if (shown === unpackedRecord) drop() }

    /**
     * Has what [look] unpacked and found to be [shown] take the place of everything on the phone. The app starts again.
     * Throws when another one was looked into since, which nobody has agreed to here.
     */
    suspend fun replace(shown: RecordSummary) = alone {
        if (shown !== unpackedRecord) throw IOException("No longer unpacked")
        // Renaming happens at once or not at all, so there is never half a record to restore.
        if (!unpacked(context).renameTo(checked(context))) throw IOException("Could not keep what was unpacked")
        unpackedRecord = null
        restart()
    }

    private suspend fun <T> alone(job: suspend () -> T): T = oneByOne.withLock { withContext(Dispatchers.IO) { job() } }

    private fun drop() {
        unpackedRecord = null
        unpacked(context).deleteRecursively()
    }

    private fun unpack(from: InputStream, folder: File) {
        File(folder, PHOTOS).mkdirs()
        ZipInputStream(from.buffered()).use { zip ->
            generateSequence { zip.nextEntry }.forEach {
                // Nothing may be written outside the folder, whatever the zip says.
                if (!ExportedName.matches(it.name)) throw IOException("Not part of an export: ${it.name}")
                File(folder, it.name).outputStream().use { out ->
                    zip.copyTo(out)
                    // On storage for certain before the old record goes, in case the phone switches off.
                    out.fd.sync()
                }
            }
        }
        if (!File(folder, DATABASE).exists()) throw IOException("No database in it")
    }

    private fun ZipOutputStream.add(name: String, file: File) {
        putNextEntry(ZipEntry(name))
        file.inputStream().use { it.copyTo(this) }
        closeEntry()
    }

    companion object {
        private const val LAST_EXPORT = "last_export"
        private const val DATABASE = "ripple.db"
        private const val PHOTOS = "photos"
        private val ExportedName = Regex("""ripple\.db|photos/\w[\w.-]*""")

        private fun unpacked(context: Context) = File(context.filesDir, "restore-unpacked")

        private fun checked(context: Context) = File(context.filesDir, "restore")

        /**
         * Puts a checked restore in place, if there is one. Call it when the app starts, before the database is opened.
         * Each step can be repeated, so if the phone switches off half way, the next start finishes the job.
         */
        fun finishRestore(context: Context, database: File, photos: File) {
            // Left when the app ended before the user had said whether to use it.
            unpacked(context).deleteRecursively()
            val new = checked(context)
            if (!new.exists()) return
            val newPhotos = File(new, PHOTOS)
            if (newPhotos.exists()) {
                photos.deleteRecursively()
                newPhotos.moveTo(photos)
            }
            val newDatabase = File(new, DATABASE)
            if (newDatabase.exists()) {
                // What the old database left beside it must not be applied to the new one.
                listOf("-journal", "-wal", "-shm").forEach { File(database.path + it).delete() }
                database.parentFile?.mkdirs()
                newDatabase.moveTo(database)
            }
            new.deleteRecursively()
        }

        private fun File.moveTo(to: File) {
            if (!renameTo(to)) throw IOException("Could not move $this to $to")
        }
    }
}
