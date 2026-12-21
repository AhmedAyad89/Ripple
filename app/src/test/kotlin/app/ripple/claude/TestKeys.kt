package app.ripple.claude

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import javax.crypto.KeyGenerator

/** Android Keystore doesn't exist off a phone, so tests encrypt with a key made for the occasion. */
fun testKeys(): ApiKeys {
    val phoneKey = KeyGenerator.getInstance("AES").generateKey()
    val context = ApplicationProvider.getApplicationContext<Context>()
    return ApiKeys(context.getSharedPreferences("test-secrets", Context.MODE_PRIVATE)) { phoneKey }
}
