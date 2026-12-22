package app.ripple.core

import org.junit.Assert.assertEquals
import org.junit.Test

class TopicTest {
    @Test
    fun `a topic is found by part of its name, or by what a meal calls it`() {
        val lentil = KnownTopic(Topic(Topic.Kind.Food, "red lentil"), 3, calledToo = setOf("Red lentils"))
        val onion = KnownTopic(Topic(Topic.Kind.Tag, "Onion family"), 2)
        val all = listOf(lentil, onion)
        assertEquals(listOf(lentil), all.matching(" LENTILS "))
        assertEquals(listOf(onion), all.matching("nion"))
        assertEquals(all, all.matching(" "))
        assertEquals(emptyList<KnownTopic>(), all.matching("beet"))
    }

    @Test
    fun `accents make no difference to what is found`() {
        val cream = KnownTopic(Topic(Topic.Kind.Food, "crème fraîche"), 2)
        val muesli = KnownTopic(Topic(Topic.Kind.Food, "muesli"), 1, calledToo = setOf("Müsli"))
        val all = listOf(cream, muesli)
        assertEquals(listOf(cream), all.matching("creme"))
        assertEquals(listOf(cream), all.matching("Crème"))
        assertEquals(listOf(muesli), all.matching("musli"))
        assertEquals(listOf(muesli), all.matching("mùesli"))
    }
}
