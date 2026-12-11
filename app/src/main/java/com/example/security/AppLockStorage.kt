package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Abstraction for persisting the App Lock enabled boolean so business logic can be unit tested.
 */
interface AppLockStore {
    fun isAppLockEnabled(): Boolean
    fun setAppLockEnabled(enabled: Boolean)
}

/**
 * Keystore-backed secure storage for the App Lock preference.
 *
 * Uses Android Keystore AES-256-GCM authenticated encryption (natively supported on API 23+,
 * compatible with minSdk = 24 with zero third-party dependencies).
 *
 * Never stores any biometric data, PIN, pattern, or password — only the authenticated
 * enabled/disabled preference state. Fails closed if an existing stored record is corrupted
 * or tampered with so App Lock cannot be bypassed by editing local preference files.
 */
class AppLockStorage(context: Context) : AppLockStore {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun isAppLockEnabled(): Boolean {
        val encoded = prefs.getString(KEY_LOCK_STATE, null) ?: return false
        return decryptFlagFailClosed(encoded)
    }

    override fun setAppLockEnabled(enabled: Boolean) {
        val encrypted = encryptFlag(enabled)
        prefs.edit().putString(KEY_LOCK_STATE, encrypted).apply()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encryptFlag(enabled: Boolean): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val plaintext = byteArrayOf(if (enabled) 1 else 0)
        val ciphertext = cipher.doFinal(plaintext)
        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decryptFlagFailClosed(encoded: String): Boolean {
        return runCatching {
            val raw = Base64.decode(encoded, Base64.NO_WRAP)
            if (raw.size < 2) return@runCatching true
            val ivLen = raw[0].toInt() and 0xFF
            if (ivLen <= 0 || raw.size <= 1 + ivLen) return@runCatching true
            val iv = raw.copyOfRange(1, 1 + ivLen)
            val ciphertext = raw.copyOfRange(1 + ivLen, raw.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            val plaintext = cipher.doFinal(ciphertext)
            plaintext.isNotEmpty() && plaintext[0] == 1.toByte()
        }.getOrElse {
            // Fail closed: if a stored lock record cannot be verified, keep App Lock engaged.
            true
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "build_app_lock_pref_aes256_gcm"
        const val PREFS_NAME = "build_secure_app_lock"
        const val KEY_LOCK_STATE = "lock_enabled_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
    }
}
