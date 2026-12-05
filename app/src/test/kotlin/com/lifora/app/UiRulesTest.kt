package com.lifora.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Guards docs/UI_GUIDELINES.md: icon-only actions must always have a name and a long-press tooltip. */
class UiRulesTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }

    private fun sources() = listOf("app", "core", "feature").flatMap { d ->
        File(root, d).walkTopDown().filter { it.isFile && it.extension == "kt" && "/src/main/" in it.path && "/build/" !in it.path }.toList()
    }

    @Test
    fun iconButtonsGoThroughActionIcon() {
        val bad = sources().filter { it.name != "Actions.kt" }.flatMap { f ->
            val lines = f.readLines()
            lines.mapIndexedNotNull { i, l ->
                val raw = Regex("""(^|[^A-Za-z.])IconButton\(""").containsMatchIn(l)
                val wrapped = (maxOf(0, i - 3)..i).any { "WithTooltip(" in lines[it] }
                if (raw && !wrapped) "${f.relativeTo(root)}:${i + 1}" else null
            }
        }
        assertTrue("Use ActionIcon (named, with tooltip) instead of IconButton: $bad", bad.isEmpty())
    }

    @Test
    fun actionIconsAreNamed() {
        val bad = sources().flatMap { f ->
            f.readLines().mapIndexedNotNull { i, l -> if (Regex("""ActionIcon\([^,]+,\s*(null|"")\s*,""").containsMatchIn(l)) "${f.relativeTo(root)}:${i + 1}" else null }
        }
        assertTrue("ActionIcon needs a description: $bad", bad.isEmpty())
    }
}
