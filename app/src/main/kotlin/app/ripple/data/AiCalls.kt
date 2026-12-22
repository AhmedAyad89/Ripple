package app.ripple.data

import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Why a Claude request was made. Stored by name, like every enum here. */
enum class CallPurpose { Reading, Tagging, Conversation, DailyLook, WeeklyReview }

/** What a request used, in tokens. */
data class TokenUse(val input: Long, val cacheRead: Long, val cacheWrite: Long, val output: Long)

/** Every Claude request that was billed, so that Settings can say what the month has cost. */
class AiCalls(database: RippleDatabase, private val clock: Clock) {
    private val dao = database.aiCallDao()

    suspend fun log(purpose: CallPurpose, model: String, tokens: TokenUse, costMicroDollars: Long) = dao.insert(
        AiCallRow(
            at = clock.millis(),
            purpose = purpose.stored,
            model = model,
            inputTokens = tokens.input,
            cacheReadTokens = tokens.cacheRead,
            cacheWriteTokens = tokens.cacheWrite,
            outputTokens = tokens.output,
            costMicroDollars = costMicroDollars
        )
    )

    /** In millionths of a dollar. A purpose that cost nothing is left out. */
    fun costSince(from: Instant): Flow<Map<CallPurpose, Long>> = dao.costSince(from.toEpochMilli()).map { costs ->
        costs.associateBy({ fromStored<CallPurpose>(it.purpose) }, { it.cost })
    }
}

@Entity(tableName = "ai_call")
internal data class AiCallRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val purpose: String,
    val model: String,
    @ColumnInfo(name = "input_tokens") val inputTokens: Long,
    @ColumnInfo(name = "cache_read_tokens") val cacheReadTokens: Long,
    @ColumnInfo(name = "cache_write_tokens") val cacheWriteTokens: Long,
    @ColumnInfo(name = "output_tokens") val outputTokens: Long,
    @ColumnInfo(name = "cost_micro_dollars") val costMicroDollars: Long
)

internal data class PurposeCost(val purpose: String, val cost: Long)

@Dao
internal interface AiCallDao {
    @Insert
    suspend fun insert(call: AiCallRow)

    @Query("SELECT purpose, SUM(cost_micro_dollars) AS cost FROM ai_call WHERE at >= :from GROUP BY purpose")
    fun costSince(from: Long): Flow<List<PurposeCost>>
}
