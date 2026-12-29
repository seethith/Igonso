package com.igonso.app.data.store

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import com.igonso.eh.model.EhAuthCookie
import kotlinx.serialization.SerializationException
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import java.security.UnrecoverableKeyException
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class EncryptedPayload(
    val iv: ByteArray,
    val ciphertext: ByteArray,
)

/** Abstraction for AES-256-GCM AEAD encryption so JVM unit tests can swap in a JCA key without AndroidKeyStore. */
interface CookieCipher {
    fun encrypt(plain: ByteArray, aad: ByteArray): EncryptedPayload
    fun decrypt(payload: EncryptedPayload, aad: ByteArray): ByteArray
    fun resetKey() = Unit
}

/** Pure Android SDK Keystore AES-256-GCM cipher (minSdk=30, zero deprecated security-crypto dependency). */
class AndroidKeystoreCookieCipher(
    private val alias: String = KEY_ALIAS,
) : CookieCipher {

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            // Must remain false so foreground download service & cold-start CookieJar never fail before biometric prompt
            .setUserAuthenticationRequired(false)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    override fun encrypt(plain: ByteArray, aad: ByteArray): EncryptedPayload {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        cipher.updateAAD(aad)
        val ct = cipher.doFinal(plain)
        return EncryptedPayload(iv = cipher.iv, ciphertext = ct)
    }

    override fun decrypt(payload: EncryptedPayload, aad: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, payload.iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(payload.ciphertext)
    }

    override fun resetKey() {
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(alias)) ks.deleteEntry(alias)
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "igonso_auth_cookie_aes_gcm_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
    }
}

/** Pure JVM AES-256-GCM cipher for deterministic unit testing of encryption, tamper detection & migration. */
internal class JcaAesGcmCookieCipher(
    private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey(),
) : CookieCipher {
    private val rng = SecureRandom()

    override fun encrypt(plain: ByteArray, aad: ByteArray): EncryptedPayload {
        val iv = ByteArray(12).also { rng.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        return EncryptedPayload(iv = iv, ciphertext = cipher.doFinal(plain))
    }

    override fun decrypt(payload: EncryptedPayload, aad: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, payload.iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(payload.ciphertext)
    }
}

/**
 * AEAD-encrypted file store for sensitive E-Hentai / ExHentai auth cookies (`ipb_member_id`,
 * `ipb_pass_hash`, `igneous`, `sk`, `uconfig`).
 * - Stores encrypted blob atomically in `filesDir/store/auth_cookie.enc.json`
 * - Self-recovers if OS restore / ROM wipe invalidates Keystore key (never crashes on startup)
 */
class EncryptedCookieStore(
    file: File,
    private val cipher: CookieCipher = AndroidKeystoreCookieCipher(),
) {
    private val blobStore = AtomicJsonFileStore(file, EncryptedBlobDto.serializer())

    fun exists(): Boolean = blobStore.exists()

    fun save(cookie: EhAuthCookie): Boolean {
        val hasAny = cookie.memberId.isNotBlank() ||
            cookie.passHash.isNotBlank() ||
            cookie.igneous.isNotBlank() ||
            cookie.sk.isNotBlank() ||
            cookie.uconfig.isNotBlank()
        if (!hasAny) {
            blobStore.delete()
            return true
        }
        return runCatching {
            val dto = AuthCookiePayloadDto.fromDomain(cookie)
            val plain = IgonsoStoreJson.encodeToString(AuthCookiePayloadDto.serializer(), dto)
                .toByteArray(Charsets.UTF_8)
            val encrypted = cipher.encrypt(plain, AAD_BYTES)
            val encoder = Base64.getEncoder()
            val blob = EncryptedBlobDto(
                v = 1,
                alg = "AES/GCM/NoPadding",
                iv = encoder.encodeToString(encrypted.iv),
                ct = encoder.encodeToString(encrypted.ciphertext),
            )
            blobStore.write(blob)
        }.getOrDefault(false)
    }

    fun load(): EhAuthCookie? {
        val blob = blobStore.readOrNull() ?: return null
        if (blob.iv.isBlank() || blob.ct.isBlank()) return null
        return try {
            val decoder = Base64.getDecoder()
            val payload = EncryptedPayload(
                iv = decoder.decode(blob.iv),
                ciphertext = decoder.decode(blob.ct),
            )
            val plain = cipher.decrypt(payload, AAD_BYTES)
            val dto = IgonsoStoreJson.decodeFromString(
                AuthCookiePayloadDto.serializer(),
                String(plain, Charsets.UTF_8),
            )
            dto.toDomain()
        } catch (t: Throwable) {
            // Only wipe ciphertext/key on permanent crypto/format corruption; transient Keystore IPC hiccups must not log the user out.
            val unrecoverable = t is AEADBadTagException ||
                t is KeyPermanentlyInvalidatedException ||
                t is UnrecoverableKeyException ||
                t is IllegalArgumentException ||
                t is SerializationException ||
                t.cause is AEADBadTagException ||
                t.cause is KeyPermanentlyInvalidatedException ||
                t.cause is UnrecoverableKeyException
            if (unrecoverable) {
                blobStore.delete()
                cipher.resetKey()
            }
            null
        }
    }

    fun delete() {
        blobStore.delete()
    }

    private companion object {
        val AAD_BYTES: ByteArray = "igonso_auth_cookie_v1".toByteArray(Charsets.UTF_8)
    }
}
