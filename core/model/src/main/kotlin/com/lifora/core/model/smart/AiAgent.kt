package com.lifora.core.model.smart

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate
import java.time.LocalTime

/** Something the AI wants to look up in the app before it answers. The phone does it; every lookup only reads. */
@Serializable
data class AiLook(val tool: String = "", val args: JsonObject = JsonObject(emptyMap()))

@Serializable
data class AiFact(val label: String = "", val value: String = "")

/** An answer as a card: a few figures, and items the phone found, by the short codes it gave them. */
@Serializable
data class AiShow(val title: String = "", val facts: List<AiFact> = emptyList(), val items: List<String> = emptyList(), val next: List<String> = emptyList())

/** A change to something that is already there. The user agrees before the phone makes it. */
@Serializable
data class AiChange(val ref: String = "", val act: String = "", val date: String? = null, val time: String? = null) {
    val kind: Act? get() = Act.entries.firstOrNull { it.name == act.trim().uppercase() }
    val day: LocalDate? get() = date?.let { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }
    val clock: LocalTime? get() = time?.let { runCatching { LocalTime.parse(it.trim().padStart(5, '0')) }.getOrNull() }

    /** [MOVE] to another day or time, [REMIND] also rings then. */
    enum class Act { DONE, REOPEN, MOVE, REMIND }
}

/** A skill the user taught, or that the AI proposes. [replaces] is the code of the one it takes the place of. */
@Serializable
data class AiSkillDraft(
    val name: String = "",
    @SerialName("when") val whenTo: String = "",
    val how: String = "",
    val replaces: String? = null,
) {
    val complete: Boolean get() = name.isNotBlank() && how.isNotBlank()
}
