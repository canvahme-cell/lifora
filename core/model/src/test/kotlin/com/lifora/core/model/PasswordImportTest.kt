package com.lifora.core.model

import com.lifora.core.model.secrets.PasswordImport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PasswordImportTest {
    @Test
    fun readsGooglePasswordManagerExport() {
        val csv = "﻿name,url,username,password,note\r\n" +
            "github.com,https://github.com/login,canvahme,\"p,a\"\"ss\",\"two\nlines\"\r\n" +
            "bKash,android://AbC123==@com.bKash.customerapp/,01712345678,1234,\r\n" +
            ",,,,\r\n"
        val e = PasswordImport.entries(csv)!!
        assertEquals(2, e.size)
        assertEquals("p,a\"ss", e[0].password)
        assertEquals("two\nlines", e[0].note)
        assertEquals("androidapp://com.bKash.customerapp", PasswordImport.normalizeUrl(e[1].url))
        assertEquals("bKash", PasswordImport.title(e[1]))
        assertEquals("example.com", PasswordImport.title(PasswordImport.Entry("", "https://www.example.com/x", "u", "p", "")))
    }

    @Test
    fun otherManagersAndNonPasswordFiles() {
        val bitwarden = "folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp\n,,login,Gmail,,,,https://mail.google.com,me@gmail.com,secret,\n"
        val e = PasswordImport.entries(bitwarden)!!.single()
        assertEquals("Gmail", e.title)
        assertEquals("secret", e.password)
        assertNull(PasswordImport.entries("date,amount\n2026-01-01,5\n"))
    }
}
