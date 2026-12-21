package app.ripple.claude

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Android Keystore doesn't exist off a phone, so tests encrypt with a key made for the occasion. */
class TestPhoneKey : PhoneKey {
    private var key = replace()

    /** Thrown instead of handing out the key, until it is replaced. */
    var trouble: Exception? = null

    override fun get(): SecretKey = trouble?.let { throw it } ?: key

    override fun replace(): SecretKey {
        trouble = null
        return KeyGenerator.getInstance("AES").generateKey().also { key = it }
    }
}

fun testKeys(): ApiKeys {
    val context = ApplicationProvider.getApplicationContext<Context>()
    return ApiKeys(context.getSharedPreferences("test-secrets", Context.MODE_PRIVATE), TestPhoneKey())
}
