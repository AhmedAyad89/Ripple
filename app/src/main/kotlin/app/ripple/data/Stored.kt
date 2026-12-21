package app.ripple.data

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// How plain values are written in a column.

/** Enums are stored as their name in lower case, so renaming one needs a migration. `EntriesTest` pins the words. */
internal val Enum<*>.stored: String get() = name.lowercase()

internal inline fun <reified T : Enum<T>> fromStored(word: String): T = enumValues<T>().first { it.stored == word }

internal fun timeOf(millis: Long, offsetSeconds: Int): OffsetDateTime =
    Instant.ofEpochMilli(millis).atOffset(ZoneOffset.ofTotalSeconds(offsetSeconds))

internal fun List<String>.toJson(): String = Json.encodeToString(this)

internal fun listFromJson(json: String): List<String> = Json.decodeFromString(json)
