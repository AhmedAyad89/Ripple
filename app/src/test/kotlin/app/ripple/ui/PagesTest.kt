package app.ripple.ui

import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import app.ripple.core.Topic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PagesTest {
    @get:Rule
    val compose = createComposeRule()

    private val onions = Page.About(Topic.Kind.Food, "onion")

    @Test
    fun `every open page is still there after Android had the app closed`() {
        val tester = StateRestorationTester(compose)
        lateinit var pages: Pages
        tester.setContent { pages = rememberPages() }
        pages.open(Page.LookUp)
        pages.open(onions, from = Page.LookUp)
        pages.open(Page.Entry(7), from = onions)
        val before = pages
        tester.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        assert(pages !== before)
        assertEquals(listOf(Page.LookUp, onions, Page.Entry(7)), pages.open)
    }

    @Test
    fun `two quick taps open only one page, and close only one`() {
        val pages = Pages()
        pages.open(Page.Entry(1))
        pages.open(Page.Entry(2))
        assertEquals(listOf(Page.Entry(1)), pages.open)

        val more = Pages(listOf(Page.LookUp, onions))
        assertTrue(more.close(onions))
        assertFalse(more.close(onions))
        assertEquals(listOf(Page.LookUp), more.open)
    }

    @Test
    fun `pages saved by a version that had others are forgotten`() {
        assertNull(Pages.Saver.restore("""[{"type":"app.ripple.ui.Page.Gone"}]"""))
        assertNull(
            Pages.Saver.restore("""[{"type":"app.ripple.ui.Page.About","kind":"Gone","name":"onion"}]""")
        )
    }
}
