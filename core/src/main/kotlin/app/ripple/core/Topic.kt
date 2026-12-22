package app.ripple.core

import java.text.Normalizer

/** Something that can be looked up over the whole record. */
data class Topic(val kind: Kind, val name: String) {
    enum class Kind { Food, Tag, Symptom }

    /** Names that differ only in capitals are one. */
    fun goesBy(name: String) = this.name.lowercase() == name.lowercase()
}

/** A [topic] as it stands in the record. */
data class KnownTopic(
    val topic: Topic,
    /** Roughly how often it came up, to put the most usual first. */
    val times: Int,
    /** What meals call it, for a food: "Red lentils" for "red lentil". */
    val calledToo: Set<String> = emptySet(),
    /** The tags of a food, or the foods with a tag. */
    val related: List<String> = emptyList()
)

/** Those whose name, or what meals call it, holds [words], with or without accents. */
fun List<KnownTopic>.matching(words: String): List<KnownTopic> {
    val sought = words.trim().withoutAccents()
    return filter { known ->
        (known.calledToo + known.topic.name).any { it.withoutAccents().contains(sought, ignoreCase = true) }
    }
}

private val Accents = Regex("\\p{Mn}+")

private fun String.withoutAccents() = Normalizer.normalize(this, Normalizer.Form.NFD).replace(Accents, "")

/** One entry in which a [Topic] came up. */
data class Occurrence(
    val entry: EntryId,
    val day: RippleDay,
    /** What its entry goes by. */
    val title: String,
    /** The ingredients it was in, as the meal words them. None for a symptom. */
    val ingredients: List<String> = emptyList(),
    /** The AI was only guessing that it was in there. */
    val maybe: Boolean = false,
    /** Of a symptom, as is [axis]. */
    val severity: Severity? = null,
    val axis: Axis? = null
)
