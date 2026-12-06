package com.lifora.core.data

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lifora.core.data.notify.NotificationCenter
import com.lifora.core.data.notify.NotifyPrefs
import com.lifora.core.data.notify.NotifyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class NotificationCenterTest {
    private val c: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun quietHoursAcrossMidnight() {
        val p = NotifyPrefs(quiet = true, quietFrom = LocalTime.of(22, 30), quietTo = LocalTime.of(7, 0))
        assertTrue(p.inQuiet(LocalTime.of(23, 0)))
        assertTrue(p.inQuiet(LocalTime.of(6, 59)))
        assertFalse(p.inQuiet(LocalTime.of(7, 0)))
        assertFalse(p.inQuiet(LocalTime.of(12, 0)))
        assertFalse(p.copy(quiet = false).inQuiet(LocalTime.of(23, 0)))
    }

    @Test
    fun masterAndPerTypeSwitchesStopPosting() {
        org.robolectric.Shadows.shadowOf(c as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        NotificationCenter.ensureChannels(c)
        val nm = c.getSystemService(NotificationManager::class.java)
        NotifyType.entries.forEach { assertNotNull("channel ${it.channel}", nm.getNotificationChannel(it.channel)) }

        NotificationCenter.setEnabled(c, NotifyType.BUDGETS, false)
        assertFalse(NotificationCenter.prefs(c).enabled(NotifyType.BUDGETS))
        assertFalse(NotificationCenter.post(c, NotifyType.BUDGETS, 1, NotificationCenter.builder(c, NotifyType.BUDGETS).setContentTitle("x")))
        assertTrue(NotificationCenter.post(c, NotifyType.TASKS, 2, NotificationCenter.builder(c, NotifyType.TASKS).setContentTitle("y")))

        NotificationCenter.setMaster(c, false)
        assertFalse(NotificationCenter.post(c, NotifyType.TASKS, 3, NotificationCenter.builder(c, NotifyType.TASKS).setContentTitle("z")))
        NotificationCenter.setMaster(c, true)

        NotificationCenter.setBriefingAt(c, LocalTime.of(6, 15))
        assertEquals(LocalTime.of(6, 15), NotificationCenter.prefs(c).briefingAt)
    }

    @Test
    fun alarmStylesAndSounds() {
        val c: Context = ApplicationProvider.getApplicationContext()
        assertEquals(com.lifora.core.model.records.AlertStyle.ALARM, NotificationCenter.defaultAlert(c, NotifyType.TASKS))
        assertEquals(com.lifora.core.model.records.AlertStyle.SOUND, NotificationCenter.defaultAlert(c, NotifyType.HABITS))
        NotificationCenter.setDefaultAlert(c, NotifyType.TASKS, com.lifora.core.model.records.AlertStyle.SOUND)
        assertEquals(com.lifora.core.model.records.AlertStyle.SOUND, com.lifora.core.data.reminders.ReminderScheduler.styleOf(c, "task:1", ""))
        assertEquals(com.lifora.core.model.records.AlertStyle.SILENT, com.lifora.core.data.reminders.ReminderScheduler.styleOf(c, "task:1", "SILENT"))
        assertEquals("MEDICINE", com.lifora.core.data.reminders.ReminderScheduler.soundKind("snooze:med:a:b"))
        assertEquals("CALL", com.lifora.core.data.reminders.ReminderScheduler.soundKind("call:9"))
        NotificationCenter.setSound(c, "AZAN", "file:///x")
        assertEquals("file:///x", NotificationCenter.sound(c, "AZAN"))
    }
}
