package com.lifora.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class XlsxTest {
    @Test
    fun columns() {
        assertEquals("A", Xlsx.column(0))
        assertEquals("Z", Xlsx.column(25))
        assertEquals("AA", Xlsx.column(26))
        assertEquals("AZ", Xlsx.column(51))
    }

    @Test
    fun writesValidPackage() {
        val out = ByteArrayOutputStream()
        Xlsx.write(out, listOf(Xlsx.Sheet("লেনদেন", listOf(listOf("Date", "Amount", "Note"), listOf("2026-12-05", 1500.5, "চা & <নাস্তা>")))))
        val names = ArrayList<String>()
        var sheet = ""
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                names += e.name
                if (e.name == "xl/worksheets/sheet1.xml") sheet = z.readBytes().toString(Charsets.UTF_8)
            }
        }
        assertTrue(names.containsAll(listOf("[Content_Types].xml", "_rels/.rels", "xl/workbook.xml", "xl/styles.xml", "xl/worksheets/sheet1.xml")))
        assertTrue(sheet.contains("<v>1500.5</v>"))
        assertTrue(sheet.contains("চা &amp; &lt;নাস্তা&gt;"))
        assertTrue(sheet.contains("""<c r="C2" t="inlineStr">"""))
    }
}
