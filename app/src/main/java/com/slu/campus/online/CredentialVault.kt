package com.slu.campus.online

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts the locally stored account/credential blob with an AES-GCM key that
 * never leaves the Android Keystore. Robolectric has no AndroidKeyStore
 * provider, so JVM unit tests use an explicit test-only plain encoding.
 */
class CredentialVault(context: Context) {

    private val prefs = context.getSharedPreferences("slu_secure_store", Context.MODE_PRIVATE)
    private val isRobolectric = Build.FINGERPRINT.contains("robolectric", ignoreCase = true)

    private val lock = Any()

    fun load(): String? = synchronized(lock) {
        val stored = prefs.getString(KEY_PAYLOAD, null) ?: return null
        runCatching { decrypt(stored) }.getOrNull()
    }

    fun save(plainText: String) = synchronized(lock) {
        prefs.edit().putString(KEY_PAYLOAD, encrypt(plainText)).apply()
    }

    fun clear() = synchronized(lock) {
        prefs.edit().remove(KEY_PAYLOAD).apply()
    }

    private fun encrypt(plainText: String): String {
        if (isRobolectric) {
            return TEST_PREFIX + Base64.encodeToString(plainText.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val cipherText = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv + cipherText, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        if (stored.startsWith(TEST_PREFIX)) {
            return String(Base64.decode(stored.removePrefix(TEST_PREFIX), Base64.NO_WRAP), Charsets.UTF_8)
        }
        val payload = Base64.decode(stored, Base64.NO_WRAP)
        require(payload.size > IV_LENGTH) { "Corrupted credential payload" }
        val iv = payload.copyOfRange(0, IV_LENGTH)
        val cipherText = payload.copyOfRange(IV_LENGTH, payload.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(cipherText), Charsets.UTF_8)
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "slu_campus_online_vault"
        const val KEY_PAYLOAD = "payload"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
        const val TEST_PREFIX = "test-plain:"
    }
}
