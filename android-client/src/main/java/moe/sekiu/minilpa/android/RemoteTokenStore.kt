package moe.sekiu.minilpa.android

import android.content.Context
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties

/** Stores the Remote bearer token encrypted with an Android Keystore AES key. */
internal class RemoteTokenStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("remote-credentials", Context.MODE_PRIVATE)

    fun read(): String {
        val iv = preferences.getString(IV_KEY, null)
        val ciphertext = preferences.getString(CIPHERTEXT_KEY, null)
        if (iv == null || ciphertext == null) {
            if (iv != null || ciphertext != null) clear()
            return ""
        }

        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, Base64.decode(iv, Base64.NO_WRAP)))
            String(cipher.doFinal(Base64.decode(ciphertext, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (_: Exception) {
            // Keystore keys do not move with Android backups; remove ciphertext restored without its key.
            clear()
            ""
        }
    }

    fun save(token: String): Boolean {
        if (token.isBlank()) {
            clear()
            return true
        }

        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val ciphertext = Base64.encodeToString(cipher.doFinal(token.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
            val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            preferences.edit()
                .putString(IV_KEY, iv)
                .putString(CIPHERTEXT_KEY, ciphertext)
                .commit()
        } catch (_: Exception) {
            runCatching { KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }.deleteEntry(KEY_ALIAS) }
            clear()
            false
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun clear() {
        preferences.edit().remove(IV_KEY).remove(CIPHERTEXT_KEY).apply()
    }

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val KEY_ALIAS = "esim-minilpa-remote-token"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
        const val IV_KEY = "token-iv"
        const val CIPHERTEXT_KEY = "token-ciphertext"
    }
}
