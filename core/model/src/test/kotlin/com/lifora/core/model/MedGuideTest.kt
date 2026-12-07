package com.lifora.core.model

import com.lifora.core.model.records.MedGuide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MedGuideTest {
    @Test
    fun namesMatchGenericOrBrandAsWholeWords() {
        val para = MedGuide.medicines.first { it.id == "paracetamol" }
        assertTrue(para.matches("Napa 500"))
        assertTrue(para.matches("paracetamol"))
        assertFalse(para.matches("Aceclofenac"))
        assertTrue(MedGuide.medicines.first { it.id == "omeprazole" }.matches("Seclo 20mg"))
        assertEquals(setOf("paracetamol", "metformin"), MedGuide.forNames(listOf("Napa", "Comet 500")).map { it.id }.toSet())
        assertEquals(MedGuide.medicines.size, MedGuide.medicines.map { it.id }.toSet().size)
        assertTrue(MedGuide.medicines.all { it.group in MedGuide.groups && it.useBn.isNotBlank() && it.cautionEn.isNotBlank() })
    }

    @Test
    fun interactionsNeedBothSides() {
        val ids = MedGuide.forNames(listOf("Ciprocin 500", "Calbo-D")).map { it.id }.toSet()
        assertEquals(1, MedGuide.interactionsFor(ids).size)
        assertTrue(MedGuide.interactionsFor(setOf("ciprofloxacin")).isEmpty())
        assertTrue(MedGuide.interactions.all { (it.a + it.b).all { id -> MedGuide.medicines.any { m -> m.id == id } } })
    }
}
