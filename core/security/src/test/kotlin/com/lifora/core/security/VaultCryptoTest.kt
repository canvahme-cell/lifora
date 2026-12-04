package com.lifora.core.security

import com.lifora.core.security.vault.PasswordGenerator
import com.lifora.core.security.vault.PasswordOptions
import com.lifora.core.security.vault.Strength
import com.lifora.core.security.vault.Totp
import com.lifora.core.security.vault.VaultCrypto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultCryptoTest {
    @Test
    fun `wrap and unwrap vault key with password`() {
        val salt = VaultCrypto.randomBytes(16)
        val kek = VaultCrypto.deriveKey("correct horse".toCharArray(), salt, 1_000)
        val vaultKey = VaultCrypto.newVaultKey()
        val wrapped = VaultCrypto.encrypt(kek, vaultKey)
        assertArrayEquals(vaultKey, VaultCrypto.decrypt(VaultCrypto.deriveKey("correct horse".toCharArray(), salt, 1_000), wrapped))
        val wrong = VaultCrypto.deriveKey("wrong".toCharArray(), salt, 1_000)
        assertTrue(runCatching { VaultCrypto.decrypt(wrong, wrapped) }.isFailure)
    }

    @Test
    fun `aad binds data to its record`() {
        val key = VaultCrypto.newVaultKey()
        val ct = VaultCrypto.encrypt(key, "secret".toByteArray(), "item-1".toByteArray())
        assertEquals("secret", String(VaultCrypto.decrypt(key, ct, "item-1".toByteArray())))
        assertTrue(runCatching { VaultCrypto.decrypt(key, ct, "item-2".toByteArray()) }.isFailure)
        val tampered = ct.copyOf().also { it[it.size - 1] = (it.last() + 1).toByte() }
        assertTrue(runCatching { VaultCrypto.decrypt(key, tampered, "item-1".toByteArray()) }.isFailure)
        assertNotEquals(ct.toList(), VaultCrypto.encrypt(key, "secret".toByteArray(), "item-1".toByteArray()).toList())
    }

    @Test
    fun `recovery code format and normalisation`() {
        val code = VaultCrypto.newRecoveryCode()
        assertTrue(Regex("^([A-Z2-9]{5}-){5}[A-Z2-9]{5}$").matches(code))
        assertEquals(code, VaultCrypto.normalizeRecoveryCode(code.lowercase().replace("-", " ")))
    }

    @Test
    fun `totp matches RFC 6238 test vectors`() {
        val secret = "12345678901234567890".toByteArray()
        val p = Totp.Params(secret, digits = 8)
        assertEquals("94287082", Totp.code(p, 59_000))
        assertEquals("07081804", Totp.code(p, 1_111_111_109_000))
        assertEquals("65353130", Totp.code(p, 20_000_000_000_000))
        assertEquals(1, Totp.secondsLeft(p, 59_000))
    }

    @Test
    fun `totp parses base32 and otpauth uris`() {
        val b32 = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ" // "12345678901234567890"
        assertArrayEquals("12345678901234567890".toByteArray(), Totp.base32Decode(b32))
        val p = Totp.parse("otpauth://totp/GitHub:me?secret=$b32&issuer=GitHub&digits=8")!!
        assertEquals(8, p.digits)
        assertEquals("94287082", Totp.code(p, 59_000))
        assertEquals(null, Totp.parse("not base32 !!"))
    }

    @Test
    fun `generator honours options`() {
        repeat(50) {
            val pw = PasswordGenerator.generate(PasswordOptions(length = 16))
            assertEquals(16, pw.length)
            assertTrue(pw.any { it.isUpperCase() } && pw.any { it.isLowerCase() } && pw.any { it.isDigit() } && pw.any { !it.isLetterOrDigit() })
            assertTrue(pw.none { it in "Il1O0o" })
        }
        val digitsOnly = PasswordGenerator.generate(PasswordOptions(length = 6, upper = false, lower = false, symbols = false))
        assertTrue(digitsOnly.all { it.isDigit() })
    }

    @Test
    fun `strength estimate`() {
        assertEquals(Strength.VERY_WEAK, PasswordGenerator.strength("1234"))
        assertTrue(PasswordGenerator.strength("password123") <= Strength.WEAK)
        assertTrue(PasswordGenerator.strength(PasswordGenerator.generate(PasswordOptions(length = 20))) >= Strength.STRONG)
    }
}
