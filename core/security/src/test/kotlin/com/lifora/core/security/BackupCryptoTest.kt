package com.lifora.core.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.random.Random

class BackupCryptoTest {
    private fun roundTrip(size: Int) {
        val data = Random(size).nextBytes(size)
        val key = BackupCrypto.newKey("correct horse".toCharArray(), iterations = 1000)
        val enc = ByteArrayOutputStream().also { BackupCrypto.encrypt(key, ByteArrayInputStream(data), it) }.toByteArray()
        val inp = BufferedInputStream(ByteArrayInputStream(enc))
        val (salt, it) = BackupCrypto.header(inp)
        val k = com.lifora.core.security.vault.VaultCrypto.deriveKey("correct horse".toCharArray(), salt, it)
        val out = ByteArrayOutputStream().also { BackupCrypto.decrypt(k, inp, it) }.toByteArray()
        assertArrayEquals(data, out)
    }

    @Test fun empty() = roundTrip(0)
    @Test fun small() = roundTrip(1234)
    @Test fun exactChunk() = roundTrip(BackupCrypto.CHUNK)
    @Test fun severalChunks() = roundTrip(BackupCrypto.CHUNK * 2 + 77)

    private fun fails(block: () -> Unit) {
        try { block() } catch (e: BackupCrypto.WrongPasswordException) { return }
        throw AssertionError("expected failure")
    }

    @Test
    fun wrongPasswordAndCutFileFail() {
        val data = Random(1).nextBytes(BackupCrypto.CHUNK + 10)
        val key = BackupCrypto.newKey("pw-one".toCharArray(), iterations = 1000)
        val enc = ByteArrayOutputStream().also { BackupCrypto.encrypt(key, ByteArrayInputStream(data), it) }.toByteArray()
        fun open(bytes: ByteArray, pw: String) {
            val inp = BufferedInputStream(ByteArrayInputStream(bytes))
            val (salt, it) = BackupCrypto.header(inp)
            BackupCrypto.decrypt(com.lifora.core.security.vault.VaultCrypto.deriveKey(pw.toCharArray(), salt, it), inp, ByteArrayOutputStream())
        }
        fails { open(enc, "pw-two") }
        // Drop the last chunk: the first one is not marked "last", so it must fail.
        val firstChunkEnd = 4 + 1 + 4 + 16 + 8 + 4 + BackupCrypto.CHUNK + 16
        fails { open(enc.copyOf(firstChunkEnd), "pw-one") }
        assertEquals(Unit, open(enc, "pw-one"))
    }
}
