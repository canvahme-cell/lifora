package com.lifora.core.model

import com.lifora.core.model.smart.Diary
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class DiaryTest {
    private val today = LocalDate.of(2026, 12, 6)

    @Test
    fun splitsSeveralThingsButNotAList() {
        assertEquals(2, Diary.split("আজ ৫০০ টাকা বাজার, কাল ১০টায় ডাক্তার", today).size)
        assertEquals(1, Diary.split("চাল, ডাল আর তেল আনতে হবে", today).size)
        assertEquals(1, Diary.split("শুধু একটা নোট", today).size)
    }
}
