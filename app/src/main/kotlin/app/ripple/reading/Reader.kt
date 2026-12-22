package app.ripple.reading

import app.ripple.claude.Claude
import app.ripple.claude.ClaudeReply
import app.ripple.core.Change
import app.ripple.core.Entry
import app.ripple.core.EntryId
import app.ripple.core.EntryKind
import app.ripple.core.FoodName
import app.ripple.data.Photos
import app.ripple.data.Readings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Whether everything that waited was dealt with, and if not, what stood in the way. */
enum class ReadOutcome { Done, Offline, Busy, KeyTrouble }

/** Has Claude read what waits to be read, and keeps what it says. */
class Reader(private val claude: Claude, private val readings: Readings, private val photos: Photos) {

    /** Reads every pending entry, then tags the foods added by tap. */
    suspend fun catchUp(): ReadOutcome {
        val tried = mutableSetOf<Pair<EntryId, Int>>()
        var outcome = ReadOutcome.Done
        while (true) {
            // Asked again after each one, so an entry logged meanwhile is read next, and so is one that was corrected.
            val entry = readings.pending().firstOrNull { it.asSent !in tried } ?: break
            tried += entry.asSent
            when (read(entry)) {
                ReadOutcome.Done -> Unit

                // It may be only this one, so the others still get their turn.
                ReadOutcome.Busy -> outcome = ReadOutcome.Busy

                ReadOutcome.Offline -> return ReadOutcome.Offline

                ReadOutcome.KeyTrouble -> return ReadOutcome.KeyTrouble
            }
        }
        val tagging = tagFoods()
        return if (tagging == ReadOutcome.Done) outcome else tagging
    }

    private suspend fun read(entry: Entry): ReadOutcome {
        val jpegs = withContext(Dispatchers.IO) {
            (entry.kind as EntryKind.Free).photos.map(photos::file).filter { it.exists() }.map { it.readBytes() }
        }
        if (jpegs.isEmpty() && !entry.hasWords) {
            // Its photo is gone, so there is nothing to ask about.
            readings.fail(entry)
            return ReadOutcome.Done
        }
        val reply = claude.ask(readingRequest(entry, jpegs, readings.foods()))
        if (reply is ClaudeReply.Ok && store(entry, reply)) return ReadOutcome.Done
        return outcomeOf(reply).also { if (it == ReadOutcome.Done) readings.fail(entry) }
    }

    /** False when the reply makes no sense. */
    private suspend fun store(entry: Entry, reply: ClaudeReply.Ok<String>): Boolean {
        val (reading, occurredAt) = try {
            parseReply<ReadingReply>(reply.answer).let { it.toReading(entry) to it.timeOf(entry) }
        } catch (_: IllegalArgumentException) {
            return false
        }
        readings.store(entry, reading, occurredAt, reply.answer, reply.model, PROMPT_VERSION)
        return true
    }

    private suspend fun tagFoods(): ReadOutcome {
        val foods = readings.untaggedFoods()
        if (foods.isEmpty()) return ReadOutcome.Done
        val reply = claude.ask(taggingRequest(foods))
        val outcome = outcomeOf(reply)
        if (outcome == ReadOutcome.Done) {
            val tags = (reply as? ClaudeReply.Ok)?.let(::tagsIn).orEmpty()
            // One it said nothing useful about gets no tags, rather than being asked about again every time.
            foods.forEach { readings.tag(it, tags[it].orEmpty()) }
        }
        return outcome
    }

    private fun tagsIn(reply: ClaudeReply.Ok<String>): Map<FoodName, List<String>> = try {
        parseReply<TaggingReply>(reply.answer).foods.associate { FoodName.of(it.food) to it.tags }
    } catch (_: IllegalArgumentException) {
        emptyMap()
    }

    private fun outcomeOf(reply: ClaudeReply<String>) = when (reply) {
        is ClaudeReply.Ok, ClaudeReply.Unusable, is ClaudeReply.Refused -> ReadOutcome.Done
        ClaudeReply.Offline -> ReadOutcome.Offline
        ClaudeReply.Busy -> ReadOutcome.Busy
        ClaudeReply.KeyTrouble -> ReadOutcome.KeyTrouble
    }

    private val Entry.hasWords
        get() = (kind as EntryKind.Free).text.isNotBlank() || corrections.any { it.change is Change.Words }

    /** An entry as it goes to Claude. With one more correction it is another one. */
    private val Entry.asSent get() = id to corrections.size
}
