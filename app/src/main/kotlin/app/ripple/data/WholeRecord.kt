package app.ripple.data

import android.content.Context
import androidx.room3.immediateTransaction
import androidx.room3.useWriterConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import java.io.File
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The database as one file, for an export and a restore.

/** What a copy of the database holds. [latest] is when something was last logged. */
data class RecordSummary(val entries: Int, val latest: Instant?)

/** Copies the whole database to [file] and returns the names of its photos. */
suspend fun RippleDatabase.copyTo(file: File): List<String> = useWriterConnection { connection ->
    connection.immediateTransaction {
        // Nothing else can write until this is done, and with this journal mode the file then holds everything.
        val path = usePrepared("PRAGMA database_list") {
            it.step()
            it.getText(2)
        }
        withContext(Dispatchers.IO) { File(path).copyTo(file, overwrite = true) }
        entryDao().photoNames()
    }
}

/** Thrown for a copy that a later version of the app made. */
class MadeByNewerApp : Exception()

/** Checks that [file] is a whole Ripple database, brings it up to this version, and says what it holds. */
suspend fun summarize(context: Context, file: File): RecordSummary {
    val version = withContext(Dispatchers.IO) {
        AndroidSQLiteDriver().open(file.path).use {
            check(it.text("PRAGMA integrity_check") == "ok") { "The database is damaged" }
            it.text("PRAGMA user_version").toInt()
        }
    }
    // Room would take an empty file for a new database and fill it with empty tables.
    check(version > 0) { "Not a Ripple database" }
    if (version > RippleDatabase.VERSION) throw MadeByNewerApp()
    val database = RippleDatabase.open(context, file)
    return try {
        database.entryDao().summary().let { RecordSummary(it.entries, it.latest?.let(Instant::ofEpochMilli)) }
    } finally {
        database.close()
    }
}

private fun SQLiteConnection.text(query: String) = prepare(query).use {
    it.step()
    it.getText(0)
}
