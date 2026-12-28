package io.github.huh12312.travelingtrivia.data

import io.github.huh12312.travelingtrivia.llm.LlmProvider
import java.util.Base64
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Exercises the real AES-GCM code path with ordinary JCA keys standing in for Android Keystore ones. */
class ApiKeyStoreTest {
    private class Keys {
        val byAlias = HashMap<String, SecretKey>()
        fun keyFor(alias: String): SecretKey = byAlias.getOrPut(alias) {
            KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        }
    }

    private class MapStorage : BlobStorage {
        val map = HashMap<String, String>()
        override fun get(name: String): String? = map[name]
        override fun put(name: String, value: String) { map[name] = value }
        override fun remove(name: String) { map.remove(name) }
    }

    private fun store(keys: Keys = Keys(), storage: MapStorage = MapStorage()) = ApiKeyStore(
        box = AesGcmBox(keys::keyFor),
        storage = storage,
        encode = { Base64.getEncoder().encodeToString(it) },
        decode = { Base64.getDecoder().decode(it) },
    )

    @Test
    fun `a key round-trips and is never stored in the clear`() {
        val storage = MapStorage()
        val s = store(storage = storage)
        s.set(LlmProvider.ANTHROPIC, "  sk-ant-secret-value-1234  ")
        assertEquals("sk-ant-secret-value-1234", s.get(LlmProvider.ANTHROPIC))
        assertEquals(setOf(LlmProvider.ANTHROPIC), s.present.value)
        assertTrue(storage.map.values.none { "secret" in it })
        assertTrue(storage.map.values.none { "secret" in String(Base64.getDecoder().decode(it), Charsets.ISO_8859_1) })
    }

    @Test
    fun `each provider has its own key and its own encryption key`() {
        val keys = Keys()
        val s = store(keys)
        s.set(LlmProvider.ANTHROPIC, "key-for-anthropic")
        s.set(LlmProvider.OPENAI, "key-for-openai")
        assertEquals("key-for-anthropic", s.get(LlmProvider.ANTHROPIC))
        assertEquals("key-for-openai", s.get(LlmProvider.OPENAI))
        assertNull(s.get(LlmProvider.OPENROUTER))
        assertEquals(2, keys.byAlias.size)
    }

    @Test
    fun `encrypting the same key twice gives different blobs`() {
        val box = AesGcmBox(Keys()::keyFor)
        assertFalse(box.seal("a", "same").contentEquals(box.seal("a", "same")))
    }

    @Test
    fun `a tampered blob is rejected`() {
        val box = AesGcmBox(Keys()::keyFor)
        val blob = box.seal("a", "sk-something")
        blob[blob.size - 1] = (blob[blob.size - 1].toInt() xor 1).toByte()
        assertFailsWith<Exception> { box.open("a", blob) }
    }

    @Test
    fun `a blob that can no longer be decrypted counts as no key`() {
        val storage = MapStorage()
        store(Keys(), storage).set(LlmProvider.OPENAI, "sk-old-device")
        // Same stored data, different keystore: what a restored backup would look like.
        val restored = store(Keys(), storage)
        assertNull(restored.get(LlmProvider.OPENAI))
        assertTrue(restored.present.value.isEmpty())
    }

    @Test
    fun `removing and blanking both clear the key`() {
        val storage = MapStorage()
        val s = store(storage = storage)
        s.set(LlmProvider.OPENROUTER, "sk-or-1")
        s.remove(LlmProvider.OPENROUTER)
        assertNull(s.get(LlmProvider.OPENROUTER))
        s.set(LlmProvider.OPENROUTER, "sk-or-2")
        s.set(LlmProvider.OPENROUTER, "   ")
        assertNull(s.get(LlmProvider.OPENROUTER))
        assertTrue(storage.map.isEmpty())
        assertTrue(s.present.value.isEmpty())
    }

    @Test
    fun `masking hides the middle of the key`() {
        val masked = ApiKeyStore.mask("sk-ant-api03-abcdefghijklmnop-wxyz")
        assertTrue(masked.startsWith("sk-ant"))
        assertTrue(masked.endsWith("wxyz"))
        assertFalse("abcdefghijklmnop" in masked)
        assertNotEquals("short", ApiKeyStore.mask("short"))
        assertFalse("short" in ApiKeyStore.mask("short"))
    }
}
