package app.ripple.ui.entry

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import app.ripple.core.Axis
import app.ripple.core.DayLevel
import app.ripple.core.Level
import app.ripple.ui.RippleTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xxhdpi")
class LevelTapsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a tap, a guess and an unknown level can be told apart by their words and marks`() {
        var overall by mutableStateOf<DayLevel?>(null)
        compose.setContent {
            RippleTheme(dark = false) {
                AllLevels("", listOfNotNull(overall?.let { Axis.Overall to it }).toMap()) { _, _ -> }
            }
        }
        val meh = compose.onAllNodes(hasText("Meh") and isSelectable())[0]

        val words = mutableListOf(compose.onNodeWithContentDescription("overall unknown").pixels())
        val marks = mutableListOf(meh.mark())
        meh.assertIsNotSelected()

        overall = DayLevel(Level.Meh, isTapped = false)
        words += compose.onNodeWithContentDescription("overall perhaps meh").pixels()
        marks += meh.mark()
        meh.assertIsNotSelected()

        overall = DayLevel(Level.Meh, isTapped = true)
        words += compose.onNodeWithContentDescription("overall meh").pixels()
        marks += meh.mark()
        meh.assertIsSelected()

        assertEquals(3, words.distinct().size)
        // Whole, unless it is a guess.
        assertEquals(marks[0], marks[2])
        assertEquals(2, marks.distinct().size)
    }

    private fun SemanticsNodeInteraction.pixels(): List<Color> = captureToImage().toPixelMap().let { all ->
        (0..<all.height).flatMap { y -> (0..<all.width).map { x -> all[x, y] } }
    }

    /** Where the mark has its own colour. The words and what is behind them are of others. */
    private fun SemanticsNodeInteraction.mark(): List<Int> =
        pixels().withIndex().filter { it.value == Color(0xFF9A6A14) }.map { it.index }
}
