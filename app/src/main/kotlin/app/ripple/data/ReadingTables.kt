package app.ripple.data

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Relation

// What the AI read, with the user's taps applied. All of it can be rebuilt from the raw record and reading.json.

/** The `model` of the row that every entry from old Ripple has, beside any readings: see [ReadingRow]. */
internal const val OLD_RIPPLE = "old-ripple"

/**
 * One whole reply of the AI about an entry. Earlier ones are kept; [current] marks the one in use.
 *
 * Rows of [OLD_RIPPLE] are no replies. They hold what old Ripple called the entry and its number there, by which a
 * second import knows it. Neither can be read again, so they must never be dropped or rebuilt.
 */
@Entity(
    tableName = "reading",
    foreignKeys = [ForeignKey(entity = EntryRow::class, parentColumns = ["id"], childColumns = ["entry_id"])],
    indices = [Index("entry_id")]
)
internal data class ReadingRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "entry_id") val entryId: Long,
    val at: Long,
    val json: String,
    val model: String,
    @ColumnInfo(name = "prompt_version") val promptVersion: Int,
    val current: Boolean,
    val title: String,
    /** With [utcOffset], filled only when the words gave a time. */
    @ColumnInfo(name = "occurred_at") val occurredAt: Long?,
    @ColumnInfo(name = "utc_offset") val utcOffset: Int?
)

@Entity(
    tableName = "meal",
    foreignKeys = [ForeignKey(entity = EntryRow::class, parentColumns = ["id"], childColumns = ["entry_id"])]
)
internal data class MealRow(
    @PrimaryKey @ColumnInfo(name = "entry_id") val entryId: Long,
    val name: String,
    @ColumnInfo(name = "eaten_out") val eatenOut: Boolean,
    /** small, medium, large, or null when nothing said. */
    val portion: String?,
    /** A JSON list of names. */
    @ColumnInfo(name = "left_out") val leftOut: String
)

@Entity(
    tableName = "ingredient",
    foreignKeys = [
        ForeignKey(entity = EntryRow::class, parentColumns = ["id"], childColumns = ["entry_id"]),
        ForeignKey(entity = FoodRow::class, parentColumns = ["id"], childColumns = ["food_id"])
    ],
    indices = [Index("entry_id"), Index("food_id")]
)
internal data class IngredientRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "entry_id") val entryId: Long,
    @ColumnInfo(name = "food_id") val foodId: Long,
    /** As this meal words it. A food's other names are the names its ingredients have. */
    val name: String,
    val maybe: Boolean,
    val removed: Boolean
)

@Entity(tableName = "food", indices = [Index("name", unique = true)])
internal data class FoodRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Always a `FoodName`, so lower case. */
    val name: String,
    /** A JSON list of labels, or null until the AI has tagged it. */
    val tags: String?
)

@Entity(
    tableName = "symptom",
    foreignKeys = [ForeignKey(entity = EntryRow::class, parentColumns = ["id"], childColumns = ["entry_id"])],
    indices = [Index("entry_id")]
)
internal data class SymptomRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "entry_id") val entryId: Long,
    val name: String,
    val axis: String,
    /** good, mild, moderate or severe. */
    val severity: String,
    @ColumnInfo(name = "started_at") val startedAt: Long?
)

internal data class IngredientWithFood(
    @Embedded val ingredient: IngredientRow,
    @Relation(parentColumns = ["food_id"], entityColumns = ["id"]) val food: FoodRow
)

@Dao
internal interface ReadingDao {
    @Insert
    suspend fun insert(reading: ReadingRow)

    /** What old Ripple's rows hold, those of deleted entries too. */
    @Query("SELECT json FROM reading WHERE model = '$OLD_RIPPLE'")
    suspend fun fromOldRipple(): List<String>

    @Query("UPDATE reading SET current = 0 WHERE entry_id = :entryId")
    suspend fun retireReadings(entryId: Long)

    @Insert
    suspend fun insert(meal: MealRow)

    @Insert
    suspend fun insertIngredients(ingredients: List<IngredientRow>)

    @Insert
    suspend fun insertSymptoms(symptoms: List<SymptomRow>)

    @Query("DELETE FROM meal WHERE entry_id = :entryId")
    suspend fun deleteMeal(entryId: Long)

    @Query("DELETE FROM ingredient WHERE entry_id = :entryId")
    suspend fun deleteIngredients(entryId: Long)

    @Query("DELETE FROM symptom WHERE entry_id = :entryId")
    suspend fun deleteSymptoms(entryId: Long)

    @Insert
    suspend fun insert(food: FoodRow): Long

    @Query("SELECT * FROM food WHERE name = :name")
    suspend fun food(name: String): FoodRow?

    @Query("SELECT name FROM food ORDER BY id")
    suspend fun foodNames(): List<String>

    @Query("SELECT name FROM food WHERE tags IS NULL ORDER BY id")
    suspend fun untaggedFoods(): List<String>

    @Query("UPDATE food SET tags = :tags WHERE name = :name AND tags IS NULL")
    suspend fun tag(name: String, tags: String)
}
