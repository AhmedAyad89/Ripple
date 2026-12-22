package app.ripple.imports

import android.content.Context
import androidx.room3.executeSQL
import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import androidx.test.core.app.ApplicationProvider
import app.ripple.RippleApp
import app.ripple.core.Change
import app.ripple.core.Entry
import app.ripple.core.EntryKind
import app.ripple.core.HealthData
import app.ripple.core.ReadingStatus
import app.ripple.core.RippleDay
import app.ripple.data.Entries
import app.ripple.data.Glucose
import app.ripple.data.HealthEvents
import app.ripple.data.Photos
import app.ripple.data.Readings
import app.ripple.data.TestClock
import app.ripple.data.count
import app.ripple.data.inMemoryDatabase
import app.ripple.reading.FakeClaude
import app.ripple.reading.Reader
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.zip.ZipInputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OldRippleTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = TestClock(Instant.parse("2026-12-21T14:00:00Z"), ZoneId.of("Europe/Berlin"))
    private val database = inMemoryDatabase()
    private var wakes = 0
    private val entries = Entries(database, clock, wake = { wakes++ })
    private val photoFolder = File(context.filesDir, "photos")
    private val health = HealthEvents(database)
    private val glucose = Glucose(database)
    private val oldRipple = OldRipple(context, entries, Photos(photoFolder), health, glucose, clock)
    private val from = RippleDay(LocalDate.parse("2026-01-01"))
    private val to = RippleDay(LocalDate.parse("2026-12-31"))

    @After
    fun close() = database.close()

    private val unpacked = File(context.filesDir, "old-ripple")

    private suspend fun look(zip: ByteArray): OldRecord = oldRipple.look { zip.inputStream() }!!

    private suspend fun bringOver(zip: ByteArray = oldExport(context)) {
        oldRipple.bringOver(look(zip))
    }

    /** False when it threw. */
    private suspend fun comesOver(zip: ByteArray): Boolean = try {
        bringOver(zip)
        true
    } catch (_: Exception) {
        false
    }

    private suspend fun all(): List<Entry> = entries.between(from, to).first()

    private val Entry.words get() = (kind as EntryKind.Free).text
    private val Entry.photos get() = (kind as EntryKind.Free).photos

    @Test
    fun `what was logged comes over, and only the last two months wait to be read`() = runBlocking {
        bringOver()
        val all = all().associateBy { it.words }
        assertEquals(
            setOf(
                "rice bowl for lunch\nno onion\nhalf of it",
                "",
                "Yoghurt",
                "Slept badly",
                "Climbing, 90 min",
                "new shoes"
            ),
            all.keys
        )
        val bowl = all.getValue("rice bowl for lunch\nno onion\nhalf of it")
        assertEquals("2026-12-10T13:00+01:00", bowl.occurredAt.toString())
        assertEquals(ReadingStatus.Pending, bowl.status)
        assertEquals("until it is read", "Rice bowl", bowl.reading?.meal?.name)
        assertEquals(bowl.occurredAt.toInstant(), bowl.createdAt)
        assertTrue(File(photoFolder, bowl.photos.single()).exists())

        val pasta = all.getValue("")
        assertEquals("in summer time", "2026-08-10T19:00+02:00", pasta.occurredAt.toString())
        assertEquals(ReadingStatus.Ready to "Pasta", pasta.status to pasta.reading?.meal?.name)
        assertEquals(1, pasta.photos.size)
        val yoghurt = all.getValue("Yoghurt")
        assertEquals("its photo is gone", EntryKind.Free("Yoghurt"), yoghurt.kind)
        assertEquals(ReadingStatus.Ready, yoghurt.status)
        assertEquals(null, all.getValue("Slept badly").reading)
        assertEquals("the caller wakes the reader once", 0, wakes)
        assertFalse(unpacked.exists())
    }

    @Test
    fun `what the user said and named comes over as theirs, and the rest only as a name`() = runBlocking {
        fun events(first: Int, day: String): List<String> {
            var id = first
            fun event(
                type: String,
                text: String,
                source: Int,
                details: String? = null,
                photo: String? = null,
                minutes: Int? = null
            ) = oldEvent(
                id, "${day}T10:${10 + id % 100}+01:00", type, text, source, details, photo, minutes,
                externalId = "x$id".takeIf { source == FROM_HEALTH || source == FROM_WALKING }
            ).also { id++ }
            return listOf(
                event(
                    "MEAL",
                    "Chicken rice",
                    BY_AI,
                    """{"summary":"Chicken rice","transcript":"lunch","added":["no onion"],
                        "photos":[{"path":"meals/1.jpg","note":"half of it"}]}"""
                ),
                event("MEAL", "Sunday rice", BY_AI, """{"summary":"Rice","transcript":"lunch","nameByHand":true}"""),
                event("MEAL", "croissant", BY_AI, """{"transcript":"croissant"}"""),
                event("MEAL", "Lentil soup", BY_AI, """{"added":["large portion"]}"""),
                event("MEAL", "Sunday lunch", BY_AI, """{"transcript":"roast","nameByHand":true}"""),
                event("MEAL", "", BY_AI, """{"summary":"Toast","transcript":"two slices","nameByHand":true}"""),
                event("MEAL", "Curry", BY_AI, "{broken", photo = "meals/1.jpg"),
                event(
                    "MEAL",
                    "A cat",
                    BY_AI,
                    """{"summary":"A cat","notFood":true,"photos":[{"path":"meals/1.jpg"}]}"""
                ),
                event(
                    "MEAL",
                    "Our cat",
                    BY_AI,
                    """{"summary":"A cat","notFood":true,"nameByHand":true,"added":["hi"]}"""
                ),
                event("MEAL", "onions bought", BY_AI, """{"notFood":true}"""),
                event("MEAL", "Pasta", BY_AI, """{"summary":"Pasta","photos":[{"path":"meals/gone.jpg"}]}"""),
                event("MEAL", "Yoghurt", BY_HAND),
                event("NOTE", "Tired", BY_HAND, photo = "meals/1.jpg"),
                event("ACTIVITY", "Climbing", BY_HAND, minutes = 90),
                event("ACTIVITY", "Running", FROM_HEALTH, """{"note":"new shoes"}""", minutes = 40),
                event("ACTIVITY", "Walk", FROM_WALKING, """{"note":"with the dog"}""", minutes = 20),
                event("ACTIVITY", "Walk", FROM_WALKING, minutes = 20),
                event("SLEEP", "Sleep", FROM_HEALTH, "{broken", minutes = 40)
            )
        }
        // The words, the photos, what it is called, whether it is a meal and what the user named it.
        val expected = listOf(
            "lunch|no onion|half of it, 1, Chicken rice, meal, null",
            "lunch, 0, Sunday rice, meal, Sunday rice",
            "croissant, 0, croissant, meal, null",
            "Lentil soup|large portion, 0, Lentil soup, meal, null",
            "roast, 0, Sunday lunch, meal, Sunday lunch",
            "two slices, 0, Toast, meal, null",
            "Curry, 1, Curry, meal, null",
            ", 1, A cat, no meal, null",
            "hi, 0, Our cat, no meal, Our cat",
            "onions bought, 0, onions bought, no meal, null",
            "Pasta, 0, Pasta, meal, null",
            "Yoghurt, 0, Yoghurt, meal, null",
            "Tired, 1, null, no meal, null",
            "Climbing, 90 min, 0, null, no meal, null",
            "new shoes, 0, null, no meal, null",
            "with the dog, 0, null, no meal, null"
        )
        val changes = listOf("DELETE FROM events") + events(100, "2026-07-10") + events(200, "2026-12-10")
        bringOver(oldExport(context, *changes.toTypedArray()))

        val (old, recent) = all().reversed().partition { it.occurredAt.monthValue == 7 }
        for ((some, status) in listOf(old to ReadingStatus.Ready, recent to ReadingStatus.Pending)) {
            assertEquals(
                expected,
                some.map {
                    val meal = it.reading?.meal
                    val named = it.corrections.map { made -> made.change as Change.Rename }.singleOrNull()?.name
                    if (meal != null) assertEquals(it.reading?.title, meal.name)
                    listOf(
                        it.words.replace("\n", "|"),
                        it.photos.size,
                        it.reading?.title,
                        if (meal == null) "no meal" else "meal",
                        named
                    ).joinToString()
                }
            )
            assertEquals(setOf(status), some.map { it.status }.toSet())
        }
    }

    @Test
    fun `once Claude has read one, the time and the user's name for it hold`() = runBlocking {
        bringOver()
        val claude = FakeClaude()
        repeat(4) {
            claude.answers(
                """{"title":"Read","occurredAt":"2026-12-09T08:00","symptoms":[],"meal":{"name":"Claude's name",
                    "eatenOut":false,"portion":null,"ingredients":[],"leftOut":[]}}"""
            )
        }
        Reader(claude, Readings(database, clock), Photos(photoFolder)).catchUp()
        val bowl = all().single { it.words.startsWith("rice bowl") }
        assertEquals(ReadingStatus.Ready, bowl.status)
        assertEquals("Read" to "Rice bowl", bowl.reading?.title to bowl.reading?.meal?.name)
        assertEquals("2026-12-10T13:00+01:00", bowl.occurredAt.toString())
        assertEquals("Claude's name", all().single { it.words == "Slept badly" }.reading?.meal?.name)
        assertEquals("the numbers stay", 6, entries.oldIds().size)
    }

    @Test
    fun `each entry keeps its number and name, and whether it was a meal`() = runBlocking {
        val cat = """{"summary":"A cat","notFood":true}"""
        bringOver(
            oldExport(
                context,
                "DELETE FROM events WHERE id > 4",
                oldEvent(9, "2026-12-12T12:00+01:00", "MEAL", "A cat", BY_AI, cat)
            )
        )
        val rows = database.useReaderConnection { connection ->
            connection.usePrepared(
                "SELECT old_id || '|' || ifnull(old_name, '-') || '|' || old_is_meal FROM entry ORDER BY old_id"
            ) { buildList { while (it.step()) add(it.getText(0)) } }
        }
        assertEquals(listOf("1|Rice bowl|1", "2|Pasta|1", "3|Yoghurt|1", "4|-|0", "9|A cat|0"), rows)
    }

    @Test
    fun `only the last two months are read again`() = runBlocking {
        val zip = oldExport(
            context,
            "DELETE FROM events",
            oldEvent(1, "2026-10-21T14:59+01:00", "NOTE", "just too old"),
            oldEvent(2, "2026-10-21T15:00+01:00", "NOTE", "just not"),
            oldEvent(3, "2026-10-21T10:00+01:00", "SLEEP", "", FROM_HEALTH, """{"note":"slept in"}""", null, 480, "n")
        )
        val found = look(zip)
        assertEquals(2, found.toRead)
        oldRipple.bringOver(found)
        assertEquals(
            setOf("just not", "slept in"),
            all().filter { it.status == ReadingStatus.Pending }.map { it.words }.toSet()
        )
    }

    @Test
    fun `a note on a night is on the night's day`() = runBlocking {
        val note = """UPDATE events SET details = '{"note":"woke at 4"}' WHERE externalId = 'night'"""
        bringOver(oldExport(context, note))
        val entry = all().single { it.words == "woke at 4" }
        assertEquals("2026-12-11T07:00+01:00", entry.occurredAt.toString())
        val day = RippleDay.of(entry.occurredAt)
        assertEquals("night", health.sessions(day, day).first().first().externalId)
    }

    @Test
    fun `nights, workouts, samples and glucose come over`() = runBlocking {
        bringOver()
        val (night, run) = health.sessions(from, to).first()
        assertEquals("night" to HealthData.Sleep(20, 300, 80, 80), night.externalId to night.data)
        assertEquals("2026-12-11T07:00+01:00", night.end.toString())
        assertEquals("run" to HealthData.Workout("Running"), run.externalId to run.data)
        assertEquals(
            listOf(
                """beats heart_rate {"beats":[[0,60],[60,65]]}""",
                """resting resting_heart_rate {"bpm":52}""",
                """steps steps {"count":90}"""
            ),
            samples()
        )
        assertEquals(
            listOf(120 to "MADE-UP-1"),
            glucose.on(RippleDay(LocalDate.parse("2026-12-10"))).first().map {
                it.mgdl to
                    it.sensor
            }
        )
    }

    @Test
    fun `doing it again changes nothing, and what is here already stays`() = runBlocking {
        val richer =
            night("night", "2026-12-10T23:00+01:00", "2026-12-11T07:01+01:00", HealthData.Sleep(25, 300, 80, 76))
        health.keep(listOf(richer))
        val zip = oldExport(context)
        val first = look(zip)
        assertEquals(OldRecord(entries = 6, toRead = 4, sessions = 2, readings = 1), first)
        oldRipple.bringOver(first)
        entries.delete(all().first { it.words == "Yoghurt" }.id)
        val photos = photoFolder.list()!!.size
        val again = look(zip)
        assertEquals("nothing is left to read", OldRecord(entries = 6, toRead = 0, sessions = 2, readings = 1), again)
        oldRipple.bringOver(again)
        assertEquals(5, all().size)
        assertEquals("the deleted one stays deleted", 6, database.count("entry"))
        assertEquals(photos, photoFolder.list()!!.size)
        assertEquals(richer, health.sessions(from, to).first().first())
        assertEquals(1, database.count("glucose_reading"))
    }

    @Test
    fun `a later export adds only what is new, whatever changed in old Ripple meanwhile`() = runBlocking {
        val walk = """{"note":"with the dog"}"""
        fun walk(id: Int, minutes: Int) =
            oldEvent(id, "2026-12-12T12:00+01:00", "ACTIVITY", "Walk", FROM_WALKING, walk, null, minutes, "walk:12")
        bringOver(oldExport(context, walk(20, minutes = 30)))
        val before = all()
        val later = oldExport(
            context,
            walk(21, minutes = 31),
            "UPDATE events SET timestamp = timestamp - 14400000, text = 'Brunch' WHERE id = 1",
            "UPDATE events SET timestamp = timestamp + 60000, text = 'Slept fine' WHERE id = 4",
            oldEvent(22, "2026-12-11T10:00+01:00", "NOTE", "new")
        )
        val found = look(later)
        assertEquals(1, found.toRead)
        oldRipple.bringOver(found)
        val new = all() - before.toSet()
        assertEquals(listOf("new" to ReadingStatus.Pending), new.map { it.words to it.status })
        assertEquals(before.size + 1, all().size)
    }

    @Test
    fun `entries of the same moment all come over`() = runBlocking {
        val time = "2026-12-12T12:00+01:00"
        entries.save(EntryKind.Free("logged here"), OffsetDateTime.parse(time))
        clock.now = OffsetDateTime.parse(time).toInstant()
        entries.save(EntryKind.Free("logged here too"), OffsetDateTime.parse(time))
        // Numbers a thousand apart, in the same second.
        bringOver(oldExport(context, oldEvent(20, time, "NOTE", "one"), oldEvent(1020, time, "NOTE", "two")))
        assertEquals(
            setOf("logged here", "logged here too", "one", "two"),
            all().filter { it.occurredAt == OffsetDateTime.parse(time) }.map { it.words }.toSet()
        )
    }

    @Test
    fun `without room for a photo it breaks off, and can be finished later`() = runBlocking {
        // Pasta has no photo here, so the two of August come over and it breaks on the bowl.
        val zip = oldExport(context, "UPDATE events SET photoPath = NULL WHERE id = 2")
        photoFolder.writeText("a file where the folder should be")
        assertFalse(comesOver(zip))
        assertEquals(setOf("Pasta", "Yoghurt"), all().map { it.words }.toSet())
        assertEquals("nothing was read", 0, database.count("reading"))
        assertFalse("nothing is left unpacked", unpacked.exists())

        photoFolder.delete()
        bringOver(zip)
        assertEquals(6, all().size)
        assertEquals(1, photoFolder.list()?.size)
        assertEquals(1, database.count("entry_photo"))
        assertEquals(1, database.count("glucose_reading"))
    }

    @Test
    fun `an entry that can't be saved leaves nothing behind`() = runBlocking {
        val zip = oldExport(context)
        sql("CREATE TRIGGER full BEFORE INSERT ON meal BEGIN SELECT RAISE(ABORT, 'full'); END")
        assertFalse(comesOver(zip))
        assertEquals(0 to 0, database.count("entry") to database.count("entry_photo"))
        assertEquals(0, photoFolder.list()?.size)

        sql("DROP TRIGGER full")
        bringOver(zip)
        assertEquals(6 to 2, all().size to photoFolder.list()?.size)
    }

    @Test
    fun `an entry comes over without a photo that is gone or is no picture`() = runBlocking {
        val shot = """{"photos":[{"path":"meals/gone.jpg"}]}"""
        val zip = oldExport(
            context,
            oldEvent(20, "2026-12-12T12:00+01:00", "MEAL", "", BY_AI, shot, "meals/gone.jpg"),
            photos = mapOf("meals/1.jpg" to byteArrayOf(1, 2, 3))
        )
        val found = look(zip)
        assertEquals("a photo that is gone is nothing by itself", 6, found.entries)
        oldRipple.bringOver(found)
        assertEquals(6, all().size)
        assertEquals(
            EntryKind.Free("rice bowl for lunch\nno onion\nhalf of it"),
            all().single {
                it.words.startsWith("rice")
            }.kind
        )
        assertEquals("its name is all there is", EntryKind.Free("Pasta"), all().single { it.words == "Pasta" }.kind)
    }

    @Test
    fun `it breaks off when a photo that was unpacked is gone by its turn`() = runBlocking {
        val found = look(oldExport(context))
        assertTrue(File(unpacked, "meals/1.jpg").delete())
        assertThrows(IOException::class.java) { runBlocking { oldRipple.bringOver(found) } }
        assertEquals("not the bowl", setOf("", "Yoghurt"), all().map { it.words }.toSet())

        bringOver()
        assertEquals(6 to 2, all().size to photoFolder.list()?.size)
    }

    @Test
    fun `only what was shown comes over, once, and only its own Cancel drops it`() = runBlocking {
        val first = look(oldExport(context))
        val second = look(oldExport(context, "UPDATE events SET text = 'Slept fine' WHERE id = 4"))
        assertEquals("they look the same", first, second)
        assertThrows(IOException::class.java) { runBlocking { oldRipple.bringOver(first) } }
        oldRipple.forget(first)
        assertEquals(0, database.count("entry"))

        oldRipple.bringOver(second)
        assertEquals(1, all().count { it.words == "Slept fine" })
        assertThrows(IOException::class.java) { runBlocking { oldRipple.bringOver(second) } }
        assertEquals(6, all().size)
    }

    @Test
    fun `what is left unpacked goes when the app starts`() {
        File(unpacked, "meals").mkdirs()
        (context as RippleApp).onCreate()
        assertFalse(unpacked.exists())
    }

    @Test
    fun `nothing is written outside its folder`() = runBlocking {
        for (name in listOf("../escaped.jpg", "meals/../../escaped.jpg")) {
            val zip = oldExport(context, photos = mapOf(name to byteArrayOf(1)))
            assertEquals(null, oldRipple.look { zip.inputStream() })
        }
        assertFalse(File(context.filesDir, "escaped.jpg").exists())
    }

    @Test
    fun `anything else is refused`() = runBlocking {
        val zip = oldExport(context)
        assertEquals(null, oldRipple.look { "no zip".byteInputStream() })
        assertEquals(null, oldRipple.look { zip.copyOf(zip.size / 2).inputStream() })
        assertEquals(null, oldRipple.look { null })
        assertEquals(0, database.count("entry"))
    }

    @Test
    fun `an export that failed halfway is refused`() = runBlocking {
        val whole = databaseIn(oldExport(context))
        assertEquals("in write-ahead-log mode", 2, whole[18].toInt())
        assertEquals("empty", null, oldRipple.look { oldExport(ByteArray(0)).inputStream() })
        val cut = whole.copyOf(whole.size / 2)
        assertEquals("cut short", null, oldRipple.look { oldExport(cut).inputStream() })
        // The number of the version is at 60 to 63, in the header of the file.
        val other = whole.copyOf().also { it[63] = 2 }
        assertEquals("an older version", null, oldRipple.look { oldExport(other).inputStream() })
        // Page 2 is the first table's.
        val pageSize = 4096
        val broken = whole.copyOf().also { it.fill(0x55, pageSize, 2 * pageSize) }
        assertEquals("a broken page", null, oldRipple.look { oldExport(broken).inputStream() })
        assertFalse(unpacked.exists())
    }

    private fun databaseIn(zip: ByteArray): ByteArray = ZipInputStream(zip.inputStream()).use {
        generateSequence { it.nextEntry }.first { entry -> entry.name == "old-ripple.db" }
        it.readBytes()
    }

    private suspend fun sql(statement: String) = database.useWriterConnection { it.executeSQL(statement) }

    private suspend fun samples(): List<String> = database.useReaderConnection { connection ->
        connection.usePrepared(
            """SELECT external_id || ' ' || type || ' ' || details FROM health_event
                WHERE type NOT IN ('sleep', 'workout') ORDER BY external_id"""
        ) { buildList { while (it.step()) add(it.getText(0)) } }
    }
}
