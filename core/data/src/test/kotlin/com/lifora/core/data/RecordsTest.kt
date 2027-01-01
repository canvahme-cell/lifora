package com.lifora.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lifora.core.data.finance.FinanceRepository
import com.lifora.core.data.finance.TransactionRepository
import com.lifora.core.data.records.LinkRepository
import com.lifora.core.data.records.PriceBookRepository
import com.lifora.core.data.records.PurchaseInput
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.data.records.SearchIndexer
import com.lifora.core.data.records.SearchRepository
import com.lifora.core.data.settings.SettingsRepository
import com.lifora.core.database.LiforaDatabase
import com.lifora.core.model.records.EntityTypes
import com.lifora.core.model.records.LinkRef
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.records.Repeat
import com.lifora.core.model.records.TaskData
import com.lifora.core.model.records.TaskStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.Clock

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class RecordsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db = Room.inMemoryDatabaseBuilder(context, LiforaDatabase::class.java).allowMainThreadQueries().build()
    private val clock = Clock.systemUTC()
    private val indexer = SearchIndexer(db.searchDao())
    private val records = RecordRepository(db, db.recordDao(), indexer, clock)
    private val search = SearchRepository(db.searchDao(), indexer, records, db.recordDao(), db.financeDao(), db.txnDao(), db.dueDao(), db.inboxDao())
    private val provider = javax.inject.Provider { search }
    private val finance = FinanceRepository(db.financeDao(), SettingsRepository(context), clock, provider)
    private val txns = TransactionRepository(db, db.txnDao(), db.dueDao(), context, clock, provider)
    private val links = LinkRepository(db.linkDao(), clock)

    @After
    fun close() = db.close()

    @Test
    fun versionsAreKeptAndRestorable() = runBlocking {
        val id = records.save(Record("", RecordKind.NOTE, title = "প্রথম", body = "v1"))
        records.save(records.get(id)!!.copy(body = "v2"))
        records.save(records.get(id)!!.copy(body = "v3"))
        val versions = records.observeVersions(id).first()
        assertEquals(listOf("v2", "v1"), versions.map { it.body })
        records.restoreVersion(versions.last())
        assertEquals("v1", records.get(id)!!.body)
    }

    @Test
    fun repeatingTaskCreatesNextOccurrence() = runBlocking {
        val due = 1_000_000_000_000L
        val id = records.save(Record("", RecordKind.TASK, title = "বিদ্যুৎ বিল", dueAt = due, status = TaskStatus.TODO.name).withData(TaskData.serializer(), TaskData(Repeat.MONTHLY)))
        records.setTaskDone(id, true)
        val tasks = records.observeKind(RecordKind.TASK).first()
        assertEquals(2, tasks.size)
        val next = tasks.single { it.id != id }
        assertEquals(TaskStatus.TODO.name, next.status)
        assertTrue(next.dueAt!! > due + 27L * 86_400_000)
    }

    @Test
    fun searchFindsBanglaAndEnglishAcrossSections() = runBlocking {
        records.save(Record("", RecordKind.HEALTH, title = "জ্বর", body = "নাপা খেয়েছিলাম", tags = listOf("পরিবার")))
        records.save(Record("", RecordKind.NOTE, title = "Shop idea", body = "Sell bedsheets online"))
        val gone = records.save(Record("", RecordKind.NOTE, title = "নাপা পুরনো"))
        records.moveToTrash(gone)
        assertEquals(1, search.search("নাপা").size)
        assertEquals(1, search.search("#পরিবার").size)
        assertEquals("Shop idea", search.search("online BEDSHEETS").single().title)
        assertTrue(search.search("nothing-like-this").isEmpty())
        // By meaning: "ডাক্তার" finds a note that only says "hospital"; exact hits stay first.
        records.save(Record("", RecordKind.NOTE, title = "City hospital visit"))
        records.save(Record("", RecordKind.NOTE, title = "ডাক্তার দেখানো"))
        val byMeaning = search.search("ডাক্তার")
        assertEquals(2, byMeaning.size)
        assertEquals("ডাক্তার দেখানো", byMeaning.first().title)
    }

    @Test
    fun purchaseRecordsPriceAndExpenseTogether() = runBlocking {
        finance.ensureSeeded()
        val cash = finance.catalog.first().accounts.first().account.id
        val product = records.save(Record("", RecordKind.PRODUCT, title = "Spa water 500 ml"))
        val shop = records.save(Record("", RecordKind.PLACE, title = "New Market"))
        val priceId = PriceBookRepository(records, txns, links).recordPrice(
            PurchaseInput(product, shop, 20_00, "BDT", "500", "ML", 1, purchased = true, accountId = cash, businessUnitId = null, categoryId = null, note = ""),
        )
        val price = records.get(priceId)!!
        assertEquals(product, price.parentId)
        assertTrue(price.data.contains("\"unitPriceMinor\":4000")) // ৳40 per litre
        val linked = links.linked(LinkRef(EntityTypes.RECORD, priceId))
        assertEquals(EntityTypes.TXN, linked.single().type)
        assertEquals(-20_00L, finance.catalog.first().accounts.first().balanceMinor)
        assertEquals(1, search.search("spa water").count { it.entityType == EntityTypes.RECORD && it.kind == "PRODUCT" })
    }

    @Test
    fun remindersForTimedTasksMedicinesAndHabits() = runBlocking {
        val habits = com.lifora.core.data.records.HabitRepository(db.habitDao(), clock)
        val scheduler = com.lifora.core.data.reminders.ReminderScheduler(context, records, habits, com.lifora.core.data.reminders.PrayerSettings(context))
        val now = clock.millis()
        val inTwoHours = now + 2 * 3_600_000L
        records.save(
            com.lifora.core.model.records.Record(
                id = "", kind = RecordKind.TASK, title = "Call bank", dueAt = inTwoHours,
                data = com.lifora.core.model.records.RecordJson.encodeToString(com.lifora.core.model.records.TaskData.serializer(), com.lifora.core.model.records.TaskData(remindAtTime = true)),
            ),
        )
        records.save(com.lifora.core.model.records.Record(id = "", kind = RecordKind.TASK, title = "No time", dueAt = inTwoHours))
        records.save(
            com.lifora.core.model.records.Record(
                id = "", kind = RecordKind.HEALTH, title = "Fever",
                data = com.lifora.core.model.records.RecordJson.encodeToString(
                    com.lifora.core.model.records.HealthData.serializer(),
                    com.lifora.core.model.records.HealthData(medicines = listOf(com.lifora.core.model.records.Medicine("Napa", "1 tab", times = listOf("08:00", "20:00"), remind = true))),
                ),
            ),
        )
        val habitId = records.save(
            com.lifora.core.model.records.Record(
                id = "", kind = RecordKind.HABIT, title = "Walk",
                data = com.lifora.core.model.records.RecordJson.encodeToString(com.lifora.core.model.records.HabitData.serializer(), com.lifora.core.model.records.HabitData(remindTime = "07:00")),
            ),
        )
        val plan = scheduler.plan(now, java.time.ZoneOffset.UTC)
        assertTrue(plan.any { it.title.contains("Call bank") })
        assertTrue(plan.none { it.title.contains("No time") })
        assertTrue(plan.count { it.title.contains("Napa") } >= 2)
        assertTrue(plan.any { it.title.contains("Walk") })
        assertTrue(plan.all { it.at > now })
        // Medicines keep reminding by default; a task only when marked important.
        assertTrue(plan.filter { it.title.contains("Napa") }.all { it.insist })
        assertTrue(plan.filter { it.title.contains("Call bank") }.none { it.insist })

        // The repeat cycle: started, shown again, stopped by Done.
        org.robolectric.Shadows.shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        scheduler.startInsist("med:x", "Napa", "1 tab")
        assertTrue(scheduler.nag("med:x"))
        scheduler.stopInsist("med:x")
        assertTrue(!scheduler.nag("med:x"))

        // A habit already done that day gets no reminder for that day.
        plan.filter { it.title.contains("Walk") }.forEach { r ->
            habits.toggle(habitId, java.time.Instant.ofEpochMilli(r.at).atZone(java.time.ZoneOffset.UTC).toLocalDate().toEpochDay())
        }
        assertTrue(scheduler.plan(now, java.time.ZoneOffset.UTC).none { it.title.contains("Walk") })
    }

    private fun scheduler() = com.lifora.core.data.reminders.ReminderScheduler(
        context, records, com.lifora.core.data.records.HabitRepository(db.habitDao(), clock), com.lifora.core.data.reminders.PrayerSettings(context),
    )

    @Test
    fun aRepeatingTaskIsFinishedForGood() = runBlocking {
        val s = scheduler()
        val id = records.save(Record("", RecordKind.TASK, title = "Rent", dueAt = clock.millis() + 3_600_000).withData(TaskData.serializer(), TaskData(Repeat.MONTHLY, remindAtTime = true, insist = true)))
        assertEquals(com.lifora.core.data.reminders.ReminderScheduler.Ending.REPEATING_TASK, s.ending("snooze:task:$id"))
        s.startInsist("task:$id", "Rent", "")
        s.finish("snooze:task:$id")
        val only = records.observeKind(RecordKind.TASK).first().single()
        assertTrue(only.doneAt != null && only.status == TaskStatus.DONE.name)
        assertEquals(Repeat.NONE, only.typed<TaskData>().repeat)
        assertTrue("no more repeats", !s.nag("task:$id"))
        assertEquals(null, s.ending("task:$id"))
        // A plain task is done by "Done"; there is nothing more to end.
        val plain = records.save(Record("", RecordKind.TASK, title = "Once", dueAt = clock.millis()))
        assertEquals(null, s.ending("task:$plain"))
    }

    @Test
    fun aMedicineIsFinishedAloneAndKept() = runBlocking {
        val s = scheduler()
        fun m(n: String) = com.lifora.core.model.records.Medicine(n, times = listOf("08:00"), remind = true)
        val id = records.save(Record("", RecordKind.HEALTH, title = "Fever").withData(com.lifora.core.model.records.HealthData.serializer(), com.lifora.core.model.records.HealthData(medicines = listOf(m("Napa"), m("Napa Extra")))))
        assertEquals(com.lifora.core.data.reminders.ReminderScheduler.Ending.MEDICINE, s.ending("med:$id:Napa Extra:08:00:5"))
        s.finish("med:$id:Napa Extra:08:00:5")
        val left = records.get(id)!!.typed<com.lifora.core.model.records.HealthData>().medicines
        assertEquals(listOf("Napa" to true, "Napa Extra" to false), left.map { it.name to it.remind })
        assertEquals(null, s.ending("med:$id:Napa Extra:08:00:5"))
    }

    @Test
    fun whatIsDoneOrDeletedInLiforaIsSilentAtOnce() = runBlocking {
        val s = scheduler()
        fun task(t: String) = runBlocking { records.save(Record("", RecordKind.TASK, title = t, dueAt = clock.millis()).withData(TaskData.serializer(), TaskData(remindAtTime = true, insist = true))) }
        val open = task("Open"); val done = task("Done"); val gone = task("Gone"); val later = task("Later")
        listOf(open, done, gone).forEach { s.startInsist("task:$it", "t", "") }
        s.snooze("task:$later", "t", "", 10)
        com.lifora.core.data.reminders.RingingStore.ring(context, 9, "task:$done", "t", "", "", clock.millis(), 60_000)
        fun alarms() = org.robolectric.Shadows.shadowOf(context.getSystemService(android.app.AlarmManager::class.java)).scheduledAlarms
            .mapNotNull { org.robolectric.Shadows.shadowOf(it.operation).savedIntent.getStringExtra("key") }
        assertTrue("snooze:task:$later" in alarms())
        records.setTaskDone(done, true); records.setTaskDone(later, true)
        var replanned = 0
        records.onTimedChange = { replanned++ }
        records.moveToTrash(gone)
        assertEquals("deleting plans again", 1, replanned)
        s.settle()
        assertTrue("snooze:task:$later" !in alarms())
        assertTrue(com.lifora.core.data.reminders.RingingStore.all(context).none { it.id == 9 })
        assertEquals(listOf(true, false, false), listOf(open, done, gone).map { s.nag("task:$it") })
    }
}
