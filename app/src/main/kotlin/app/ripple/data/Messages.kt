package app.ripple.data

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.withWriteTransaction
import app.ripple.core.EntryId
import app.ripple.core.RippleDay
import java.time.Clock
import java.time.LocalDate
import java.time.OffsetDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Something that was said in the conversation with the coach. */
data class Message(
    val id: Long,
    val at: OffsetDateTime,
    val by: By,
    val text: String,
    val state: State,
    val work: Work,
    /** How often an answer to it was begun. */
    val tries: Int
) {
    enum class By { User, Coach }

    /** Only what the user says can wait for an answer, or have failed to get one. */
    enum class State { Said, Waiting, Failed }
}

/** What the coach did for an answer, so that the user can see what it rests on. */
@Serializable
data class Work(
    val looks: List<Look> = emptyList(),
    val searches: List<String> = emptyList(),
    val sources: List<Source> = emptyList(),
    /** Entries it saved with the user's words. */
    val logged: List<Long> = emptyList(),
    val notes: List<WrittenNote> = emptyList(),
    val trials: List<ChangedTrial> = emptyList(),
    /** It asked this by itself, and hopes for an answer. */
    val isQuestion: Boolean = false,
    /** This is the weekly note on the week from this Monday, as 2026-12-21. */
    val week: String? = null,
    /** Why the API would not take the message, in its own words. Only on a message that failed. */
    val refusal: String? = null
) {
    /** A look into the record: the days from [first] to [last], or else a [query]. [rows] is null when it failed. */
    @Serializable
    data class Look(
        val query: String? = null,
        val first: String? = null,
        val last: String? = null,
        val rows: Int? = null
    )

    @Serializable
    data class Source(val title: String, val url: String)

    /** A note it wrote in. */
    @Serializable
    data class WrittenNote(val id: Long, val title: String)

    /** A trial it started or changed, with the number of its note. */
    @Serializable
    data class ChangedTrial(val what: String, val note: Long, val isNew: Boolean)

    val entries: List<EntryId> get() = logged.map(::EntryId)
}

/** The conversation with the coach. [wake] is called when there is something new for it to answer. */
class Messages(private val database: RippleDatabase, private val clock: Clock, private val wake: () -> Unit) {
    private val dao = database.messageDao()

    /** Oldest first. */
    val all: Flow<List<Message>> = dao.all().map { rows -> rows.map { it.toMessage() } }

    /** The last [count], oldest first. */
    suspend fun last(count: Int): List<Message> = dao.last(count).reversed().map { it.toMessage() }

    /** What the user said that has no answer yet, oldest first. */
    suspend fun waiting(): List<Message> = dao.withState(Message.State.Waiting.stored).map { it.toMessage() }

    /** Counts one more try to answer these, or with [by] -1 takes one back that never began. */
    suspend fun countTry(messages: List<Message>, by: Int = 1) = dao.addTries(messages.map { it.id }, by)

    suspend fun say(text: String) {
        dao.insert(row(Message.By.User, text, Message.State.Waiting, Work()))
        wake()
    }

    /** Keeps the coach's answer to the messages in [to], which wait no longer. */
    suspend fun answer(to: List<Message>, text: String, work: Work) = database.withWriteTransaction {
        dao.insert(row(Message.By.Coach, text, Message.State.Said, work))
        dao.set(to.map { it.id }, Message.State.Said.stored)
    }

    /** Keeps what the coach says by itself. */
    suspend fun leave(text: String, work: Work) = dao.insert(row(Message.By.Coach, text, Message.State.Said, work))

    /** Keeps the weekly note on the week from [monday], here and in the [notebook], or in neither. */
    suspend fun leaveWeekly(monday: RippleDay, text: String, work: Work, notebook: Notebook) =
        database.withWriteTransaction {
            notebook.writeWeekly(text)
            leave(text, work.copy(week = monday.toString()))
        }

    /** The Monday of the last week that has a weekly note. */
    suspend fun lastWeekly(): RippleDay? =
        all.first().mapNotNull { it.work.week }.maxOrNull()?.let { RippleDay(LocalDate.parse(it)) }

    /** Whether the coach has ever answered the user. */
    suspend fun isAnyAnswered(): Boolean = dao.isAny(Message.By.User.stored, Message.State.Said.stored)

    /** There will be no answer to these, for the reason in [refusal] if any, unless the user asks to [retry] one. */
    suspend fun fail(messages: List<Message>, refusal: String? = null) =
        dao.fail(messages.map { it.id }, Message.State.Failed.stored, Json.encodeToString(Work(refusal = refusal)))

    /** Asks again for an answer to one that failed to get it. */
    suspend fun retry(message: Message) {
        dao.startOver(message.id, Message.State.Waiting.stored)
        wake()
    }

    private fun row(by: Message.By, text: String, state: Message.State, work: Work): MessageRow {
        val now = OffsetDateTime.now(clock)
        return MessageRow(
            at = now.toInstant().toEpochMilli(),
            utcOffset = now.offset.totalSeconds,
            by = by.stored,
            text = text,
            state = state.stored,
            work = Json.encodeToString(work)
        )
    }
}

@Entity(tableName = "coach_message")
internal data class MessageRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    @ColumnInfo(name = "utc_offset") val utcOffset: Int,
    /** user or coach. */
    val by: String,
    val text: String,
    /** said, waiting or failed. */
    val state: String,
    /** JSON of [Work]. */
    val work: String,
    val tries: Int = 0
)

private fun MessageRow.toMessage() =
    Message(id, timeOf(at, utcOffset), fromStored(by), text, fromStored(state), Json.decodeFromString(work), tries)

@Dao
internal interface MessageDao {
    @Insert
    suspend fun insert(message: MessageRow)

    @Query("SELECT * FROM coach_message ORDER BY id")
    fun all(): Flow<List<MessageRow>>

    @Query("SELECT * FROM coach_message ORDER BY id DESC LIMIT :count")
    suspend fun last(count: Int): List<MessageRow>

    @Query("UPDATE coach_message SET state = :state WHERE id IN (:ids)")
    suspend fun set(ids: List<Long>, state: String)

    @Query("UPDATE coach_message SET state = :state, work = :work WHERE id IN (:ids)")
    suspend fun fail(ids: List<Long>, state: String, work: String)

    @Query("SELECT EXISTS(SELECT 1 FROM coach_message WHERE `by` = :by AND state = :state)")
    suspend fun isAny(by: String, state: String): Boolean

    @Query("SELECT * FROM coach_message WHERE state = :state ORDER BY id")
    suspend fun withState(state: String): List<MessageRow>

    @Query("UPDATE coach_message SET tries = tries + :by WHERE id IN (:ids)")
    suspend fun addTries(ids: List<Long>, by: Int)

    @Query("UPDATE coach_message SET state = :state, tries = 0 WHERE id = :id")
    suspend fun startOver(id: Long, state: String)
}
