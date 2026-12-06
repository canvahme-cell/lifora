package com.lifora.core.sync.family

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The book's secret (32 random bytes) travels only inside the invite. From it come the encryption key (never sent
 * anywhere) and the join token (the server keeps only its SHA-256). Entries are AES-256-GCM sealed on the phone.
 */
object FamilyCrypto {
    private val rnd = SecureRandom()
    private val b64 = Base64.getUrlEncoder().withoutPadding()
    private val unb64 = Base64.getUrlDecoder()

    fun newSecret(): ByteArray = ByteArray(32).also { rnd.nextBytes(it) }

    /** HKDF-SHA256 (RFC 5869) with an empty salt, one block. */
    fun derive(secret: ByteArray, info: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(ByteArray(32), "HmacSHA256"))
        val prk = mac.doFinal(secret)
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        mac.update(info.toByteArray())
        mac.update(1)
        return mac.doFinal()
    }

    fun key(secret: ByteArray) = derive(secret, "lifora-book-key")
    fun joinToken(secret: ByteArray): String = b64.encodeToString(derive(secret, "lifora-book-join"))
    fun sha256Hex(s: String): String = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    fun seal(key: ByteArray, plain: String): String {
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return b64.encodeToString(iv + c.doFinal(plain.toByteArray()))
    }

    fun open(key: ByteArray, sealed: String): String? = runCatching {
        val all = unb64.decode(sealed)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, all, 0, 12))
        String(c.doFinal(all, 12, all.size - 12))
    }.getOrNull()

    /** "lifora-book:<id>:<secret>:<name>" — what the QR code holds. */
    fun invite(bookId: String, secret: ByteArray, name: String): String = "lifora-book:$bookId:${b64.encodeToString(secret)}:${b64.encodeToString(name.toByteArray())}"

    data class Invite(val bookId: String, val secret: ByteArray, val name: String)

    fun parseInvite(text: String): Invite? = runCatching {
        val p = text.trim().split(':')
        require(p.size == 4 && p[0] == "lifora-book")
        java.util.UUID.fromString(p[1])
        Invite(p[1], unb64.decode(p[2]).also { require(it.size == 32) }, String(unb64.decode(p[3])))
    }.getOrNull()
}
