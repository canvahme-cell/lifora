package com.lifora.core.data.secrets

import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.X509Certificate

/** One key in a keystore: its alias and certificate's fingerprints, end date and owner. */
data class KeyInfo(val alias: String, val sha1: String, val sha256: String, val md5: String, val notAfter: Long, val owner: String)

/**
 * Opens a PKCS12 keystore (.p12 / .keystore made as PKCS12, what Android Studio makes now) with its password and reads
 * every key's certificate: SHA-1 / SHA-256 / MD5 (for Firebase and Google Sign-in), the end date and the owner. Older
 * JKS keystores cannot be opened on Android: [Result.Jks] says so, and [SigningSnippets.jksToPkcs12] converts one.
 */
object KeystoreReader {
    sealed interface Result {
        data class Keys(val keys: List<KeyInfo>) : Result
        data object WrongPassword : Result
        data object Jks : Result
        data object NotAKeystore : Result
    }

    fun read(bytes: ByteArray, password: CharArray): Result {
        if (isJks(bytes)) return Result.Jks
        val ks = runCatching { KeyStore.getInstance("PKCS12") }.getOrNull() ?: return Result.NotAKeystore
        val loaded = runCatching { ks.load(bytes.inputStream(), password) }
        if (loaded.isFailure) {
            val msg = generateSequence(loaded.exceptionOrNull()) { it.cause }.joinToString(" ") { it.message.orEmpty() }.lowercase()
            return if ("password" in msg || "mac" in msg || "decrypt" in msg || loaded.exceptionOrNull() is java.io.IOException && bytes.size > 64 && bytes[0] == 0x30.toByte()) Result.WrongPassword else Result.NotAKeystore
        }
        val keys = ks.aliases().toList().mapNotNull { a ->
            val c = ks.getCertificate(a) as? X509Certificate ?: return@mapNotNull null
            val der = c.encoded
            KeyInfo(a, fp("SHA-1", der), fp("SHA-256", der), fp("MD5", der), c.notAfter.time, c.subjectX500Principal.name)
        }
        return Result.Keys(keys)
    }

    /** JKS files start with the magic number FEEDFEED. */
    fun isJks(bytes: ByteArray): Boolean = bytes.size >= 4 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xED.toByte() && bytes[2] == 0xFE.toByte() && bytes[3] == 0xED.toByte()

    private fun fp(alg: String, der: ByteArray): String = MessageDigest.getInstance(alg).digest(der).joinToString(":") { "%02X".format(it) }
}
