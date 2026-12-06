package com.lifora.core.sync

import com.lifora.core.sync.family.FamilyCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FamilyCryptoTest {
    @Test
    fun sealsOpensAndInvitesRoundTrip() {
        val secret = FamilyCrypto.newSecret()
        val key = FamilyCrypto.key(secret)
        val sealed = FamilyCrypto.seal(key, "বাজার ৫০০")
        assertEquals("বাজার ৫০০", FamilyCrypto.open(key, sealed))
        assertNull(FamilyCrypto.open(FamilyCrypto.key(FamilyCrypto.newSecret()), sealed))
        assertNotEquals(FamilyCrypto.joinToken(secret), java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(key))
        val id = java.util.UUID.randomUUID().toString()
        val inv = FamilyCrypto.parseInvite(FamilyCrypto.invite(id, secret, "সংসার"))!!
        assertEquals(id, inv.bookId)
        assertEquals("সংসার", inv.name)
        assertEquals(secret.toList(), inv.secret.toList())
        assertNull(FamilyCrypto.parseInvite("hello"))
    }
}
