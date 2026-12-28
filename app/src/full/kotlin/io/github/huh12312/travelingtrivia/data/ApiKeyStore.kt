package io.github.huh12312.travelingtrivia.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import io.github.huh12312.travelingtrivia.llm.LlmProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-256-GCM with a fresh random nonce per message. The blob layout is `nonce (12 bytes) || ciphertext+tag`.
 * [keyFor] supplies the secret key for an alias; on a device that is an Android Keystore key that never
 * leaves secure hardware.
 */
class AesGcmBox(private val keyFor: (alias: String) -> SecretKey) {
    fun seal(alias: String, plain: String): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keyFor(alias))
        val nonce = cipher.iv
        check(nonce.size == NONCE_BYTES) { "Unexpected nonce length" }
        return nonce + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
    }

    /** Throws if the blob was tampered with or the key has changed. */
    fun open(alias: String, blob: ByteArray): String {
        require(blob.size > NONCE_BYTES) { "Blob too short" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, keyFor(alias), GCMParameterSpec(TAG_BITS, blob, 0, NONCE_BYTES))
        return String(cipher.doFinal(blob, NONCE_BYTES, blob.size - NONCE_BYTES), Charsets.UTF_8)
    }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val NONCE_BYTES = 12
        private const val TAG_BITS = 128
    }
}

/** Minimal string storage, so the key store can be tested without Android. */
interface BlobStorage {
    fun get(name: String): String?
    fun put(name: String, value: String)
    fun remove(name: String)
}

/**
 * The player's own LLM API keys, one per provider, encrypted at rest.
 * Keys are never logged; the UI only ever shows [mask]ed versions.
 */
class ApiKeyStore(
    private val box: AesGcmBox,
    private val storage: BlobStorage,
    private val encode: (ByteArray) -> String,
    private val decode: (String) -> ByteArray,
) {
    private val _present = MutableStateFlow(LlmProvider.entries.filter { read(it) != null }.toSet())

    /** Providers that currently have a usable key. */
    val present: StateFlow<Set<LlmProvider>> = _present.asStateFlow()

    fun get(provider: LlmProvider): String? = read(provider)

    fun set(provider: LlmProvider, key: String) {
        val clean = key.trim()
        if (clean.isEmpty()) return remove(provider)
        storage.put(name(provider), encode(box.seal(alias(provider), clean)))
        _present.value = _present.value + provider
    }

    fun remove(provider: LlmProvider) {
        storage.remove(name(provider))
        _present.value = _present.value - provider
    }

    /** A stored blob that can no longer be decrypted (restored backup, wiped keystore) counts as no key. */
    private fun read(provider: LlmProvider): String? {
        val stored = storage.get(name(provider)) ?: return null
        return runCatching { box.open(alias(provider), decode(stored)) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    companion object {
        const val PREFS_NAME = "ai_keys"

        private fun name(provider: LlmProvider) = "key_${provider.name.lowercase()}"
        fun alias(provider: LlmProvider) = "tt_api_key_${provider.name.lowercase()}"

        /** "sk-ant-abc…wxyz": enough to recognise a key, never enough to use it. */
        fun mask(key: String): String {
            val k = key.trim()
            if (k.length < 12) return "•".repeat(8)
            return k.take(6) + "••••••••" + k.takeLast(4)
        }

        fun create(context: Context): ApiKeyStore {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val storage = object : BlobStorage {
                override fun get(name: String): String? = prefs.getString(name, null)
                override fun put(name: String, value: String) = prefs.edit { putString(name, value) }
                override fun remove(name: String) = prefs.edit { remove(name) }
            }
            return ApiKeyStore(
                box = AesGcmBox(::androidKeystoreKey),
                storage = storage,
                encode = { Base64.encodeToString(it, Base64.NO_WRAP) },
                decode = { Base64.decode(it, Base64.NO_WRAP) },
            )
        }

        private const val ANDROID_KEYSTORE = "AndroidKeyStore"

        @Synchronized
        private fun androidKeystoreKey(alias: String): SecretKey {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            (keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            generator.init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            return generator.generateKey()
        }
    }
}
