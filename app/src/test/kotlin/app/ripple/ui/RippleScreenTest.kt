package app.ripple.ui

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Checks the tabs, and draws the screen to app/build/outputs/roborazzi so it can be looked at. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xxhdpi")
class RippleScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `opens on Today and switches tabs`() {
        compose.setContent { RippleTheme(dark = false) { RippleScreen() } }
        compose.onNode(hasText("Today") and isSelectable()).assertIsSelected()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/today-light.png")

        compose.onNode(hasText("Coach") and isSelectable()).performClick()
        compose.onNode(hasText("Coach") and isHeading()).assertExists()
    }

    @Test
    fun `draws in dark`() {
        compose.setContent { RippleTheme(dark = true) { RippleScreen() } }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/today-dark.png")
    }
}
