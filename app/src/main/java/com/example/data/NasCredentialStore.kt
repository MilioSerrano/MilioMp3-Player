package com.example.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts and persists NAS repository passwords at rest using a device-bound
 * Android Keystore AES-256-GCM key. Never stores plaintext passwords on disk.
 */
class NasCredentialStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )
    private val inMemoryFallback = ConcurrentHashMap<String, String>()

    fun savePassword(repoId: String, password: String) {
        if (repoId.isBlank()) return
        inMemoryFallback[repoId] = password
        val encrypted = encryptWithKeystore(password)
        if (encrypted != null) {
            prefs.edit().putString(keyFor(repoId), encrypted).apply()
        }
    }

    fun getPassword(repoId: String): String? {
        if (repoId.isBlank()) return null
        inMemoryFallback[repoId]?.let { return it }
        val stored = prefs.getString(keyFor(repoId), null) ?: return null
        val decrypted = decryptWithKeystore(stored)
        if (decrypted != null) {
            inMemoryFallback[repoId] = decrypted
        }
        return decrypted
    }

    fun hasPassword(repoId: String): Boolean {
        if (repoId.isBlank()) return false
        return inMemoryFallback.containsKey(repoId) || prefs.contains(keyFor(repoId))
    }

    fun removePassword(repoId: String) {
        if (repoId.isBlank()) return
        inMemoryFallback.remove(repoId)
        prefs.edit().remove(keyFor(repoId)).apply()
    }

    fun clearAll() {
        inMemoryFallback.clear()
        prefs.edit().clear().apply()
    }

    private fun keyFor(repoId: String): String = "pwd_$repoId"

    private fun getOrCreateSecretKey(): SecretKey? {
        return runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return@runCatching existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGen.init(spec)
            keyGen.generateKey()
        }.getOrNull()
    }

    private fun encryptWithKeystore(plainText: String): String? {
        val secretKey = getOrCreateSecretKey() ?: return null
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
            val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
            val dataB64 = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
            "$ivB64:$dataB64"
        }.getOrNull()
    }

    private fun decryptWithKeystore(payload: String): String? {
        val parts = payload.split(':')
        if (parts.size != 2) return null
        val secretKey = getOrCreateSecretKey() ?: return null
        return runCatching {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
        }.getOrNull()
    }

    companion object {
        const val PREFS_NAME = "nas_secure_credentials"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "miliop3_nas_credentials_aes_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH_BITS = 128
    }
}
