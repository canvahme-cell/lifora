package com.lifora.core.data

import com.lifora.core.data.secrets.KeystoreReader
import com.lifora.core.data.secrets.PasswordHealth
import com.lifora.core.data.secrets.SigningSnippets
import com.lifora.core.data.secrets.VaultChip
import com.lifora.core.data.secrets.VaultFilter
import com.lifora.core.data.secrets.VaultSort
import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.secrets.FileRef
import com.lifora.core.model.secrets.SecretField
import com.lifora.core.model.secrets.SecretItem
import com.lifora.core.model.secrets.SecretSection
import com.lifora.core.model.secrets.SecretTemplate
import com.lifora.core.model.secrets.SectionTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultToolsTest {
    private val now = 2_000_000_000_000L
    private val day = 86_400_000L
    private fun pw(id: String, v: String) = SecretField(id, labelKey = "password", type = FieldType.PASSWORD, value = v)

    private val gmail = SecretItem("g", template = SecretTemplate.LOGIN.name, title = "Gmail", fields = listOf(pw("1", "Sunflower#2026!xyz")), favorite = true, updatedAt = now - 10 * day)
    private val fb = SecretItem("f", template = SecretTemplate.LOGIN.name, title = "Facebook", fields = listOf(pw("1", "Sunflower#2026!xyz")), updatedAt = now - 400 * day)
    private val wifi = SecretItem("w", template = SecretTemplate.WIFI.name, title = "Home Wi-Fi", fields = listOf(pw("1", "abc123")), updatedAt = now)
    private val app = SecretItem(
        "a", template = SecretTemplate.APP_PROJECT.name, title = "Lifora app", updatedAt = now,
        sections = listOf(
            SecretSection(
                "s1", "Upload key", SectionTemplate.UPLOAD_KEY.name,
                listOf(
                    SecretField("k", labelKey = "keystore_password", type = FieldType.PASSWORD, value = "Kx9!pQ2#vL8m"),
                    SecretField("d", labelKey = "not_after", type = FieldType.DATE, value = (now + 20 * day).toString()),
                    SecretField("file", labelKey = "keystore_file", type = FieldType.FILE, value = FileRef("x", "upload.p12", 2632, "ab").encode()),
                ),
            ),
        ),
    )
    private val all = listOf(gmail, fb, wifi, app)

    @Test fun chipsCombineWithAnd() {
        assertEquals(listOf("g", "f"), VaultFilter.items(all, "", setOf(VaultChip.REUSED), now).map { it.id }.sortedDescending())
        assertEquals(listOf("g"), VaultFilter.items(all, "", setOf(VaultChip.REUSED, VaultChip.FAVORITE), now).map { it.id })
        assertEquals(listOf("w"), VaultFilter.items(all, "", setOf(VaultChip.WEAK), now).map { it.id })
        assertEquals(listOf("f"), VaultFilter.items(all, "", setOf(VaultChip.OLD), now).map { it.id })
        assertEquals(listOf("a"), VaultFilter.items(all, "", setOf(VaultChip.SIGNING, VaultChip.EXPIRING), now).map { it.id })
        assertEquals(listOf("w"), VaultFilter.items(all, "", setOf(VaultChip.WIFI), now).map { it.id })
    }

    @Test fun searchFindsSectionsAndFileNamesButNeverSecretValues() {
        assertEquals(listOf("a"), VaultFilter.items(all, "upload", emptySet(), now).map { it.id })
        assertEquals(listOf("a"), VaultFilter.items(all, "upload.p12", emptySet(), now).map { it.id })
        assertTrue(VaultFilter.items(all, "sunflower", emptySet(), now).isEmpty())
    }

    @Test fun fieldsViewListsEachSecretField() {
        val rows = VaultFilter.fields(all, "", setOf(VaultChip.PASSWORD), now)
        assertEquals(4, rows.size)
        assertEquals("Upload key", rows.first { it.item.id == "a" }.section?.title)
        assertEquals(1, VaultFilter.fields(all, "", setOf(VaultChip.PASSWORD, VaultChip.WEAK), now).size)
        assertEquals(1, VaultFilter.fields(all, "", setOf(VaultChip.EXPIRING), now).size)
    }

    @Test fun sortsByNameChangedAndUsed() {
        assertEquals("g", VaultFilter.items(all, "", emptySet(), now).first().id)
        assertEquals("f", VaultFilter.items(all, "", emptySet(), now, sort = VaultSort.CHANGED).last().id)
        assertEquals("w", VaultFilter.items(all, "", emptySet(), now, recent = mapOf("w" to now), sort = VaultSort.USED).first().id)
    }

    @Test fun healthReport() {
        val r = PasswordHealth.report(all, now)
        assertEquals(1, r.weak)
        assertEquals(2, r.reused)
        assertEquals(1, r.expiring)
        assertFalse(PasswordHealth.weak("Kx9!pQ2#vL8m"))
    }

    @Test fun sectionsSurviveJsonAndOldJsonStillReads() {
        val back = SecretItem.decode(app.encode())
        assertEquals(app.sections, back.sections)
        val old = SecretItem.decode("""{"id":"o","title":"Old","fields":[{"id":"1","type":"PASSWORD","value":"x"}],"someFutureField":1}""")
        assertTrue(old.sections.isEmpty())
        assertEquals("Old", old.title)
    }

    @Test fun readsAPkcs12Keystore() {
        val bytes = javaClass.classLoader!!.getResourceAsStream("test-upload.p12")!!.readBytes()
        val r = KeystoreReader.read(bytes, "testpass123".toCharArray())
        assertTrue(r is KeystoreReader.Result.Keys)
        val key = (r as KeystoreReader.Result.Keys).keys.single()
        assertEquals("upload", key.alias)
        assertEquals(95, key.sha256.length)
        assertTrue(key.owner.contains("Lifora Test"))
        assertTrue(key.notAfter > now)
        assertEquals(KeystoreReader.Result.WrongPassword, KeystoreReader.read(bytes, "nope".toCharArray()))
        assertEquals(KeystoreReader.Result.Jks, KeystoreReader.read(byteArrayOf(0xFE.toByte(), 0xED.toByte(), 0xFE.toByte(), 0xED.toByte(), 0, 0), "x".toCharArray()))
    }

    @Test fun snippets() {
        assertTrue(SigningSnippets.keystoreProperties("upload.p12", "a", "upload", "b").contains("keyAlias=upload"))
        assertEquals("keytool -importkeystore -srckeystore old.jks -destkeystore old.p12 -deststoretype pkcs12", SigningSnippets.jksToPkcs12("old.jks"))
    }
}
