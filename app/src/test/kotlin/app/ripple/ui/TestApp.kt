package app.ripple.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onRoot
import androidx.lifecycle.SavedStateHandle
import androidx.room3.executeSQL
import androidx.room3.useWriterConnection
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import app.ripple.backup.Backup
import app.ripple.backup.WeeklyBackup
import app.ripple.claude.ClaudeApi
import app.ripple.claude.testKeys
import app.ripple.coach.Coach
import app.ripple.coach.GlucoseSharing
import app.ripple.coach.Rounds
import app.ripple.coach.RoundsState
import app.ripple.core.Entry
import app.ripple.core.EntryKind
import app.ripple.core.RippleDay
import app.ripple.data.AiCalls
import app.ripple.data.Days
import app.ripple.data.Entries
import app.ripple.data.Glucose
import app.ripple.data.HealthEvents
import app.ripple.data.LookUp
import app.ripple.data.Messages
import app.ripple.data.Notebook
import app.ripple.data.Photos
import app.ripple.data.Readings
import app.ripple.data.Records
import app.ripple.data.RippleDatabase
import app.ripple.data.TestClock
import app.ripple.data.Trials
import app.ripple.data.inMemoryDatabase
import app.ripple.days.DayBuild
import app.ripple.imports.FakeHealth
import app.ripple.imports.GlucoseSwitch
import app.ripple.imports.OldRipple
import app.ripple.imports.oldExport
import app.ripple.reading.FakeClaude
import app.ripple.reading.Reader
import app.ripple.ui.coach.CoachViewModel
import app.ripple.ui.coach.NotebookViewModel
import app.ripple.ui.entry.EntryViewModel
import app.ripple.ui.entry.Unread
import app.ripple.ui.lookup.LookUpViewModel
import app.ripple.ui.overview.OverviewViewModel
import app.ripple.ui.settings.SettingsViewModel
import app.ripple.ui.today.TodayViewModel
import app.ripple.work.Answering
import app.ripple.work.BackupJob
import app.ripple.work.CatchUp
import app.ripple.work.ImportJobs
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The whole app over an empty database, at 15:42 on a Monday, with a Claude that plays made-up replies. The database is
 * never closed, because the screens still listen to it when a test ends; it is only in memory.
 */
class TestApp {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = inMemoryDatabase()
    val clock = TestClock(Instant.parse("2026-12-21T14:42:00Z"))
    val now: OffsetDateTime get() = OffsetDateTime.now(clock)
    val entries = Entries(database, clock, wake = {})
    val photos = Photos(File(context.filesDir, "photos"))
    val claude = FakeClaude()
    val reader = Reader(claude, Readings(database, clock), photos)
    val keys = testKeys()
    val calls = AiCalls(database, clock)
    val unread = MutableStateFlow(Unread.Reading)

    /** What Android keeps when it ends the app in the background. */
    val saved = SavedStateHandle()

    val today by lazy { TodayViewModel(entries, photos, weekly, clock, saved) }
    val health = HealthEvents(database)
    val healthSource = FakeHealth()
    val glucose = Glucose(database)
    val glucoseSwitch = GlucoseSwitch(context)
    private val days = Days(database)
    val messages = Messages(database, clock, wake = {})
    val sharing = GlucoseSharing(context.getSharedPreferences("coach", Context.MODE_PRIVATE))
    val notes = Notebook(database, clock)
    val trials = Trials(database)
    private val records = Records(database, entries, days, health, glucose)
    val coach = Coach(claude, messages, records, entries, notes, trials, sharing, clock)
    val roundsState = RoundsState(context.getSharedPreferences("coach", Context.MODE_PRIVATE))
    val rounds = Rounds(claude, messages, records, notes, trials, sharing, roundsState, clock)
    val unanswered = MutableStateFlow(Unread.Reading)
    val coachModel by lazy { CoachViewModel(messages, coach, clock, unanswered, saved) }
    private val notebook by lazy { NotebookViewModel(notes, trials, clock) }
    val overview by lazy { OverviewViewModel(entries, health, glucose, days, trials, clock) }
    private val lookUp by lazy { LookUpViewModel(LookUp(database), days, clock, saved) }
    private val entry by lazy { EntryViewModel(entries, photos, clock, unread, saved) }
    var restarts = 0
    private val backup by lazy {
        val preferences = context.getSharedPreferences("backup", Context.MODE_PRIVATE)
        // Its own, since a database in memory has no file to copy.
        val database = RippleDatabase.open(context)
        Backup(context, database, photos, clock, preferences, restart = { restarts++ })
    }
    val weekly by lazy {
        WeeklyBackup(context, backup, clock, context.getSharedPreferences("backup", Context.MODE_PRIVATE))
    }
    private val oldRipple = OldRipple(context, entries, photos, health, glucose, clock)
    val settings by lazy { anotherSettings() }

    /** As when the app is closed with back and opened again: the screen is new, and what is behind it is not. */
    fun anotherSettings(): SettingsViewModel {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val workManager = WorkManager.getInstance(context)
        val catchUp = CatchUp(workManager, CoroutineScope(Dispatchers.Default))
        val answering = Answering(workManager, CoroutineScope(Dispatchers.Default))
        val claude = ClaudeApi(keys, calls, "http://localhost:1")
        // Nobody listens on this port, so it is as good as offline.
        return SettingsViewModel(
            keys, claude, calls, clock, catchUp, answering, backup, weekly, BackupJob(workManager), healthSource,
            ImportJobs(workManager), health, glucoseSwitch, sharing, roundsState, oldRipple
        )
    }

    fun show(
        compose: ComposeContentTestRule,
        dark: Boolean = false,
        buildsDays: Boolean = true,
        isCoachWanted: Boolean = false
    ) = compose.setContent {
        if (buildsDays) LaunchedEffect(Unit) { DayBuild(days, health).keepUp() }
        RippleTheme(dark) {
            RippleScreen(today, overview, coachModel, notebook, lookUp, entry, settings, isCoachWanted)
        }
    }

    /** Whether the job that has the AI read was asked for. */
    val isReaderWoken: Boolean
        get() = WorkManager.getInstance(context).getWorkInfosForUniqueWork("catch-up").get().isNotEmpty()

    suspend fun logged(day: RippleDay = RippleDay.of(now)): List<Entry> = entries.on(day).first()

    /** What another phone with one entry would have exported. */
    suspend fun someExport(entry: String = "flat white"): ByteArray {
        val file = File(context.cacheDir, "other.db").also { it.delete() }
        val other = RippleDatabase.open(context, file)
        Entries(other, clock, wake = {}).save(EntryKind.Free(entry), now)
        val preferences = context.getSharedPreferences("other", Context.MODE_PRIVATE)
        val zip = ByteArrayOutputStream()
        Backup(context, other, photos, clock, preferences, restart = {}).export { zip }
        other.close()
        return zip.toByteArray()
    }

    fun oldExport(): ByteArray = oldExport(context)

    /** Whatever wants to write meanwhile waits until [job] is done. */
    suspend fun holdUpWrites(job: suspend () -> Unit) = coroutineScope {
        val held = CompletableDeferred<Unit>()
        val done = CompletableDeferred<Unit>()
        launch(Dispatchers.IO) {
            database.useWriterConnection {
                held.complete(Unit)
                done.await()
            }
        }
        held.await()
        // Here and not inside, where it would be on another thread than the screens.
        job()
        done.complete(Unit)
    }

    /** As when the phone is full. */
    suspend fun refuseWrites() = database.useWriterConnection {
        for (table in listOf("entry", "entry_edit", "coach_message", "note_version")) {
            for (write in listOf("INSERT", "UPDATE")) {
                it.executeSQL(
                    "CREATE TRIGGER full_${table}_$write BEFORE $write ON $table BEGIN SELECT RAISE(ABORT, 'full'); END"
                )
            }
        }
    }
}

/** Waits for what comes from the database, which answers on another thread. */
fun ComposeContentTestRule.waitFor(text: String) = waitFor(hasText(text))

fun ComposeContentTestRule.waitFor(matcher: SemanticsMatcher) =
    waitForTruth { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }

fun ComposeContentTestRule.waitForTruth(condition: () -> Boolean) = waitUntil(5_000) {
    // Lets the view models run, which share this thread.
    waitForIdle()
    condition()
}

fun ComposeContentTestRule.draw(name: String) = onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")

/** Made up, like everything Claude says in these tests. */
const val SOUP_REPLY = """{"title":"Soup","occurredAt":"2026-12-21T13:05",
    "meal":{"name":"Lentil soup, sourdough","eatenOut":true,"portion":null,"ingredients":[
      {"name":"Red lentils","food":"red lentil","tags":["Pulses (GOS)"],"maybe":false},
      {"name":"Sourdough","food":"sourdough bread","tags":["Wheat and grains"],"maybe":false},
      {"name":"Onion","food":"onion","tags":["Onion family"],"maybe":true}],"leftOut":["Garlic"]},
    "symptoms":[]}"""

fun testPhoto() = ByteArrayOutputStream().also {
    val bitmap = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(Color.rgb(200, 120, 60))
    bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)
}.toByteArray().inputStream()
