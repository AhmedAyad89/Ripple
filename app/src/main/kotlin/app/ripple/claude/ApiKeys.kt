package app.ripple.claude

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where the user's Claude API key stands. */
enum class KeyState { Missing, Working, Refused, OutOfCredit }

/**
 * The user's own Claude API key. It is kept in [preferences], encrypted with a key that never leaves the phone's
 * hardware ([phoneKey]), and it is not in the database, so an export can't carry it.
 */
class ApiKeys(private val preferences: SharedPreferences, private val phoneKey: PhoneKey) {
    private val _state = MutableStateFlow(readState())

    /** A new key counts as working until Claude says otherwise. */
    val state: StateFlow<KeyState> = _state.asStateFlow()

    /** Null when none was set, or when the phone can no longer decrypt it. */
    fun current(): String? = preferences.getString(KEY, null)?.let(::decrypt)

    /** Replaces the key. A blank one removes it. */
    fun set(key: String) {
        val clean = key.filterNot { it.isWhitespace() }
        val encrypted = when {
            clean.isEmpty() -> null

            else -> try {
                encrypt(clean, phoneKey.get())
            } catch (e: Exception) {
                // The phone's key is damaged. Nothing is lost with it, since what it encrypted is being replaced.
                if (!e.isFromKeystore) throw e
                encrypt(clean, phoneKey.replace())
            }
        }
        preferences.edit {
            if (encrypted == null) remove(KEY) else putString(KEY, encrypted)
            // Anything outside plain ASCII can't even be sent, so it is refused here.
            if (clean.all { it in '!'..'~' }) remove(TROUBLE) else putString(TROUBLE, KeyState.Refused.name)
        }
        _state.value = readState()
    }

    /** What Claude made of [key]. Ignored if the user has changed the key since. */
    internal fun report(key: String, state: KeyState) {
        if (state == _state.value || key != current()) return
        preferences.edit { if (state == KeyState.Working) remove(TROUBLE) else putString(TROUBLE, state.name) }
        _state.value = state
    }

    private fun readState(): KeyState = when {
        current() == null -> KeyState.Missing
        else -> preferences.getString(TROUBLE, null)?.let(KeyState::valueOf) ?: KeyState.Working
    }

    private fun encrypt(text: String, key: SecretKey): String {
        val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.ENCRYPT_MODE, key) }
        return listOf(cipher.iv, cipher.doFinal(text.encodeToByteArray()))
            .joinToString(":") { Base64.encodeToString(it, Base64.NO_WRAP) }
    }

    private fun decrypt(stored: String): String? = try {
        val (iv, secret) = stored.split(":").map { Base64.decode(it, Base64.NO_WRAP) }
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.DECRYPT_MODE, phoneKey.get(), GCMParameterSpec(TAG_BITS, iv))
        cipher.doFinal(secret).decodeToString()
    } catch (e: Exception) {
        if (!e.isFromKeystore) throw e
        null
    }

    /** Android Keystore reports its troubles as either. */
    private val Exception.isFromKeystore get() = this is GeneralSecurityException || this is ProviderException

    companion object {
        private const val KEY = "claude_api_key"
        private const val TROUBLE = "claude_api_key_trouble"
        private const val CIPHER = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128
    }
}

/** The key that encrypts the API key. */
interface PhoneKey {
    fun get(): SecretKey

    /** Throws the old one away. */
    fun replace(): SecretKey
}

/** Held by Android Keystore, and made on first use. */
object KeystoreKey : PhoneKey {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "api_key"

    override fun get(): SecretKey = keystore().getKey(ALIAS, null) as? SecretKey ?: make()

    override fun replace(): SecretKey {
        keystore().deleteEntry(ALIAS)
        return make()
    }

    private fun keystore() = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun make(): SecretKey {
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            .apply { init(spec) }
            .generateKey()
    }
}
