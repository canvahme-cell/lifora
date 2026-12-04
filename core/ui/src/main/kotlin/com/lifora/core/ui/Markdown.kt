package com.lifora.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

/**
 * Notes are stored as simple Markdown: # headings, **bold**, *italic*, - lists, 1. lists, - [ ] checklists.
 * Plain text that is portable, searchable and easy to diff for version history.
 */
@Composable
fun MarkdownText(text: String, modifier: Modifier = Modifier, onToggleCheck: ((lineIndex: Int) -> Unit)? = null) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        text.lines().forEachIndexed { i, raw ->
            val line = raw.trimEnd()
            when {
                line.startsWith("### ") -> Text(inline(line.drop(4)), style = MaterialTheme.typography.titleMedium)
                line.startsWith("## ") -> Text(inline(line.drop(3)), style = MaterialTheme.typography.titleLarge)
                line.startsWith("# ") -> Text(inline(line.drop(2)), style = MaterialTheme.typography.headlineSmall)
                line.startsWith("- [ ] ") || line.startsWith("- [x] ") || line.startsWith("- [X] ") -> {
                    val done = !line.startsWith("- [ ] ")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (done) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank,
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 8.dp).let { m ->
                                if (onToggleCheck != null) m.clickable { onToggleCheck(i) } else m
                            },
                        )
                        Text(inline(line.drop(6)), style = MaterialTheme.typography.bodyLarge, color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                    }
                }
                line.startsWith("- ") || line.startsWith("* ") -> Row {
                    Text("•  ", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                    Text(inline(line.drop(2)), style = MaterialTheme.typography.bodyLarge)
                }
                Regex("^\\d+\\. ").containsMatchIn(line) -> Row {
                    val n = line.substringBefore(". ")
                    Text("$n.  ", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                    Text(inline(line.substringAfter(". ")), style = MaterialTheme.typography.bodyLarge)
                }
                line.isBlank() -> Text(" ", style = MaterialTheme.typography.bodySmall)
                else -> Text(inline(line), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

private fun inline(s: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < s.length) {
        when {
            s.startsWith("**", i) && s.indexOf("**", i + 2) > 0 -> {
                val end = s.indexOf("**", i + 2)
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(s.substring(i + 2, end)) }
                i = end + 2
            }
            s[i] == '*' && s.indexOf('*', i + 1) > 0 -> {
                val end = s.indexOf('*', i + 1)
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(s.substring(i + 1, end)) }
                i = end + 1
            }
            else -> {
                append(s[i])
                i++
            }
        }
    }
}

/** Toggles the "- [ ]" checkbox on [lineIndex]. */
fun toggleChecklistLine(text: String, lineIndex: Int): String = text.lines().mapIndexed { i, l ->
    when {
        i != lineIndex -> l
        l.startsWith("- [ ] ") -> "- [x] " + l.drop(6)
        l.startsWith("- [x] ") || l.startsWith("- [X] ") -> "- [ ] " + l.drop(6)
        else -> l
    }
}.joinToString("\n")

/** Buttons that insert Markdown at the cursor. */
@Composable
fun MarkdownToolbar(value: TextFieldValue, onChange: (TextFieldValue) -> Unit, modifier: Modifier = Modifier) {
    data class Tool(val icon: ImageVector, val prefix: String, val wrap: Boolean)
    val tools = listOf(
        Tool(Icons.Outlined.Title, "## ", false),
        Tool(Icons.Outlined.FormatBold, "**", true),
        Tool(Icons.Outlined.FormatItalic, "*", true),
        Tool(Icons.AutoMirrored.Outlined.FormatListBulleted, "- ", false),
        Tool(Icons.Outlined.FormatListNumbered, "1. ", false),
        Tool(Icons.Outlined.CheckBox, "- [ ] ", false),
    )
    LazyRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(tools) { t ->
            FilledTonalIconButton(onClick = {
                val text = value.text
                val sel = value.selection
                if (t.wrap) {
                    val inner = text.substring(sel.min, sel.max)
                    val newText = text.replaceRange(sel.min, sel.max, t.prefix + inner + t.prefix)
                    onChange(TextFieldValue(newText, TextRange(sel.min + t.prefix.length, sel.min + t.prefix.length + inner.length)))
                } else {
                    val lineStart = text.lastIndexOf('\n', (sel.min - 1).coerceAtLeast(0)).let { if (it < 0 || sel.min == 0) 0 else it + 1 }
                    val newText = text.substring(0, lineStart) + t.prefix + text.substring(lineStart)
                    onChange(TextFieldValue(newText, TextRange(sel.min + t.prefix.length)))
                }
            }) { Icon(t.icon, null) }
        }
    }
}
