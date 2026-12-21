package app.ripple.data

import android.content.Context
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.AndroidSQLiteDriver

/** The one database. Only this package sees Room; everything above it gets `core` types. */
@Database(
    entities = [
        EntryRow::class, EntryPhotoRow::class, EntryEditRow::class,
        ReadingRow::class, MealRow::class, IngredientRow::class, FoodRow::class, SymptomRow::class,
        AiCallRow::class
    ],
    views = [EntryNow::class],
    version = 1
)
abstract class RippleDatabase : RoomDatabase() {
    internal abstract fun entryDao(): EntryDao

    internal abstract fun readingDao(): ReadingDao

    internal abstract fun aiCallDao(): AiCallDao

    companion object {
        fun open(context: Context): RippleDatabase = Room.databaseBuilder<RippleDatabase>(context, "ripple.db")
            .setDriver(AndroidSQLiteDriver())
            .build()
    }
}
