package app.ripple.coach

import app.ripple.claude.Claude
import app.ripple.claude.ClaudeReply
import app.ripple.claude.TalkRequest
import app.ripple.core.RippleDay
import app.ripple.data.CallPurpose
import app.ripple.data.Entries
import app.ripple.data.Message
import app.ripple.data.Messages
import app.ripple.data.Notebook
import app.ripple.data.RecordCopy
import app.ripple.data.Records
import app.ripple.data.Trials
import java.time.Clock
import java.time.OffsetDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

/** Whether every message was dealt with, and if not, what stood in the way. */
enum class AnswerOutcome { Done, Offline, Busy, KeyTrouble }

/** What the coach is doing right now. */
enum class Doing { Thinking, LookingAtRecord }

/** Answers what the user says to it. Nothing here can change the record: see [Tools]. */
class Coach(
    private val claude: Claude,
    private val messages: Messages,
    private val records: Records,
    private val entries: Entries,
    private val notebook: Notebook,
    private val trials: Trials,
    private val sharing: GlucoseSharing,
    private val clock: Clock
) {
    private val _doing = MutableStateFlow<Doing?>(null)

    /** Null while it does nothing. */
    val doing: StateFlow<Doing?> = _doing.asStateFlow()

    /** Answers whatever waits for an answer, and what comes in meanwhile. */
    suspend fun answer(): AnswerOutcome {
        while (true) {
            // Each try may have paid for a part of the answer, so after a few, going on is for the user to say.
            val (tired, waiting) = messages.waiting().partition { it.tries >= TRIES }
            messages.fail(tired)
            if (waiting.isEmpty()) return AnswerOutcome.Done
            // One that failed is left out, since it may be why.
            val before = messages.last(MESSAGES).filter { it.state == Message.State.Said }
            _doing.value = Doing.Thinking
            val outcome = try {
                answer(before, waiting)
            } finally {
                _doing.value = null
            }
            if (outcome != AnswerOutcome.Done) return outcome
        }
    }

    private suspend fun answer(before: List<Message>, waiting: List<Message>): AnswerOutcome {
        // The ones to answer go last, also when the coach said something in between.
        val turns = (before + waiting).map { TalkRequest.Turn(it.by == Message.By.User, it.asSent()) }
        // The first has to be the user's, but the coach may have begun, with a question or the weekly note.
        val opening = listOfNotNull(TalkRequest.Turn(byUser = true, OPENING).takeUnless { turns.first().byUser })
        val now = OffsetDateTime.now(clock)
        val record = records.take(RippleDay.of(now), withGlucose = sharing.isOn.value)
        val notes = notebook.all.first()
        // Counted before it begins, since Android may stop it at any time.
        messages.countTry(waiting)
        val reply = RecordCopy.of(record).use { copy ->
            val said = (before + waiting).filter { it.by == Message.By.User }
            val noteTools = NoteTools(notebook, notes, record.today)
            val tools = Tools(
                RecordTools(record, copy),
                LogTool(record, entries, said),
                noteTools,
                TrialTools(trials, noteTools, record.today)
            )
            val request = TalkRequest(
                purpose = CallPurpose.Conversation,
                instructions = listOf(INSTRUCTIONS),
                turns = opening + turns,
                note = surroundings(record, now, trials.all.first(), notes),
                tools = tools.all,
                searches = SEARCHES,
                steps = STEPS
            )
            claude.talk(request) { call ->
                _doing.value = Doing.LookingAtRecord
                tools.use(call).also { _doing.value = Doing.Thinking }
            } to tools.work
        }
        val (answer, work) = reply
        return when (answer) {
            is ClaudeReply.Ok -> {
                messages.answer(waiting, answer.answer.text, work.with(answer.answer))
                AnswerOutcome.Done
            }

            ClaudeReply.Unusable -> {
                messages.fail(waiting)
                AnswerOutcome.Done
            }

            is ClaudeReply.Refused -> {
                messages.fail(waiting, answer.reason)
                AnswerOutcome.Done
            }

            ClaudeReply.Offline -> {
                // Without a connection it may wait for as long as it takes.
                messages.countTry(waiting, by = -1)
                AnswerOutcome.Offline
            }

            ClaudeReply.Busy -> AnswerOutcome.Busy

            ClaudeReply.KeyTrouble -> {
                messages.countTry(waiting, by = -1)
                AnswerOutcome.KeyTrouble
            }
        }
    }

    private companion object {
        /** How far back the conversation goes that it is given. */
        const val MESSAGES = 30
        const val TRIES = 4
        const val OPENING = "(From the app, not from the user: you spoke first here.)"
        const val SEARCHES = 5
        const val STEPS = 15
    }
}
