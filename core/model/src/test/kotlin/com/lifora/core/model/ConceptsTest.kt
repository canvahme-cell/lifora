package com.lifora.core.model

import com.lifora.core.model.records.Concepts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConceptsTest {
    @Test
    fun expandsAcrossLanguages() {
        assertTrue("hospital" in Concepts.expand("ডাক্তার"))
        assertTrue("রিকশা" in Concepts.expand("transport"))
        assertTrue("ডাক্তার" in Concepts.expand("doc"))
        assertEquals("ডাক্তার", Concepts.expand("ডাক্তার").first())
        assertEquals(listOf("xyzq"), Concepts.expand("xyzq"))
        assertTrue("doctor" in Concepts.loose("doctors"))
    }
}
