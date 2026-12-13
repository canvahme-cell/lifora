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
}
