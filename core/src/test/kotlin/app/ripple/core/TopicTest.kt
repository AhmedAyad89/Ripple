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
}
