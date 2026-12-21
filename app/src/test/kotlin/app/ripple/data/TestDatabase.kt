package app.ripple.data

import android.content.Context
import androidx.room3.Room
import androidx.room3.useReaderConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** The real database, in memory. */
fun inMemoryDatabase(): RippleDatabase = Room.inMemoryDatabaseBuilder<RippleDatabase>(
    ApplicationProvider.getApplicationContext<Context>()
)
    .setDriver(AndroidSQLiteDriver())
    .build()

/** A clock that stands still until a test moves it. */
class TestClock(var now: Instant, private val zone: ZoneId = ZoneOffset.ofHours(1)) : Clock() {
    override fun instant() = now

    override fun getZone() = zone

    override fun withZone(zone: ZoneId) = TestClock(now, zone)
}

suspend fun RippleDatabase.count(table: String): Int = useReaderConnection { connection ->
    connection.usePrepared("SELECT COUNT(*) FROM $table") {
        it.step()
        it.getLong(0).toInt()
    }
}
