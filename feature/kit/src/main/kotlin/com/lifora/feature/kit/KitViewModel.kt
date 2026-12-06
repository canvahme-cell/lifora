package com.lifora.feature.kit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lifora.core.ai.AssistantRepository
import com.lifora.core.ai.AiTask
import com.lifora.core.data.records.RecordRepository
import com.lifora.core.model.records.AlertStyle
import com.lifora.core.model.records.FoodData
import com.lifora.core.model.records.KitTool
import com.lifora.core.model.records.Record
import com.lifora.core.model.records.RecordKind
import com.lifora.core.model.records.Repeat
import com.lifora.core.model.records.TaskData
import com.lifora.core.model.records.TaskStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

@HiltViewModel
class KitViewModel @Inject constructor(
    private val records: RecordRepository,
    private val assistant: AssistantRepository,
) : ViewModel() {
    val all: StateFlow<List<Record>> = records.observeKind(RecordKind.KIT).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun of(tool: KitTool): List<Record> = all.value.filter { it.status == tool.name }

    inline fun <reified T> data(r: Record, default: T): T = runCatching { r.typed<T>() }.getOrDefault(default)

    suspend fun saveNow(r: Record): String = records.save(r)

    fun save(r: Record) = viewModelScope.launch { records.save(r) }

    fun <T> save(r: Record, serializer: KSerializer<T>, d: T) = viewModelScope.launch { records.save(r.withData(serializer, d)) }

    fun delete(r: Record) = viewModelScope.launch { records.moveToTrash(r.id) }

    fun deleteTask(id: String) = viewModelScope.launch { if (id.isNotEmpty()) records.moveToTrash(id) }

    /** A reminder task that rings (as an alarm) at 10:00 on [day], repeating if asked. Returns its id. */
    suspend fun reminder(title: String, day: LocalDate, repeat: Repeat = Repeat.NONE, existing: String = ""): String {
        val at = day.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val base = existing.takeIf { it.isNotEmpty() }?.let { records.get(it) } ?: Record("", RecordKind.TASK, status = TaskStatus.TODO.name)
        return records.save(base.copy(title = title, dueAt = at, status = TaskStatus.TODO.name, doneAt = null)
            .withData(TaskData.serializer(), TaskData(repeat = repeat, remindAtTime = true, alert = AlertStyle.ALARM)))
    }

    /** A reminder task at an exact time (as an alarm); null when that time has passed. */
    suspend fun reminderAt(title: String, at: java.time.LocalDateTime): String? {
        val ms = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (ms <= System.currentTimeMillis()) return null
        return records.save(Record("", RecordKind.TASK, title = title, dueAt = ms, status = TaskStatus.TODO.name)
            .withData(TaskData.serializer(), TaskData(remindAtTime = true, alert = AlertStyle.ALARM)))
    }

    /** Asks the vision AI what food is in the photo and roughly how many calories. Null when no AI is set up. */
    suspend fun foodFromPhoto(jpeg: ByteArray): FoodData? = runCatching {
        val system = """
            You estimate the food in a photo for a personal food log in Bangladesh. List each food you can see, one per line,
            as: name (portion) | kcal. Use common Bangladeshi names in Bangla where they fit (ভাত, ডাল, মাছ, রুটি...).
            Give a reasonable estimate for the portion shown. No other text. If there is no food, reply: NONE
        """.trimIndent()
        val reply = assistant.vision(system, "What food is this and about how many calories?", jpeg)
        if (reply.contains("NONE")) FoodData() else FoodData(FoodData.parse(reply), byAi = true)
    }.getOrNull()

    fun ready(tool: KitTool) = all.value.any { it.status == tool.name }

    companion object {
        fun new(tool: KitTool, title: String = "") = Record("", RecordKind.KIT, status = tool.name, title = title)
    }
}
