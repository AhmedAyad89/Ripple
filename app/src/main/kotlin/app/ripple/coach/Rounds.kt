package app.ripple.coach

import app.ripple.claude.Claude
import app.ripple.claude.ClaudeReply
import app.ripple.claude.Said
import app.ripple.claude.TalkRequest
import app.ripple.core.RippleDay
import app.ripple.data.CallPurpose
import app.ripple.data.Message
import app.ripple.data.Messages
import app.ripple.data.Notebook
import app.ripple.data.Record
import app.ripple.data.RecordCopy
import app.ripple.data.Records
import app.ripple.data.Trials
import app.ripple.data.Work
import java.time.Clock
import java.time.DayOfWeek
import java.time.OffsetDateTime
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.flow.first

/** What came of a round. Only a new weekly note is something to tell the user about. */
enum class RoundOutcome { Nothing, WeeklyNote, TryAgain }

/**
 * What the coach does without being asked: each morning a daily look at what is new, which only adds to its notes, and
 * once a week a review, which writes the weekly note.
 */
class Rounds(
    private val claude: Claude,
    private val messages: Messages,
    private val records: Records,
    private val notebook: Notebook,
    private val trials: Trials,
    private val sharing: GlucoseSharing,
    private val state: RoundsState,
    private val clock: Clock
) {
    /** Does what is due, if anything is. Costs nothing when not. */
    suspend fun run(): RoundOutcome {
        val now = OffsetDateTime.now(clock)
        if (!state.isOn.value || now.hour < MORNING) return RoundOutcome.Nothing
        val today = RippleDay.of(now)
        val lastWeek = RippleDay(today.date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))) - 7
        val isReviewDue = state.reviewed.let { it == null || it < lastWeek }
        if (!isReviewDue && state.looked.let { it != null && it >= today }) return RoundOutcome.Nothing

        val record = records.take(today, withGlucose = sharing.isOn.value)
        if (isReviewDue) {
            if (record.isAnythingLogged(lastWeek, lastWeek + 6)) return review(record, lastWeek, now)
            state.reviewed = lastWeek
        }
        // The first time only yesterday. After a long break the days before are left to the weekly review.
        val since = maxOf(state.looked ?: (today - 1), today - 7)
        if (record.isAnythingLogged(since, today - 1)) return look(record, since, now)
        state.looked = today
        return RoundOutcome.Nothing
    }

    private fun Record.isAnythingLogged(first: RippleDay, last: RippleDay) = entries.any { it.day in first..last }

    private suspend fun look(record: Record, since: RippleDay, now: OffsetDateTime): RoundOutcome {
        val question = QuestionTool(isOpen = isQuestionOpen())
        val turn = Turn(
            CallPurpose.DailyLook,
            DAILY_LOOK,
            "These are the days since your last look:\n\n" +
                record.describe(record.days.filter { it in since..record.today - 1 }),
            mayRewrite = false,
            searches = 0,
            steps = 5
        )
        return turn.take(record, now, question, onUnusable = { state.looked = record.today }) { _, work ->
            question.question?.let { messages.leave(it, work.copy(isQuestion = true)) }
            state.looked = record.today
            RoundOutcome.Nothing
        }
    }

    private suspend fun review(record: Record, week: RippleDay, now: OffsetDateTime): RoundOutcome {
        val before = notebook.weekly()?.let { "\n\nYour last weekly note, from ${it.at?.toLocalDate()}:\n${it.body}" }
        val turn = Turn(
            CallPurpose.WeeklyReview,
            WEEKLY_REVIEW,
            "This is about the week from $week to ${week + 6}. The weeks up to it, counted by the app:\n" +
                (4 downTo 0).joinToString("\n") { record.countWeek(week - 7 * it) } +
                "\n\nIts days:\n\n" + record.describe(record.days.filter { it in week..week + 6 }) + before.orEmpty(),
            mayRewrite = true,
            searches = 3,
            steps = 20
        )
        val done = {
            state.reviewed = week
            // It has seen the days that the daily look would.
            state.looked = record.today
        }
        return turn.take(record, now, question = null, onUnusable = done) { said, work ->
            notebook.writeWeekly(said.text)
            messages.leave(said.text, work.copy(week = week.toString()))
            done()
            RoundOutcome.WeeklyNote
        }
    }

    private suspend fun isQuestionOpen() =
        messages.last(LATELY).takeLastWhile { it.by == Message.By.Coach }.any { it.work.isQuestion }

    private inner class Turn(
        val purpose: CallPurpose,
        val task: String,
        val brief: String,
        val mayRewrite: Boolean,
        val searches: Int,
        val steps: Int
    ) {
        /** Has Claude do it, and [onDone] keep what came of it. After a few tries it is left until tomorrow. */
        suspend fun take(
            record: Record,
            now: OffsetDateTime,
            question: QuestionTool?,
            onUnusable: () -> Unit,
            onDone: suspend (Said, Work) -> RoundOutcome
        ): RoundOutcome {
            val round = "$purpose ${record.today}"
            val tries = state.tries(round)
            if (tries >= TRIES) return RoundOutcome.Nothing
            state.setTries(round, tries + 1)
            val notes = notebook.all.first()
            val (reply, work) = RecordCopy.of(record).use { copy ->
                val noteTools = NoteTools(notebook, notes, record.today, mayRewrite)
                val sets = listOfNotNull(
                    RecordTools(record, copy),
                    noteTools,
                    TrialTools(trials, noteTools, record.today),
                    question
                )
                val tools = Tools(*sets.toTypedArray())
                val request = TalkRequest(
                    purpose = purpose,
                    instructions = listOf(INSTRUCTIONS, task),
                    turns = listOf(TalkRequest.Turn(byUser = true, "(From the app, not from the user.)\n$brief")),
                    note = surroundings(record, now, trials.all.first(), notes),
                    tools = tools.all,
                    searches = searches,
                    steps = steps
                )
                claude.talk(request, tools::use) to tools.work
            }
            return when (reply) {
                is ClaudeReply.Ok -> onDone(reply.answer, work.with(reply.answer))

                ClaudeReply.Unusable -> {
                    onUnusable()
                    RoundOutcome.Nothing
                }

                ClaudeReply.Busy -> RoundOutcome.TryAgain

                // Nothing was paid for, so these don't count.
                ClaudeReply.Offline -> RoundOutcome.TryAgain.also { state.setTries(round, tries) }

                ClaudeReply.KeyTrouble -> RoundOutcome.Nothing.also { state.setTries(round, tries) }
            }
        }
    }

    private companion object {
        /** The hour from which on the day before is over, and last night is likely to have come in. A guess. */
        const val MORNING = 7
        const val TRIES = 3

        /** How far back an open question still counts, in messages. */
        const val LATELY = 30
    }
}
