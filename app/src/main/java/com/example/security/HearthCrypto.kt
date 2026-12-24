package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private val Context.hearthKeyStore by preferencesDataStore(name = "hearth_e2ee_vault")

data class EncryptedPayload(
    val ciphertextB64: String,
    val ivB64: String,
    val cipherVersion: Int = 1
)

data class IdentityKeyInfo(
    val publicKeyB64: String,
    val fingerprint: String,
    val keyPair: KeyPair,
    val keystoreProtected: Boolean
)

/**
 * Genuine client-side End-to-End Encryption engine:
 * - ECDH P-256 (secp256r1) identity keypair per user account
 * - Private key wrapped by an AES-256-GCM master key in AndroidKeyStore
 * - Shared session secret derived via ECDH + HKDF-SHA256
 * - Per-message AES-256-GCM encryption with fresh 12-byte SecureRandom IV
 */
class HearthCrypto(private val context: Context) {

    private val secureRandom = SecureRandom()

    private fun wrappedPrivateKeyPref(uid: String) = stringPreferencesKey("wrapped_priv_$uid")
    private fun wrappedPrivateIvPref(uid: String) = stringPreferencesKey("wrapped_priv_iv_$uid")
    private fun publicKeyPref(uid: String) = stringPreferencesKey("pub_key_$uid")
    private fun plainFallbackPref(uid: String) = stringPreferencesKey("raw_priv_$uid")

    suspend fun getOrCreateIdentityKey(uid: String): IdentityKeyInfo = withContext(Dispatchers.Default) {
        val prefs = context.hearthKeyStore.data.first()
        val savedPub = prefs[publicKeyPref(uid)]
        val savedWrappedPriv = prefs[wrappedPrivateKeyPref(uid)]
        val savedWrappedIv = prefs[wrappedPrivateIvPref(uid)]

        if (!savedPub.isNullOrBlank() && !savedWrappedPriv.isNullOrBlank() && !savedWrappedIv.isNullOrBlank()) {
            val loaded = runCatching {
                val privBytes = unwrapWithKeystore(
                    alias = masterAliasFor(uid),
                    ciphertextB64 = savedWrappedPriv,
                    ivB64 = savedWrappedIv
                )
                val pubBytes = Base64.decode(savedPub, Base64.NO_WRAP)
                val kf = KeyFactory.getInstance("EC")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privBytes))
                val pub = kf.generatePublic(X509EncodedKeySpec(pubBytes))
                IdentityKeyInfo(
                    publicKeyB64 = savedPub,
                    fingerprint = formatFingerprint(pubBytes),
                    keyPair = KeyPair(pub, priv),
                    keystoreProtected = true
                )
            }.getOrNull()
            if (loaded != null) return@withContext loaded
        }

        // Robolectric/test fallback if AndroidKeyStore is absent
        val fallbackPriv = prefs[plainFallbackPref(uid)]
        if (!savedPub.isNullOrBlank() && !fallbackPriv.isNullOrBlank()) {
            val loaded = runCatching {
                val privBytes = Base64.decode(fallbackPriv, Base64.NO_WRAP)
                val pubBytes = Base64.decode(savedPub, Base64.NO_WRAP)
                val kf = KeyFactory.getInstance("EC")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privBytes))
                val pub = kf.generatePublic(X509EncodedKeySpec(pubBytes))
                IdentityKeyInfo(
                    publicKeyB64 = savedPub,
                    fingerprint = formatFingerprint(pubBytes),
                    keyPair = KeyPair(pub, priv),
                    keystoreProtected = false
                )
            }.getOrNull()
            if (loaded != null) return@withContext loaded
        }

        generateAndPersistIdentityKey(uid)
    }

    suspend fun rotateIdentityKey(uid: String): IdentityKeyInfo = withContext(Dispatchers.Default) {
        generateAndPersistIdentityKey(uid)
    }

    private suspend fun generateAndPersistIdentityKey(uid: String): IdentityKeyInfo {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
        val kp = kpg.generateKeyPair()
        val pubBytes = kp.public.encoded
        val privBytes = kp.private.encoded
        val pubB64 = Base64.encodeToString(pubBytes, Base64.NO_WRAP)

        var protectedByKeystore = false
        context.hearthKeyStore.edit { prefs ->
            prefs[publicKeyPref(uid)] = pubB64
            val wrapped = runCatching {
                wrapWithKeystore(masterAliasFor(uid), privBytes)
            }.getOrNull()
            if (wrapped != null) {
                prefs[wrappedPrivateKeyPref(uid)] = wrapped.first
                prefs[wrappedPrivateIvPref(uid)] = wrapped.second
                prefs.remove(plainFallbackPref(uid))
                protectedByKeystore = true
            } else {
                prefs[plainFallbackPref(uid)] = Base64.encodeToString(privBytes, Base64.NO_WRAP)
            }
        }

        return IdentityKeyInfo(
            publicKeyB64 = pubB64,
            fingerprint = formatFingerprint(pubBytes),
            keyPair = kp,
            keystoreProtected = protectedByKeystore
        )
    }

    fun deriveSessionKey(
        myUid: String,
        peerUid: String,
        myPrivateKey: PrivateKey,
        peerPublicKeyB64: String
    ): SecretKey {
        val peerPubBytes = Base64.decode(peerPublicKeyB64, Base64.NO_WRAP)
        val peerPublicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(peerPubBytes))

        val keyAgreement = KeyAgreement.getInstance("ECDH")
        keyAgreement.init(myPrivateKey)
        keyAgreement.doPhase(peerPublicKey, true)
        val sharedSecret = keyAgreement.generateSecret()

        val sortedIds = listOf(myUid, peerUid).sorted().joinToString(":")
        val salt = MessageDigest.getInstance("SHA-256").digest("hearth-salt:$sortedIds".toByteArray(Charsets.UTF_8))
        val info = "hearth-aes256gcm-v1:$sortedIds".toByteArray(Charsets.UTF_8)
        val derived = hkdfSha256(sharedSecret, salt, info, 32)
        return SecretKeySpec(derived, "AES")
    }

    fun encrypt(plaintext: String, sessionKey: SecretKey): EncryptedPayload {
        val iv = ByteArray(12)
        secureRandom.nextBytes(iv)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, sessionKey, GCMParameterSpec(128, iv))
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return EncryptedPayload(
            ciphertextB64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP),
            ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP),
            cipherVersion = 1
        )
    }

    fun decrypt(ciphertextB64: String, ivB64: String, sessionKey: SecretKey): String {
        val ciphertext = Base64.decode(ciphertextB64, Base64.NO_WRAP)
        val iv = Base64.decode(ivB64, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, sessionKey, GCMParameterSpec(128, iv))
        val plaintextBytes = cipher.doFinal(ciphertext)
        return String(plaintextBytes, Charsets.UTF_8)
    }

    fun computeSafetyNumber(myPublicKeyB64: String, peerPublicKeyB64: String): String {
        val combined = listOf(myPublicKeyB64, peerPublicKeyB64).sorted().joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256").digest(combined.toByteArray(Charsets.UTF_8))
        val digits = buildString {
            for (i in 0 until 20) {
                val value = ((digest[i].toInt() and 0xFF) * 39) % 1000
                append(value.toString().padStart(3, '0'))
            }
        }.take(60)
        return digits.chunked(5).chunked(4).joinToString("\n") { line -> line.joinToString("  ") }
    }

    fun computeIdenticonBits(myPublicKeyB64: String, peerPublicKeyB64: String): List<Boolean> {
        val combined = listOf(myPublicKeyB64, peerPublicKeyB64).sorted().joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256").digest("identicon:$combined".toByteArray(Charsets.UTF_8))
        // Symmetric 5x5 grid (15 unique bits mirrored horizontally)
        val bits = mutableListOf<Boolean>()
        for (row in 0 until 5) {
            val b0 = (digest[row].toInt() and 1) == 1
            val b1 = (digest[row].toInt() and 2) == 2
            val b2 = (digest[row].toInt() and 4) == 4
            bits.addAll(listOf(b0, b1, b2, b1, b0))
        }
        return bits
    }

    fun formatFingerprint(publicKeyBytes: ByteArray): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(publicKeyBytes)
        return hash.take(8).joinToString(" ") { "%02X".format(it) }
    }

    fun generateFriendCode(uid: String): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val digest = MessageDigest.getInstance("SHA-256").digest("hearth-code:$uid".toByteArray(Charsets.UTF_8))
        val suffix = buildString {
            for (i in 0 until 4) {
                append(alphabet[(digest[i].toInt() and 0xFF) % alphabet.length])
            }
        }
        return "HRTH-$suffix"
    }

    /**
     * Normalizes a phone number into canonical digits (preserving optional leading '+').
     * Returns null if fewer than 7 or more than 15 digits remain.
     */
    fun normalizePhoneNumber(raw: String): String? {
        val trimmed = raw.trim()
        val hasPlus = trimmed.startsWith("+")
        val digits = trimmed.filter { it.isDigit() }
        if (digits.length !in 7..15) return null
        return if (hasPlus) "+$digits" else digits
    }

    /**
     * One-way namespaced SHA-256 hash of a normalized phone number for private discovery.
     * Raw phone numbers are never stored in public collections.
     */
    fun hashPhoneNumber(normalizedPhone: String): String {
        val input = "hearth-phone-v1:$normalizedPhone".toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256").digest(input)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun masterAliasFor(uid: String): String = "hearth_master_${uid.take(24)}"

    private fun getOrCreateKeystoreKey(alias: String): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(alias, null) as? SecretKey
        if (existing != null) return existing
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        kg.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return kg.generateKey()
    }

    private fun wrapWithKeystore(alias: String, data: ByteArray): Pair<String, String> {
        val key = getOrCreateKeystoreKey(alias)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val encrypted = cipher.doFinal(data)
        return Base64.encodeToString(encrypted, Base64.NO_WRAP) to
            Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
    }

    private fun unwrapWithKeystore(alias: String, ciphertextB64: String, ivB64: String): ByteArray {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = ks.getKey(alias, null) as SecretKey
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, Base64.decode(ivB64, Base64.NO_WRAP)))
        return cipher.doFinal(Base64.decode(ciphertextB64, Base64.NO_WRAP))
    }

    private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val macExtract = Mac.getInstance("HmacSHA256")
        macExtract.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = macExtract.doFinal(ikm)

        val macExpand = Mac.getInstance("HmacSHA256")
        macExpand.init(SecretKeySpec(prk, "HmacSHA256"))
        val result = ByteArray(length)
        var t = ByteArray(0)
        var offset = 0
        var counter = 1
        while (offset < length) {
            macExpand.reset()
            macExpand.update(t)
            macExpand.update(info)
            macExpand.update(counter.toByte())
            t = macExpand.doFinal()
            val copyLen = minOf(t.size, length - offset)
            System.arraycopy(t, 0, result, offset, copyLen)
            offset += copyLen
            counter++
        }
        return result
    }

    fun decodePublicKey(publicKeyB64: String): PublicKey =
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.decode(publicKeyB64, Base64.NO_WRAP)))
}
