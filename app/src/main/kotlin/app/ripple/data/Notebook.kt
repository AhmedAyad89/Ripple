package app.ripple.data

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.withWriteTransaction
import java.time.Clock
import java.time.OffsetDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** A note of the coach's, in Markdown, as it reads now. */
data class Note(val id: Id, val title: String, val version: Version, val versions: Int) {
    @JvmInline
    value class Id(val value: Long)

    val body: String get() = version.body

    val isPinned: Boolean get() = Pinned.entries.any { it.id == id }
}

/** How a note read from [at] on. [at] is null for what a pinned note says before anyone has written in it. */
data class Version(val body: String, val by: Message.By, val at: OffsetDateTime?)

/** The two notes that are always there, and that the coach always has before it. */
enum class Pinned(val id: Note.Id, val title: String, internal val atFirst: String) {
    /** What the user takes and avoids, allergies and goals. */
    AboutMe(Note.Id(1), "About me", ""),

    Conventions(
        Note.Id(2),
        "How I count and judge",
        """
        - Count bad days out of the days that have a level.
        - Always say how many days are unknown.
        - Compare periods of the same length, unless there is a reason not to, and then give it.
        """.trimIndent()
    )
}

/** The coach's notes. Nothing written here is ever lost: each change is a new version, and the earlier ones stay. */
class Notebook(private val database: RippleDatabase, private val clock: Clock) {
    private val dao = database.noteDao()

    /** The pinned ones first, then the one that changed last. */
    val all: Flow<List<Note>> = dao.all().map { rows ->
        val notes = rows.map { it.toNote() }
        val pinned = Pinned.entries.map { pinned ->
            notes.find { it.id == pinned.id }
                ?: Note(pinned.id, pinned.title, Version(pinned.atFirst, Message.By.Coach, at = null), versions = 0)
        }
        pinned + notes.filterNot { it.isPinned }
    }

    /** Every version of a note, the latest first. */
    fun history(id: Note.Id): Flow<List<Version>> = dao.versions(id.value).map { rows -> rows.map { it.toVersion() } }

    /** Starts a note. Null when there is one of that title. */
    suspend fun start(title: String, body: String, by: Message.By): Note.Id? = database.withWriteTransaction {
        val titles = Pinned.entries.map { it.title } + WEEKLY_TITLE + dao.titles()
        if (titles.any { it.equals(title, ignoreCase = true) }) return@withWriteTransaction null
        val id = maxOf(dao.lastId() ?: 0, LAST_RESERVED) + 1
        dao.insert(NoteRow(id, title))
        add(id, body, by)
        Note.Id(id)
    }

    /**
     * Writes [body] in place of [was], which is what the writer saw. When the note says something else by now, nothing is
     * written and this is false, so that nobody replaces what they have not seen.
     */
    suspend fun write(id: Note.Id, body: String, was: String, by: Message.By): Boolean = database.withWriteTransaction {
        val pinned = Pinned.entries.find { it.id == id }
        val written = dao.body(id.value)
        if (was != (written ?: pinned?.atFirst)) return@withWriteTransaction false
        if (body == was) return@withWriteTransaction true
        if (pinned != null && written == null) {
            dao.insert(NoteRow(id.value, pinned.title))
            // So that it can be brought back too.
            if (was.isNotEmpty()) add(id.value, was, Message.By.Coach)
        }
        add(id.value, body, by)
        true
    }

    /** The last weekly note, or null before the first. */
    suspend fun weekly(): Version? = history(WEEKLY).first().firstOrNull()

    /** Puts a new weekly note in place of the last one, which stays in its history. */
    suspend fun writeWeekly(body: String) = database.withWriteTransaction {
        dao.insert(NoteRow(WEEKLY.value, WEEKLY_TITLE))
        add(WEEKLY.value, body, Message.By.Coach)
    }

    private suspend fun add(id: Long, body: String, by: Message.By) {
        val now = OffsetDateTime.now(clock)
        val at = now.toInstant().toEpochMilli()
        dao.insert(
            NoteVersionRow(noteId = id, body = body, by = by.stored, at = at, utcOffset = now.offset.totalSeconds)
        )
    }

    companion object {
        /** One note, rewritten each week. */
        val WEEKLY = Note.Id(3)
        const val WEEKLY_TITLE = "Weekly note"

        /** Leaves room for more notes that are always there. */
        private const val LAST_RESERVED = 100L
    }
}

@Entity(tableName = "note")
internal data class NoteRow(@PrimaryKey val id: Long, val title: String)

/** What a note said from [at] on. The last one is how it reads now. */
@Entity(tableName = "note_version", indices = [Index("note_id")])
internal data class NoteVersionRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "note_id") val noteId: Long,
    val body: String,
    /** user or coach. */
    val by: String,
    val at: Long,
    @ColumnInfo(name = "utc_offset") val utcOffset: Int
)

internal data class NoteNow(
    val id: Long,
    val title: String,
    val body: String,
    val by: String,
    val at: Long,
    @ColumnInfo(name = "utc_offset") val utcOffset: Int,
    val versions: Int
)

private fun NoteNow.toNote() = Note(Note.Id(id), title, Version(body, fromStored(by), timeOf(at, utcOffset)), versions)

private fun NoteVersionRow.toVersion() = Version(body, fromStored(by), timeOf(at, utcOffset))

@Dao
internal interface NoteDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(note: NoteRow)

    @Insert
    suspend fun insert(version: NoteVersionRow)

    @Query("SELECT MAX(id) FROM note")
    suspend fun lastId(): Long?

    @Query("SELECT title FROM note")
    suspend fun titles(): List<String>

    @Query("SELECT body FROM note_version WHERE note_id = :noteId ORDER BY id DESC LIMIT 1")
    suspend fun body(noteId: Long): String?

    @Query(
        """
        SELECT note.id, note.title, v.body, v.`by`, v.at, v.utc_offset,
            (SELECT COUNT(*) FROM note_version WHERE note_id = note.id) AS versions
        FROM note JOIN note_version AS v ON v.id = (SELECT MAX(id) FROM note_version WHERE note_id = note.id)
        ORDER BY v.id DESC
        """
    )
    fun all(): Flow<List<NoteNow>>

    @Query("SELECT * FROM note_version WHERE note_id = :noteId ORDER BY id DESC")
    fun versions(noteId: Long): Flow<List<NoteVersionRow>>
}
