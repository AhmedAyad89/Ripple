package app.ripple.coach

import app.ripple.claude.Claude
import app.ripple.claude.ClaudeReply
import app.ripple.claude.Said
import app.ripple.claude.TalkRequest
import app.ripple.core.ReadingStatus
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
        // It does nothing by itself before the user has talked with it, and knows that it works.
        if (!messages.isAnyAnswered()) return RoundOutcome.Nothing
        val today = RippleDay.of(now)
        val lastWeek = RippleDay(today.date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))) - 7
        val isReviewDue = state.tries(CallPurpose.WeeklyReview, lastWeek) < TRIES &&
            messages.lastWeekly().let { it == null || it < lastWeek }
        val isLookDue =
            state.tries(CallPurpose.DailyLook, today) < TRIES && state.looked.let { it == null || it < today }
        if (!isReviewDue && !isLookDue) return RoundOutcome.Nothing

        val record = records.take(today, withGlucose = sharing.isOn.value)
        if (isReviewDue) {
            val sunday = lastWeek + 6
            if (record.isAnythingLogged(lastWeek, sunday)) {
                return if (waitsFor(record, lastWeek, sunday)) RoundOutcome.TryAgain else review(record, lastWeek, now)
            }
            leaveAt(CallPurpose.WeeklyReview, lastWeek)
        }
        if (!isLookDue) return RoundOutcome.Nothing
        // The first time only yesterday. After a long break the days before are left to the weekly review.
        val since = maxOf(state.looked ?: (today - 1), today - 7)
        if (record.isAnythingLogged(since, today - 1)) {
            return if (waitsFor(record, since, today - 1)) RoundOutcome.TryAgain else look(record, since, now)
        }
        state.looked = today
        return RoundOutcome.Nothing
    }

    private fun Record.isAnythingLogged(first: RippleDay, last: RippleDay) = entries.any { it.day in first..last }

    /**
     * Whether to come back later, because an entry of these days is still to be read. After a look those days count as
     * seen, so it would miss what is in it. One that never gets read holds it up only for [WAITS] tries.
     */
    private fun waitsFor(record: Record, first: RippleDay, last: RippleDay): Boolean {
        val waits = state.waits(record.today)
        val isWaiting = waits < WAITS &&
            record.entries.any { it.day in first..last && it.status == ReadingStatus.Pending }
        if (isWaiting) state.setWaits(record.today, waits + 1)
        return isWaiting
    }

    /** No more of [purpose] for [day]. */
    private fun leaveAt(purpose: CallPurpose, day: RippleDay) = state.setTries(purpose, day, TRIES)

    private suspend fun look(record: Record, since: RippleDay, now: OffsetDateTime): RoundOutcome {
        val question = QuestionTool(isOpen = isQuestionOpen())
        val turn = Turn(
            CallPurpose.DailyLook,
            record.today,
            DAILY_LOOK,
            "These are the days since your last look:\n\n" +
                record.describe(record.days.filter { it in since..record.today - 1 }),
            NoteTools.Occasion.DailyLook,
            searches = 0,
            steps = 5
        )
        // What it says at the end is for nobody, so it doesn't matter when that is no answer.
        return turn.take(record, now, question) { _, work ->
            question.question?.let { messages.leave(it, work.copy(isQuestion = true)) }
            state.looked = record.today
            RoundOutcome.Nothing
        }
    }

    private suspend fun review(record: Record, week: RippleDay, now: OffsetDateTime): RoundOutcome {
        val before = notebook.weekly()?.let { "\n\nYour last weekly note, from ${it.at?.toLocalDate()}:\n${it.body}" }
        val turn = Turn(
            CallPurpose.WeeklyReview,
            week,
            WEEKLY_REVIEW,
            "This is about the week from $week to ${week + 6}. The weeks up to it, counted by the app:\n" +
                (4 downTo 0).joinToString("\n") { record.countWeek(week - 7 * it) } +
                "\n\nIts days:\n\n" + record.describe(record.days.filter { it in week..week + 6 }) + before.orEmpty(),
            NoteTools.Occasion.WeeklyReview,
            searches = 3,
            steps = 20
        )
        return turn.take(record, now, question = null) { said, work ->
            if (said == null) {
                leaveAt(CallPurpose.WeeklyReview, week)
                return@take RoundOutcome.Nothing
            }
            messages.leaveWeekly(week, said.text, work, notebook)
            // It has seen the days of that week. Those since then are for the daily look.
            state.looked = maxOf(state.looked ?: (week + 7), week + 7)
            RoundOutcome.WeeklyNote
        }
    }

    private suspend fun isQuestionOpen() =
        messages.last(LATELY).takeLastWhile { it.by == Message.By.Coach }.any { it.work.isQuestion }

    private inner class Turn(
        val purpose: CallPurpose,
        /** What its tries are counted for. */
        val day: RippleDay,
        val task: String,
        val brief: String,
        val occasion: NoteTools.Occasion,
        val searches: Int,
        val steps: Int
    ) {
        /** Has Claude do it, and [onDone] keep what came of it, with null when Claude had no answer. */
        suspend fun take(
            record: Record,
            now: OffsetDateTime,
            question: QuestionTool?,
            onDone: suspend (Said?, Work) -> RoundOutcome
        ): RoundOutcome {
            val tries = state.tries(purpose, day)
            state.setTries(purpose, day, tries + 1)
            val notes = notebook.all.first()
            val (reply, work) = RecordCopy.of(record).use { copy ->
                val noteTools = NoteTools(notebook, notes, record.today, occasion)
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
                    steps = steps,
                    keepsAll = false
                )
                claude.talk(request, tools::use) to tools.work
            }
            return when (reply) {
                is ClaudeReply.Ok -> onDone(reply.answer, work.with(reply.answer))

                ClaudeReply.Unusable, is ClaudeReply.Refused -> onDone(null, work)

                // The next run tries again, hours later, so that trouble that passes doesn't use up all tries.
                ClaudeReply.Busy -> RoundOutcome.Nothing

                // Nothing was paid for, so these don't count.
                ClaudeReply.Offline -> RoundOutcome.TryAgain.also { state.setTries(purpose, day, tries) }

                ClaudeReply.KeyTrouble -> RoundOutcome.Nothing.also { state.setTries(purpose, day, tries) }
            }
        }
    }

    private companion object {
        /** The hour from which on the day before is over, and last night is likely to have come in. A guess. */
        const val MORNING = 7
        const val TRIES = 3

        /** Android waits longer from one to the next, so that they come to about half an hour. */
        const val WAITS = 6

        /** How far back an open question still counts, in messages. */
        const val LATELY = 30
    }
}
