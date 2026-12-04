package com.lifora.core.security.vault

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cryptography for the Secrets Vault. Items are encrypted with a random 256-bit vault key (AES-256-GCM).
 * The vault key itself is stored only "wrapped": encrypted with a key derived from the master password,
 * and separately with a key derived from the recovery code. Nothing readable is ever stored.
 */
object VaultCrypto {
    const val PASSWORD_ITERATIONS = 600_000
    const val RECOVERY_ITERATIONS = 120_000
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private val random = SecureRandom()

    fun randomBytes(n: Int): ByteArray = ByteArray(n).also { random.nextBytes(it) }

    fun newVaultKey(): ByteArray = randomBytes(32)

    /** PBKDF2-HMAC-SHA256. The char array is not kept. */
    fun deriveKey(secret: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(secret, salt, iterations, 256)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /** AES-256-GCM. Output: 12-byte IV followed by ciphertext+tag. [aad] binds the data to its record id. */
    fun encrypt(key: ByteArray, plain: ByteArray, aad: ByteArray? = null): ByteArray {
        val iv = randomBytes(IV_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        aad?.let { cipher.updateAAD(it) }
        return iv + cipher.doFinal(plain)
    }

    /** Throws if the key is wrong or the data was changed. */
    fun decrypt(key: ByteArray, data: ByteArray, aad: ByteArray? = null): ByteArray {
        require(data.size > IV_BYTES) { "Ciphertext too short" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, data, 0, IV_BYTES))
        aad?.let { cipher.updateAAD(it) }
        return cipher.doFinal(data, IV_BYTES, data.size - IV_BYTES)
    }

    private const val B32 = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" // no I, O, 0, 1: easy to copy by hand

    /** 30 random characters (150 bits) shown as 6 groups of 5, e.g. "K7QPM-2XWZD-...". */
    fun newRecoveryCode(): String = (0 until 30).map { B32[random.nextInt(B32.length)] }
        .chunked(5).joinToString("-") { it.joinToString("") }

    /** Normalises what the user typed: upper case, spaces and dashes removed, regrouped. */
    fun normalizeRecoveryCode(input: String): String = input.uppercase()
        .filter { it in B32 }
        .chunked(5)
        .joinToString("-")
}
