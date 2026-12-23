package app.ripple

import android.content.Context
import android.content.Intent
import androidx.work.WorkManager
import app.ripple.backup.Backup
import app.ripple.backup.WeeklyBackup
import app.ripple.claude.ApiKeys
import app.ripple.claude.Claude
import app.ripple.claude.ClaudeApi
import app.ripple.claude.KeystoreKey
import app.ripple.coach.Coach
import app.ripple.coach.GlucoseSharing
import app.ripple.coach.Rounds
import app.ripple.coach.RoundsState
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
import app.ripple.data.Trials
import app.ripple.days.DayBuild
import app.ripple.imports.GlucoseSwitch
import app.ripple.imports.HealthConnect
import app.ripple.imports.HealthImport
import app.ripple.imports.HealthSource
import app.ripple.imports.OldRipple
import app.ripple.reading.Reader
import app.ripple.ui.entry.Unread
import app.ripple.ui.entry.whyUnread
import app.ripple.work.Answering
import app.ripple.work.BackupJob
import app.ripple.work.CatchUp
import app.ripple.work.ImportJobs
import app.ripple.work.RoundsJob
import app.ripple.work.WeeklyNotification
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import javax.inject.Named
import javax.inject.Singleton
import kotlin.system.exitProcess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow

/** The phone's own time, in the zone it is in now. The system's clock would keep the zone the app was opened in. */
private object PhoneClock : Clock() {
    override fun instant(): Instant = Instant.now()

    override fun getZone(): ZoneId = ZoneId.systemDefault()

    override fun withZone(zone: ZoneId): Clock = system(zone)
}

private fun photoFolder(context: Context) = File(context.filesDir, "photos")

/** Puts a restore in place that was asked for before the app last ended. Nothing may have opened the database yet. */
fun finishRestore(context: Context) =
    Backup.finishRestore(context, database = RippleDatabase.file(context), photos = photoFolder(context))

/** Ends the app and opens it again. */
private fun restart(context: Context) {
    val launch = checkNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
    context.startActivity(Intent.makeRestartActivityTask(launch.component))
    exitProcess(0)
}

/** Puts the parts together. The one place that may name all of them. */
@Module
@InstallIn(SingletonComponent::class)
object Wiring {
    @Provides
    fun clock(): Clock = PhoneClock

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): RippleDatabase = RippleDatabase.open(context)

    @Provides
    @Singleton
    fun entries(database: RippleDatabase, clock: Clock, catchUp: CatchUp): Entries =
        Entries(database, clock, wake = catchUp::wake)

    @Provides
    @Singleton
    fun readings(database: RippleDatabase, clock: Clock): Readings = Readings(database, clock)

    @Provides
    @Singleton
    fun aiCalls(database: RippleDatabase, clock: Clock): AiCalls = AiCalls(database, clock)

    @Provides
    @Singleton
    fun photos(@ApplicationContext context: Context): Photos = Photos(photoFolder(context))

    @Provides
    @Singleton
    fun backup(@ApplicationContext context: Context, database: RippleDatabase, photos: Photos, clock: Clock): Backup {
        val preferences = context.getSharedPreferences("backup", Context.MODE_PRIVATE)
        return Backup(context, database, photos, clock, preferences, restart = { restart(context) })
    }

    @Provides
    @Singleton
    fun weeklyBackup(@ApplicationContext context: Context, backup: Backup, clock: Clock): WeeklyBackup =
        WeeklyBackup(context, backup, clock, context.getSharedPreferences("backup", Context.MODE_PRIVATE))

    @Provides
    @Singleton
    fun backupJob(@ApplicationContext context: Context): BackupJob = BackupJob(WorkManager.getInstance(context))

    @Provides
    @Singleton
    fun apiKeys(@ApplicationContext context: Context): ApiKeys =
        ApiKeys(context.getSharedPreferences("secrets", Context.MODE_PRIVATE), KeystoreKey)

    @Provides
    @Singleton
    fun claudeApi(keys: ApiKeys, calls: AiCalls): ClaudeApi = ClaudeApi(keys, calls)

    @Provides
    fun claude(api: ClaudeApi): Claude = api

    @Provides
    @Singleton
    fun reader(claude: Claude, readings: Readings, photos: Photos): Reader = Reader(claude, readings, photos)

    /** Its scope lives as long as the app, so that waking the job doesn't depend on the screen that asked for it. */
    @Provides
    @Singleton
    fun catchUp(@ApplicationContext context: Context): CatchUp =
        CatchUp(WorkManager.getInstance(context), CoroutineScope(SupervisorJob() + Dispatchers.Default))

    @Provides
    @Singleton
    fun healthEvents(database: RippleDatabase): HealthEvents = HealthEvents(database)

    @Provides
    @Singleton
    fun healthSource(@ApplicationContext context: Context): HealthSource = HealthConnect(context)

    @Provides
    @Singleton
    fun healthImport(source: HealthSource, events: HealthEvents, clock: Clock): HealthImport =
        HealthImport(source, events, clock)

    @Provides
    @Singleton
    fun glucose(database: RippleDatabase): Glucose = Glucose(database)

    @Provides
    @Singleton
    fun days(database: RippleDatabase): Days = Days(database)

    @Provides
    @Singleton
    fun lookUp(database: RippleDatabase): LookUp = LookUp(database)

    @Provides
    @Singleton
    fun dayBuild(days: Days, health: HealthEvents): DayBuild = DayBuild(days, health)

    @Provides
    @Singleton
    fun glucoseSwitch(@ApplicationContext context: Context): GlucoseSwitch = GlucoseSwitch(context)

    @Provides
    @Singleton
    fun oldRipple(
        @ApplicationContext context: Context,
        entries: Entries,
        photos: Photos,
        health: HealthEvents,
        glucose: Glucose,
        clock: Clock
    ): OldRipple = OldRipple(context, entries, photos, health, glucose, clock)

    @Provides
    @Singleton
    fun importJobs(@ApplicationContext context: Context): ImportJobs = ImportJobs(WorkManager.getInstance(context))

    @Provides
    @Singleton
    fun messages(database: RippleDatabase, clock: Clock, answering: Answering): Messages =
        Messages(database, clock, wake = answering::wake)

    @Provides
    @Singleton
    fun glucoseSharing(@ApplicationContext context: Context): GlucoseSharing =
        GlucoseSharing(context.getSharedPreferences("coach", Context.MODE_PRIVATE))

    @Provides
    @Singleton
    fun coach(
        claude: Claude,
        messages: Messages,
        records: Records,
        entries: Entries,
        notebook: Notebook,
        trials: Trials,
        sharing: GlucoseSharing,
        clock: Clock
    ): Coach = Coach(claude, messages, records, entries, notebook, trials, sharing, clock)

    @Provides
    @Singleton
    fun rounds(
        claude: Claude,
        messages: Messages,
        records: Records,
        notebook: Notebook,
        trials: Trials,
        sharing: GlucoseSharing,
        state: RoundsState,
        clock: Clock
    ): Rounds = Rounds(claude, messages, records, notebook, trials, sharing, state, clock)

    @Provides
    @Singleton
    fun roundsState(@ApplicationContext context: Context): RoundsState =
        RoundsState(context.getSharedPreferences("coach", Context.MODE_PRIVATE))

    @Provides
    @Singleton
    fun roundsJob(@ApplicationContext context: Context): RoundsJob = RoundsJob(WorkManager.getInstance(context))

    @Provides
    fun weeklyNotification(@ApplicationContext context: Context): WeeklyNotification = WeeklyNotification(context)

    @Provides
    @Singleton
    fun records(
        database: RippleDatabase,
        entries: Entries,
        days: Days,
        health: HealthEvents,
        glucose: Glucose
    ): Records = Records(database, entries, days, health, glucose)

    @Provides
    @Singleton
    fun notebook(database: RippleDatabase, clock: Clock): Notebook = Notebook(database, clock)

    @Provides
    @Singleton
    fun trials(database: RippleDatabase): Trials = Trials(database)

    @Provides
    @Singleton
    fun answering(@ApplicationContext context: Context): Answering =
        Answering(WorkManager.getInstance(context), CoroutineScope(SupervisorJob() + Dispatchers.Default))

    @Provides
    @Named("coach")
    fun unanswered(keys: ApiKeys, answering: Answering): Flow<Unread> = whyUnread(keys.state, answering.state)

    @Provides
    fun unread(keys: ApiKeys, catchUp: CatchUp): Flow<Unread> = whyUnread(keys.state, catchUp.state)
}
