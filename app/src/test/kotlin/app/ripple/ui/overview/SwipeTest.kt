package app.ripple.ui.overview

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The swipe alone, a frame at a time. It is on span 0, 5 is the newest, and each loads only when the test says so. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h800dp-mdpi")
class SwipeTest {
    @get:Rule
    val compose = createComposeRule()

    private var asked = 0
    private var loaded by mutableIntStateOf(0)
    private var newest = 5
    private lateinit var swipe: Swipe

    /** The offset that what loaded last was first drawn with. */
    private var atFirst = 0f

    @Before
    fun show() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            swipe = rememberSwipe(loaded, canGoLater = loaded < newest, { asked-- }, { asked++ })
            // Runs in the same frame, before anything is drawn.
            SideEffect { atFirst = swipe.offset }
            Box(Modifier.fillMaxSize().testTag("screen").takesSwipes(swipe))
        }
        frames(2)
    }

    private fun frames(count: Int) {
        // With the clock stopped, nothing else tells Compose that [loaded] has changed.
        Snapshot.sendApplyNotifications()
        repeat(count) { compose.mainClock.advanceTimeByFrame() }
    }

    private fun touch(what: TouchInjectionScope.() -> Unit) = compose.onNodeWithTag("screen").performTouchInput(what)

    /** In so many steps, of 10 ms each unless said otherwise. */
    private fun TouchInjectionScope.drag(by: Float, steps: Int = 10, each: Long = 10) =
        repeat(steps) { moveBy(Offset(by / steps, 0f), each) }

    private fun flick(by: Float) = touch {
        down(center)
        drag(by, steps = 5)
        up()
    }

    private fun load() {
        loaded = asked
        frames(1)
    }

    @Test
    fun `a flick moves on, and one against the way or after a pause doesn't`() {
        flick(by = 80f)
        assertEquals(-1, asked)
        load()
        frames(60)
        flick(by = -80f)
        assertEquals(0, asked)
        load()
        frames(60)

        touch {
            down(center)
            drag(by = 180f, steps = 20, each = 50)
            drag(by = -30f, steps = 3)
            up()
        }
        assertEquals("against the way", 0, asked)
        frames(60)

        touch {
            down(center)
            drag(by = 80f, steps = 5)
            advanceEventTime(2_000)
            up()
        }
        assertEquals("after a pause", 0, asked)
        frames(60)
        assertEquals(0f, swipe.offset)
    }

    @Test
    fun `what is next comes in from its side, and is never drawn in the old one's place`() {
        for ((by, side) in listOf(80f to -1, -80f to 1)) {
            flick(by)
            loaded = asked
            val offsets = List(5) {
                frames(1)
                swipe.offset * side
            }
            assertTrue("$atFirst", atFirst * side > 250)
            assertTrue("$offsets", offsets.first() > 250)
            assertEquals("only ever nearer", offsets.sortedDescending(), offsets)
            frames(60)
            assertEquals(0f, swipe.offset)
        }
    }

    @Test
    fun `a second flick while the next slides in counts, and a slow drag back does not turn round`() {
        flick(by = 80f)
        load()
        frames(2)
        assertTrue(swipe.offset < -100)
        flick(by = 80f)
        assertEquals(-2, asked)
        load()
        frames(2)
        assertTrue(swipe.offset < -100)
        touch {
            down(center)
            drag(by = 60f, steps = 10, each = 50)
            up()
        }
        assertEquals(-2, asked)
        frames(60)
        assertEquals(0f, swipe.offset)
    }

    @Test
    fun `what arrives under a finger that is down again waits aside for it`() {
        flick(by = 80f)
        touch {
            down(center)
            drag(by = 60f)
        }
        load()
        frames(30)
        assertTrue("${swipe.offset}", swipe.offset < -200)
        touch { cancel() }
        frames(60)
        assertEquals(0f, swipe.offset)
        assertEquals(-1, asked)
    }

    @Test
    fun `at the newest it gives only a little`() {
        newest = 0
        loaded = -1
        frames(1)
        loaded = 0
        frames(1)
        touch {
            down(center)
            drag(by = -200f)
        }
        assertTrue("${swipe.offset}", swipe.offset in -45f..-10f)
        touch { up() }
        frames(60)
        assertEquals(0f, swipe.offset)
        assertEquals(0, asked)
    }

    @Test
    fun `when nothing arrives it returns, and what comes later by itself doesn't slide`() {
        flick(by = 80f)
        frames(60)
        assertEquals(0f, swipe.offset)
        loaded = 3
        frames(1)
        assertEquals(0f, swipe.offset)
    }
}
