package com.otaripper.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Stores the optional GitHub token encrypted with an Android Keystore AES/GCM key. */
object TokenStore {
    private const val PREFS = "otaripper_prefs"
    private const val ENC_KEY = "github_token_enc"
    private const val LEGACY_KEY = "github_token"
    private const val KEY_ALIAS = "ripp_n_flash_github_token_key"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    fun load(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val enc = prefs.getString(ENC_KEY, null)
        if (!enc.isNullOrBlank()) {
            try {
                val raw = Base64.decode(enc, Base64.NO_WRAP)
                if (raw.size > 12) {
                    val cipher = Cipher.getInstance(TRANSFORMATION)
                    cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, raw, 0, 12))
                    return String(cipher.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
                }
            } catch (_: Throwable) {
                // Key invalidation or corrupt token: drop it and fall through.
                prefs.edit().remove(ENC_KEY).apply()
            }
        }
        val legacy = prefs.getString(LEGACY_KEY, "").orEmpty()
        if (legacy.isNotBlank()) {
            save(context, legacy)
        }
        return legacy
    }

    fun save(context: Context, token: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit().remove(LEGACY_KEY)
        if (token.isBlank()) {
            editor.remove(ENC_KEY).apply()
            return
        }
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + ciphertext.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
            editor.putString(ENC_KEY, Base64.encodeToString(combined, Base64.NO_WRAP)).apply()
        } catch (_: Throwable) {
            // Never fall back to plaintext storage if Keystore is unavailable.
            editor.remove(ENC_KEY).apply()
        }
    }

    fun clear(context: Context) {
        save(context, "")
    }
}
