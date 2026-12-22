package app.ripple.data

import android.content.Context
import androidx.room3.AutoMigration
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.AndroidSQLiteDriver
import java.io.File

/** The one database. Only this package sees Room; everything above it gets `core` types. */
@Database(
    entities = [
        EntryRow::class, EntryPhotoRow::class, EntryEditRow::class,
        ReadingRow::class, MealRow::class, IngredientRow::class, FoodRow::class, SymptomRow::class,
        AiCallRow::class, HealthEventRow::class, HealthSyncRow::class,
        GlucoseRow::class, DayLevelRow::class, MessageRow::class,
        NoteRow::class, NoteVersionRow::class, TrialRow::class
    ],
    views = [EntryNow::class],
    version = RippleDatabase.VERSION,
    // Room works these out from the schema files, and makes the views again each time.
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5, spec = OldRippleToEntry::class),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8),
        AutoMigration(from = 8, to = 9)
    ]
)
abstract class RippleDatabase : RoomDatabase() {
    internal abstract fun entryDao(): EntryDao

    internal abstract fun readingDao(): ReadingDao

    internal abstract fun aiCallDao(): AiCallDao

    internal abstract fun healthDao(): HealthDao

    internal abstract fun glucoseDao(): GlucoseDao

    internal abstract fun dayDao(): DayDao

    internal abstract fun lookUpDao(): LookUpDao

    internal abstract fun messageDao(): MessageDao

    internal abstract fun noteDao(): NoteDao

    internal abstract fun trialDao(): TrialDao

    companion object {
        internal const val VERSION = 9

        /** Where the app keeps its database. */
        fun file(context: Context): File = context.getDatabasePath("ripple.db")

        fun open(context: Context, file: File = file(context)): RippleDatabase =
            Room.databaseBuilder<RippleDatabase>(context, file.path)
                .setDriver(AndroidSQLiteDriver())
                // Keeps everything in the one file, which an export can then copy. Room's usual mode is faster with
                // many writes at once, but leaves the latest ones in a second file.
                .setJournalMode(JournalMode.TRUNCATE)
                .build()
    }
}
