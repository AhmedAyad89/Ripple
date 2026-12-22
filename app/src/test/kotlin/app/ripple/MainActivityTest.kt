package app.ripple

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.ripple.work.WeeklyNotification
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The app as Android starts it, wired up as on the phone. */
@RunWith(RobolectricTestRunner::class)
class MainActivityTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun `the notification opens the coach, and what was being written stays`() {
        compose.onNode(hasSetTextAction()).performTextInput("Soup with")
        val open = Intent(WeeklyNotification.OPEN_COACH)
        val android = InstrumentationRegistry.getInstrumentation()
        compose.runOnUiThread { android.callActivityOnNewIntent(compose.activity, open) }
        compose.onNode(hasText("Coach") and isSelectable()).assertIsSelected()

        compose.onNode(hasText("Today") and isSelectable()).performClick()
        compose.onNode(hasSetTextAction() and hasText("Soup with", substring = true)).assertExists()
    }

    @Test
    fun `the open app is used, not a new one over it`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val launch = checkNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        val activity = checkNotNull(launch.resolveActivityInfo(context.packageManager, 0))
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TOP, activity.launchMode)
    }
}
