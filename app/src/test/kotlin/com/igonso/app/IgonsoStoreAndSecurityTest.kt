package com.igonso.app

import com.igonso.app.data.ReadHistoryEntry
import com.igonso.app.data.store.AtomicJsonFileStore
import com.igonso.app.data.store.EncryptedCookieStore
import com.igonso.app.data.store.IgonsoStoreJson
import com.igonso.app.data.store.JcaAesGcmCookieCipher
import com.igonso.app.data.store.ReadHistoryEntryDto
import com.igonso.app.data.store.StoreEnvelope
import com.igonso.app.ui.screens.isAllowedLoginHost
import com.igonso.eh.model.EhAuthCookie
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class IgonsoStoreAndSecurityTest {

    @Test
    fun `atomic json store survives primary file corruption via rolling backup`() {
        val dir = Files.createTempDirectory("igonso_atomic_store").toFile()
        try {
            val file = File(dir, "history.json")
            val store = AtomicJsonFileStore(
                file,
                StoreEnvelope.serializer(ListSerializer(ReadHistoryEntryDto.serializer())),
            )
            val v1 = StoreEnvelope(
                schemaVersion = 1,
                updatedAtMs = 100L,
                data = listOf(ReadHistoryEntryDto(gid = 101L, token = "tok1", title = "First", lastPage = 7)),
            )
            val v2 = StoreEnvelope(
                schemaVersion = 1,
                updatedAtMs = 200L,
                data = listOf(ReadHistoryEntryDto(gid = 102L, token = "tok2", title = "Second", lastPage = 12)),
            )
            assertTrue(store.write(v1))
            assertTrue(store.write(v2))
            assertEquals(102L, store.readOrNull()?.data?.first()?.gid)

            // Corrupt primary file as if power failed mid-write; must seamlessly recover v1 from .bak!
            file.writeText("{corrupted_json_truncated")
            val recovered = store.readOrNull()
            assertNotNull(recovered)
            assertEquals(101L, recovered!!.data.first().gid)
            assertEquals(7, recovered.data.first().lastPage)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `kotlinx serialization handles missing fields and unknown keys without NPE`() {
        val sparseJson = """{"gid": 999, "token": "abc", "unknownFutureField": 42}"""
        val dto = IgonsoStoreJson.decodeFromString(ReadHistoryEntryDto.serializer(), sparseJson)
        val domain: ReadHistoryEntry? = dto.toDomain()
        assertNotNull(domain)
        assertEquals(999L, domain!!.gid)
        assertEquals("#999", domain.title)
        assertEquals(1, domain.lastPage)
        assertEquals("MISC", domain.categoryName)
    }

    @Test
    fun `encrypted cookie store uses AES-GCM, hides secrets on disk, and self-recovers on tampering`() {
        val dir = Files.createTempDirectory("igonso_cookie_enc").toFile()
        try {
            val file = File(dir, "auth_cookie.enc.json")
            val cipher = JcaAesGcmCookieCipher()
            val store = EncryptedCookieStore(file, cipher)

            val secretCookie = EhAuthCookie(
                memberId = "778899",
                passHash = "super_secret_pass_hash_0123456789abcdef",
                igneous = "secret_igneous_token",
                sk = "sk_value",
                uconfig = "uh_p",
            )
            assertTrue(store.save(secretCookie))
            val onDisk = file.readText()
            assertFalse("Plaintext passHash must never appear on disk", onDisk.contains("super_secret_pass_hash"))
            assertFalse("Plaintext igneous must never appear on disk", onDisk.contains("secret_igneous_token"))
            assertEquals(secretCookie, store.load())

            // Tamper with ciphertext -> AEAD tag check rejects it cleanly and self-cleans without crashing
            file.writeText(onDisk.replace("==\"", "AA\""))
            // Force corrupt ct field
            val mutated = onDisk.replace(Regex("\"ct\":\"([^\"]+)\"")) { m ->
                val raw = m.groupValues[1]
                val flipped = (if (raw.first() == 'A') 'B' else 'A') + raw.drop(1)
                "\"ct\":\"$flipped\""
            }
            file.writeText(mutated)
            assertNull(store.load())
            assertFalse(store.exists())

            // Saving empty cookie deletes the file cleanly
            assertTrue(store.save(secretCookie))
            assertTrue(store.exists())
            assertTrue(store.save(EhAuthCookie()))
            assertFalse(store.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `webview login host allowlist blocks arbitrary phishing hosts`() {
        assertTrue(isAllowedLoginHost("forums.e-hentai.org"))
        assertTrue(isAllowedLoginHost("e-hentai.org"))
        assertTrue(isAllowedLoginHost("exhentai.org"))
        assertTrue(isAllowedLoginHost("challenges.cloudflare.com"))
        assertFalse(isAllowedLoginHost("evil-e-hentai.org"))
        assertFalse(isAllowedLoginHost("phishing.example.com"))
    }

    @Test
    fun `route serializer preserves nested stack, strips transient WebLogin, and guards corrupt json`() {
        val stack = listOf(
            IgonsoRoute.MainTabs,
            IgonsoRoute.Detail(1001L, "tok1", "https://ehgt.org/1.jpg"),
            IgonsoRoute.Detail(1002L, "tok2", "https://ehgt.org/2.jpg"),
            IgonsoRoute.Reader,
            IgonsoRoute.WebLogin,
        )
        val encoded = IgonsoRouteSerializer.encode(stack)
        val decoded = IgonsoRouteSerializer.decode(encoded)
        assertEquals(4, decoded.size)
        assertEquals(IgonsoRoute.MainTabs, decoded[0])
        assertEquals(IgonsoRoute.Detail(1001L, "tok1", "https://ehgt.org/1.jpg"), decoded[1])
        assertEquals(IgonsoRoute.Detail(1002L, "tok2", "https://ehgt.org/2.jpg"), decoded[2])
        assertEquals(IgonsoRoute.Reader, decoded[3])

        // Corrupt JSON always safely falls back to root MainTabs
        assertEquals(listOf(IgonsoRoute.MainTabs), IgonsoRouteSerializer.decode("{broken"))
        assertEquals(listOf(IgonsoRoute.MainTabs), IgonsoRouteSerializer.decode(null))
    }

    @Test
    fun `encrypted cookie store preserves ciphertext on transient keystore IPC failure`() {
        val dir = Files.createTempDirectory("igonso_cookie_ipc_test").toFile()
        try {
            val file = File(dir, "auth_cookie.enc.json")
            val realCipher = JcaAesGcmCookieCipher()
            val secretCookie = EhAuthCookie(memberId = "54321", passHash = "keepme123", igneous = "ig999")
            assertTrue(EncryptedCookieStore(file, realCipher).save(secretCookie))

            var resetCalled = false
            val flakyCipher = object : com.igonso.app.data.store.CookieCipher {
                override fun encrypt(plain: ByteArray, aad: ByteArray) = realCipher.encrypt(plain, aad)
                override fun decrypt(payload: com.igonso.app.data.store.EncryptedPayload, aad: ByteArray): ByteArray {
                    throw IllegalStateException("Transient keystore binder timeout")
                }
                override fun resetKey() {
                    resetCalled = true
                }
            }
            val flakyStore = EncryptedCookieStore(file, flakyCipher)
            assertNull(flakyStore.load())
            assertTrue("Transient IPC error must not delete ciphertext", file.exists())
            assertFalse("Transient IPC error must not reset Keystore key", resetCalled)
            assertEquals(secretCookie, EncryptedCookieStore(file, realCipher).load())
        } finally {
            dir.deleteRecursively()
        }
    }
}
