package app.ripple.coach

import app.ripple.claude.Claude
import app.ripple.claude.ClaudeReply
import app.ripple.claude.TalkRequest
import app.ripple.core.RippleDay
import app.ripple.data.CallPurpose
import app.ripple.data.Entries
import app.ripple.data.Message
import app.ripple.data.Messages
import app.ripple.data.RecordCopy
import app.ripple.data.Records
import app.ripple.data.Work
import java.time.Clock
import java.time.OffsetDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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
    private val sharing: GlucoseSharing,
    private val clock: Clock
) {
    private val _doing = MutableStateFlow<Doing?>(null)

    /** Null while it does nothing. */
    val doing: StateFlow<Doing?> = _doing.asStateFlow()

    /** Answers whatever waits for an answer, and what comes in meanwhile. */
    suspend fun answer(): AnswerOutcome {
        while (true) {
            val talk = messages.last(MESSAGES)
            val waiting = talk.filter { it.state == Message.State.Waiting }
            if (waiting.isEmpty()) return AnswerOutcome.Done
            _doing.value = Doing.Thinking
            val outcome = try {
                answer(talk - waiting.toSet(), waiting)
            } finally {
                _doing.value = null
            }
            if (outcome != AnswerOutcome.Done) return outcome
        }
    }

    /** Leaves the messages that wait without an answer, after trying for long enough. */
    suspend fun giveUp() = messages.fail(messages.last(MESSAGES).filter { it.state == Message.State.Waiting })

    private suspend fun answer(before: List<Message>, waiting: List<Message>): AnswerOutcome {
        // The first has to be the user's. The ones to answer go last, also when the coach said something in between.
        val turns = before.dropWhile { it.by == Message.By.Coach } + waiting
        val now = OffsetDateTime.now(clock)
        val record = records.take(RippleDay.of(now), withGlucose = sharing.isOn.value)
        val reply = RecordCopy.of(record).use { copy ->
            val tools = Tools(record, copy, entries, said = (before + waiting).filter { it.by == Message.By.User })
            val request = TalkRequest(
                purpose = CallPurpose.Conversation,
                instructions = listOf(INSTRUCTIONS),
                turns = turns.map { TalkRequest.Turn(it.by == Message.By.User, it.asSent()) },
                note = stateOf(record, now),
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
                val sources = answer.answer.sources.map { Work.Source(it.title, it.url) }
                messages.answer(
                    waiting,
                    answer.answer.text,
                    work.copy(searches = answer.answer.searches, sources = sources)
                )
                AnswerOutcome.Done
            }

            ClaudeReply.Unusable -> {
                messages.fail(waiting)
                AnswerOutcome.Done
            }

            ClaudeReply.Offline -> AnswerOutcome.Offline

            ClaudeReply.Busy -> AnswerOutcome.Busy

            ClaudeReply.KeyTrouble -> AnswerOutcome.KeyTrouble
        }
    }

    private companion object {
        /** How far back the conversation goes that it is given. */
        const val MESSAGES = 30
        const val SEARCHES = 5
        const val STEPS = 15
    }
}
