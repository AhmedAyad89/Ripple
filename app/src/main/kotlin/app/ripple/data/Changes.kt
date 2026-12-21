package app.ripple.data

import app.ripple.core.Change
import app.ripple.core.Correction
import app.ripple.core.FoodName
import app.ripple.core.Portion
import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// How a correction is stored in entry_edit. These words stay in saved rows for good; `EntriesTest` pins them.

private const val WORDS = "words"
private const val TIME = "time"
private const val RENAME = "rename"
private const val EATEN_OUT = "eaten_out"
private const val PORTION = "portion"
private const val REMOVE_INGREDIENT = "remove_ingredient"
private const val HAS_INGREDIENT = "has_ingredient"

/** The fields any [Change] may need. Each type fills its own and leaves the rest out. */
@Serializable
private data class Payload(
    val text: String? = null,
    val name: String? = null,
    val food: String? = null,
    val portion: String? = null,
    val eatenOut: Boolean? = null
)

internal fun Change.toRow(entryId: Long, at: Long): EntryEditRow {
    val (type, payload) = when (this) {
        is Change.Words -> WORDS to Payload(text = text)
        is Change.Time -> TIME to Payload()
        is Change.Rename -> RENAME to Payload(name = name)
        is Change.SetEatenOut -> EATEN_OUT to Payload(eatenOut = eatenOut)
        is Change.SetPortion -> PORTION to Payload(portion = portion.stored)
        is Change.RemoveIngredient -> REMOVE_INGREDIENT to Payload(name = name, food = food.value)
        is Change.HasIngredient -> HAS_INGREDIENT to Payload(name = name, food = food.value)
    }
    val time = (this as? Change.Time)?.occurredAt
    return EntryEditRow(
        entryId = entryId,
        at = at,
        type = type,
        payload = Json.encodeToString(payload),
        occurredAt = time?.toInstant()?.toEpochMilli(),
        utcOffset = time?.offset?.totalSeconds
    )
}

internal fun EntryEditRow.toCorrection(): Correction {
    val payload = Json.decodeFromString<Payload>(payload)
    val change = when (type) {
        WORDS -> Change.Words(checkNotNull(payload.text))
        TIME -> Change.Time(timeOf(checkNotNull(occurredAt), checkNotNull(utcOffset)))
        RENAME -> Change.Rename(checkNotNull(payload.name))
        EATEN_OUT -> Change.SetEatenOut(checkNotNull(payload.eatenOut))
        PORTION -> Change.SetPortion(fromStored<Portion>(checkNotNull(payload.portion)))
        REMOVE_INGREDIENT -> Change.RemoveIngredient(checkNotNull(payload.name), foodOf(payload))
        HAS_INGREDIENT -> Change.HasIngredient(checkNotNull(payload.name), foodOf(payload))
        else -> error("Unknown type of correction: $type")
    }
    return Correction(Instant.ofEpochMilli(at), change)
}

private fun foodOf(payload: Payload) = FoodName.of(checkNotNull(payload.food))
