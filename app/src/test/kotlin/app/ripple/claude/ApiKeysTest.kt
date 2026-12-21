package app.ripple.claude

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ApiKeysTest {
    private val preferences = ApplicationProvider.getApplicationContext<Context>()
        .getSharedPreferences("test-secrets", Context.MODE_PRIVATE)
    private val phoneKey = TestPhoneKey()

    private fun open() = ApiKeys(preferences, phoneKey)

    @Test
    fun `the key is stored encrypted, comes back, and can be removed`() {
        assertEquals(KeyState.Missing, open().state.value)

        open().set(" made-up-key\n")
        assertEquals("made-up-key", open().current())
        assertEquals(KeyState.Working, open().state.value)
        assertFalse(preferences.all.values.any { "made-up-key" in it.toString() })

        open().set("")
        assertNull(open().current())
        assertEquals(KeyState.Missing, open().state.value)
    }

    @Test
    fun `what Claude made of the key lasts until there is a new one`() {
        val keys = open()
        keys.set("first")
        keys.report("first", KeyState.OutOfCredit)
        assertEquals(KeyState.OutOfCredit, open().state.value)

        keys.set("second")
        keys.report("first", KeyState.Refused)
        assertEquals("news about the old key is ignored", KeyState.Working, keys.state.value)
    }

    @Test
    fun `a key that can't be a key is refused, and one the phone can't decrypt is missing`() {
        open().set("schlüssel")
        assertEquals(KeyState.Refused, open().state.value)

        assertEquals(KeyState.Missing, ApiKeys(preferences, TestPhoneKey()).state.value)
    }

    @Test
    fun `trouble with the phone's own key never stands in the way of a new API key`() {
        listOf(ProviderException("Keystore is busy"), UnrecoverableKeyException("damaged")).forEach {
            open().set("first")
            phoneKey.trouble = it
            assertEquals(KeyState.Missing, open().state.value)

            open().set("second")
            assertEquals("second", open().current())
        }
    }
}
