package app.ripple.reading

import app.ripple.claude.ClaudeRequest
import app.ripple.core.Axis
import app.ripple.core.Change
import app.ripple.core.Entry
import app.ripple.core.EntryKind
import app.ripple.core.FoodName
import app.ripple.core.Portion
import app.ripple.core.Severity
import app.ripple.core.TimeFrom
import app.ripple.data.CallPurpose
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Goes up whenever the instructions or the schema change, so that a reading says which ones it came from. */
internal const val PROMPT_VERSION = 1

/** Only suggested: Claude may use another label when none of these fits, and the app never checks them. */
private val TAGS = """
    - Onion family: onion, garlic, leek, shallot, and anything flavoured with them
    - Wheat and grains: wheat, rye, barley, and bread, pasta, couscous or pastry made from them
    - Fruit and vegetable fructans: artichoke, asparagus, beetroot, Brussels sprouts, watermelon, dried fruit
    - Pulses (GOS): beans, lentils, chickpeas, soya beans
    - Lactose: milk, cream, yoghurt, soft cheese, ice cream
    - Excess fructose: honey, apple, mango, high-fructose syrup
    - Polyols: stone fruit, mushrooms, cauliflower, sorbitol, xylitol
    - High-fat or fried
    - Coffee
    - Other caffeine: tea, matcha, cola, energy drinks, dark chocolate
    - Alcohol
    - Chilli
    - Artificial sweeteners
    - Carbonated
    - Fermented
    - Cured
""".trimIndent()

private val READING_INSTRUCTIONS = """
    You read entries from one person's private diary of food, gut, sleep and energy, and turn each into data. An entry is a few words, photos, or both, sometimes followed by corrections. You only record what is there. You give no advice, no opinion and no warning, and your words are neutral: never "trigger", "suspect" or "culprit".

    An entry may hold one meal, any number of symptoms, both, or neither. Neither is common and fine: a plan ("bringing onions back tomorrow"), a supplement, a workout or a remark. Then meal is null and symptoms is empty.

    title: a few plain words for the entry, such as "Lentil soup, sourdough" or "Parking receipt".

    meal: what was eaten or drunk, drinks and snacks included. Everything in one entry is one meal, even if it had courses. Null for food that is only talked about, planned or refused.
    - name: short, without amounts: "Lentil soup, sourdough".
    - eatenOut: true only if the words or the photo show it came from a restaurant, café, canteen or takeaway.
    - portion: small, medium or large for the whole meal, if the words or a photo tell. Otherwise null. Do not guess.
    - ingredients: what it was made of, the main ones first. Split a dish into the foods in it, but leave out water, salt and pepper. For each:
      - name: as it reads best in this meal, starting with a capital: "Sourdough".
      - food: the plain food it is, in English, lower case and singular: "sourdough bread", "onion". When it is one of the known foods listed further down, use that name exactly.
      - tags: every label below that fits the food itself. An empty list if none does. How much was eaten and where are not tags.
      - maybe: false if the words name it or a photo shows it. True if you add it only because the dish usually has it. Add such a guess only when it is likely, at most five of them.
    - leftOut: what the person said was not in it, such as "Garlic". Never list these as ingredients.

    symptoms: how the person felt, good or bad, but only as they said it. Never infer one from the food. For each:
    - name: short and plain: "Bloating", "Woke at 4", "Lots of energy".
    - axis: gut; sleep; energy; or overall for mood, pain elsewhere and the day as a whole.
    - severity: mild, moderate or severe, by their words; mild if they don't say. good for a good report.
    - startedAt: when it began, if the words tell. "Bloated since lunch" began at lunch, about 13:00 if nothing says better. Otherwise null.

    occurredAt: when the entry as a whole happened, only if the words clearly say it was not when it was written: "that was yesterday evening", "at 8 this morning". Take evening as 19:00, lunch as 13:00 and morning as 08:00 if nothing says better. Otherwise null. Null as well for something still to come, and when only a symptom's start is told.

    All times are local, written like 2026-12-21T13:05, and never later than the time the words were written.

    Corrections come after the entry, oldest first. Words correct everything before them. What the person set by tapping is certain: keep to it.

    The tags to draw from. Use another short label only when a food clearly has a property that none of these covers:
""".trimIndent() + "\n" + TAGS

private val TAGGING_INSTRUCTIONS = """
    You label foods for one person's private food diary. For each food, give every label below that fits the food itself, or an empty list if none does. Use another short label only when a food clearly has a property that none of these covers. Repeat each food's name exactly as given.
""".trimIndent() + "\n" + TAGS

/** The request that reads [entry]. [photos] are its photos as JPEGs, in order. */
internal fun readingRequest(entry: Entry, photos: List<ByteArray>, knownFoods: List<FoodName>) = ClaudeRequest(
    purpose = CallPurpose.Reading,
    instructions = listOfNotNull(
        READING_INSTRUCTIONS,
        // New foods go at the end, and only when one is new, so this part is usually cached too.
        knownFoods.takeIf { it.isNotEmpty() }?.joinToString("\n", "Known foods:\n") { it.value }
    ),
    content = photos.map { ClaudeRequest.Photo(it) } + ClaudeRequest.Text(describe(entry, photos.size)),
    schema = READING_SCHEMA
)

internal fun taggingRequest(foods: List<FoodName>) = ClaudeRequest(
    purpose = CallPurpose.Tagging,
    instructions = listOf(TAGGING_INSTRUCTIONS),
    content = listOf(ClaudeRequest.Text(foods.joinToString("\n") { it.value })),
    schema = TAGGING_SCHEMA
)

private fun describe(entry: Entry, photoCount: Int): String = buildString {
    val offset = entry.occurredAt.offset
    val free = entry.kind as EntryKind.Free
    appendLine("Written: ${entry.createdAt.at(offset)}")
    if (entry.timeFrom ==
        TimeFrom.Tapped
    ) {
        appendLine("Happened, set by tapping: ${entry.occurredAt.toInstant().at(offset)}")
    }
    if (photoCount > 0) appendLine("Photos: $photoCount")
    append(if (free.text.isBlank()) "No words." else "Words: ${free.text.trim()}")
    // The tapped time is already above, and only the last one counts.
    val corrections = entry.corrections.filterNot { it.change is Change.Time }
    if (corrections.isEmpty()) return@buildString
    append("\n\nCorrections:")
    corrections.forEach { append("\n- ${it.at.at(offset)}, ${describe(it.change)}") }
}

private fun describe(change: Change): String = when (change) {
    is Change.Words -> "in words: ${change.text.trim()}"
    is Change.Time -> error("The time is not told as a correction")
    is Change.Rename -> "by tapping: the meal is called \"${change.name}\""
    is Change.SetEatenOut -> "by tapping: ${if (change.eatenOut) "eaten out" else "not eaten out"}"
    is Change.SetPortion -> "by tapping: the portion was ${change.portion?.name?.lowercase() ?: "not known"}"
    is Change.RemoveIngredient -> "by tapping: \"${change.name}\" was not in it"
    is Change.HasIngredient -> "by tapping: \"${change.name}\" was in it"
}

private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm (EEEE)", Locale.ENGLISH)

private fun Instant.at(offset: ZoneOffset) = TIME.format(atOffset(offset))

private val TEXT = mapOf("type" to "string")
private val YES_NO = mapOf("type" to "boolean")

private fun listOfAll(item: Map<String, Any>) = mapOf("type" to "array", "items" to item)

private fun orNull(schema: Map<String, Any>) = mapOf("anyOf" to listOf(schema, mapOf("type" to "null")))

private fun oneOf(values: List<Enum<*>>) = mapOf("type" to "string", "enum" to values.map { it.name.lowercase() })

private fun record(vararg fields: Pair<String, Any>) = mapOf(
    "type" to "object",
    "additionalProperties" to false,
    "required" to fields.map { it.first },
    "properties" to mapOf(*fields)
)

/** Matches [ReadingReply]. */
private val READING_SCHEMA = record(
    "title" to TEXT,
    "occurredAt" to orNull(TEXT),
    "meal" to orNull(
        record(
            "name" to TEXT,
            "eatenOut" to YES_NO,
            "portion" to orNull(oneOf(Portion.entries)),
            "ingredients" to listOfAll(
                record("name" to TEXT, "food" to TEXT, "tags" to listOfAll(TEXT), "maybe" to YES_NO)
            ),
            "leftOut" to listOfAll(TEXT)
        )
    ),
    "symptoms" to listOfAll(
        record(
            "name" to TEXT,
            "axis" to oneOf(Axis.entries),
            "severity" to oneOf(Severity.entries),
            "startedAt" to orNull(TEXT)
        )
    )
)

/** Matches [TaggingReply]. */
private val TAGGING_SCHEMA = record("foods" to listOfAll(record("food" to TEXT, "tags" to listOfAll(TEXT))))
