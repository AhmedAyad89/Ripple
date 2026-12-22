package app.ripple.ui.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.ripple.R
import app.ripple.core.DayLevel
import app.ripple.core.FoodName
import app.ripple.core.Ingredient
import app.ripple.core.Level
import app.ripple.ui.LevelColors
import app.ripple.ui.RippleTheme
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws the shared parts together, on made-up entries, so they can be looked at in light and dark. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xxhdpi")
class PartsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `draws in light, and a segment can be picked`() {
        compose.setContent { RippleTheme(dark = false) { Parts() } }
        captureScreenRoboImage("build/outputs/roborazzi/parts-light.png")

        compose.onNodeWithText("Week").assertIsSelected()
        compose.onNodeWithText("Month").performClick().assertIsSelected()
        compose.onNodeWithText("Week").assertIsNotSelected()
    }

    @Test
    fun `draws in dark`() {
        compose.setContent { RippleTheme(dark = true) { Parts() } }
        captureScreenRoboImage("build/outputs/roborazzi/parts-dark.png")
    }

    @Test
    fun `draws a sheet in light`() {
        compose.setContent { RippleTheme(dark = false) { PartsWithSheet() } }
        compose.waitForIdle()
        captureScreenRoboImage("build/outputs/roborazzi/sheet-light.png")
    }

    @Test
    fun `draws a sheet in dark`() {
        compose.setContent { RippleTheme(dark = true) { PartsWithSheet() } }
        compose.waitForIdle()
        captureScreenRoboImage("build/outputs/roborazzi/sheet-dark.png")
    }

    @Test
    fun `a row that opens nothing is read out as one`() {
        compose.setContent {
            RippleTheme(dark = false) {
                EntryRow(R.drawable.ic_sleep, "Slept 7 h 20", "Garmin", "07:05", onClick = null)
            }
        }
        compose.onNodeWithText("Slept 7 h 20").assertTextEquals("Slept 7 h 20", "Garmin", "07:05")
    }

    @Test
    fun `each mark of a level differs from the others, even without its colour and as small as in a month`() {
        val black = LevelColors(Color.Black, Color.Black, Color.Black)
        val drawn = AllMarks.map { level ->
            val image = ImageBitmap(24, 24)
            CanvasDrawScope().draw(Density(3f), LayoutDirection.Ltr, Canvas(image), Size(24f, 24f)) {
                levelMark(level, center, 5.5.dp, black, Color.Black)
            }
            image.toPixelMap().buffer.toList()
        }
        assertEquals(7, drawn.distinct().size)
    }

    @Test
    fun `a guess has a dashed edge, and only until something is picked`() {
        var selected by mutableStateOf<String?>(null)
        var guess by mutableStateOf<String?>(null)
        compose.setContent {
            RippleTheme(dark = false) {
                SegmentedControl(listOf("Fine", "Meh", "Bad"), selected, {}, label = { it }, guess = guess)
            }
        }
        // Along the top edge, halfway between the corners.
        fun edge(option: String): List<Color> {
            val pixels = compose.onNodeWithText(option).captureToImage().toPixelMap()
            return (pixels.width / 3..pixels.width * 2 / 3).map { pixels[it, 1] }
        }
        assertEquals(1, edge("Meh").distinct().size)
        guess = "Meh"
        val changes = edge("Meh").zipWithNext().count { (one, next) -> one != next }
        assertTrue("$changes changes", changes > 6)
        assertEquals(1, edge("Bad").distinct().size)
        selected = "Bad"
        assertEquals(1, edge("Meh").distinct().size)
    }

    @Test
    fun `a tall sheet scrolls to its end`() {
        compose.setContent {
            RippleTheme(dark = false) { RippleSheet(onDismiss = {}) { repeat(60) { Text("Line $it") } } }
        }
        compose.onNodeWithText("Line 59").assertIsNotDisplayed()
        compose.onNodeWithText("Line 59").performScrollTo().assertIsDisplayed()
    }
}

/** Tapped, guessed and unknown. */
private val AllMarks = Level.entries.flatMap { listOf(DayLevel(it, isTapped = true), DayLevel(it, isTapped = false)) } +
    null

@Composable
private fun Parts() {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp),
        Arrangement.spacedBy(12.dp)
    ) {
        var zoom by remember { mutableStateOf("Week") }
        SegmentedControl(listOf("Day", "Week", "Month"), zoom, { zoom = it }, label = { it })
        SegmentedControl(listOf("Fine", "Meh", "Bad"), selected = null, {}, label = { it }, guess = "Meh")
        RippleCard {
            Text("What happened?", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { AllMarks.forEach { LevelMark(it) } }
            LevelLegend()
            SectionTitle("Training", "minutes a day")
            val ink = MaterialTheme.colorScheme.onSurfaceVariant
            Lane("Workouts", 24.dp) {
                for (day in 0..6) bar(size.width * (day + 0.5f) / 7, day * 2.dp.toPx(), size.height, 16.dp, ink)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionChip("Bowel movement", onClick = {}, icon = R.drawable.ic_add)
                ActionChip("Eaten out", onClick = {}, on = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TagChip("Wheat")
                TagChip("Onion family")
                ActionChip("~13:05", onClick = {}, guess = true)
            }
            val onion = Ingredient("Onion", FoodName.of("onion"), tags = null)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IngredientChip(onion, onHas = {}, onRemove = {})
                IngredientChip(onion.copy(name = "Carrot", maybe = true), onHas = {}, onRemove = {})
                IngredientChip(onion.copy(name = "Garlic", removed = true), onHas = {}, onRemove = {})
            }
            IngredientChip(
                onion.copy(name = "Gluten-free sourdough with sunflower and pumpkin seeds", maybe = true),
                onHas = {},
                onRemove = {}
            )
        }
        RippleCard(padding = CardOfRows) {
            EntryRow(R.drawable.ic_symptom, "Bloated since lunch", "Gut · mild · since about 13:30", "15:20", {})
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            EntryRow(
                R.drawable.ic_meal,
                "Lentil soup, sourdough and a long name that wraps",
                "Lentils, wheat, onion, carrot, celery, olive oil · eaten out",
                "13:05",
                onClick = {}
            )
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            EntryRow(R.drawable.ic_bowel, "Bowel movement", null, "10:40", {})
        }
    }
}

@Composable
private fun PartsWithSheet() {
    Parts()
    RippleSheet(onDismiss = {}) {
        Text("Lentil soup, sourdough", style = MaterialTheme.typography.headlineMedium)
        SegmentedControl(listOf("Small", "Medium", "Large"), selected = null, {}, label = { it })
    }
}
