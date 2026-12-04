package com.lifora.core.model

import com.lifora.core.model.secrets.FieldType
import com.lifora.core.model.secrets.SecretField
import com.lifora.core.model.secrets.SecretItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretItemTest {
    private val item = SecretItem(
        id = "1",
        template = "GITHUB",
        title = "GitHub canvahme",
        fields = listOf(
            SecretField("a", "username", type = FieldType.USERNAME, value = "canvahme-cell"),
            SecretField("b", "password", type = FieldType.PASSWORD, value = "hunter2-very-secret"),
        ),
        tags = listOf("dev"),
        links = listOf("2"),
    )

    @Test
    fun `round trips through json`() {
        assertEquals(item, SecretItem.decode(item.encode()))
    }

    @Test
    fun `search text never contains secret values`() {
        val text = item.searchText()
        assertTrue(text.contains("canvahme-cell"))
        assertTrue(text.contains("dev"))
        assertFalse(text.contains("hunter2"))
    }

    @Test
    fun `subtitle shows a non secret field`() {
        assertEquals("canvahme-cell", item.subtitle())
    }
}
