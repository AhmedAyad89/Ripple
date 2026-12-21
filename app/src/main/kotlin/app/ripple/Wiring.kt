package app.ripple

import android.content.Context
import androidx.work.WorkManager
import app.ripple.claude.ApiKeys
import app.ripple.claude.Claude
import app.ripple.claude.ClaudeApi
import app.ripple.claude.KeystoreKey
import app.ripple.data.AiCalls
import app.ripple.data.Entries
import app.ripple.data.Photos
import app.ripple.data.Readings
import app.ripple.data.RippleDatabase
import app.ripple.reading.Reader
import app.ripple.ui.entry.Unread
import app.ripple.ui.entry.whyUnread
import app.ripple.work.CatchUp
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import javax.inject.Singleton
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
    fun photos(@ApplicationContext context: Context): Photos = Photos(File(context.filesDir, "photos"))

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
    fun unread(keys: ApiKeys, catchUp: CatchUp): Flow<Unread> = whyUnread(keys.state, catchUp.state)
}
