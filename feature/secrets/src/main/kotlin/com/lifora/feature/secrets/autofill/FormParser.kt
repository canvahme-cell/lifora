package com.lifora.feature.secrets.autofill

import android.app.assist.AssistStructure
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId

/** The login fields found on a screen, and what was typed into them (for saving). */
data class ParsedForm(
    val usernameIds: List<AutofillId>,
    val passwordIds: List<AutofillId>,
    val packageName: String?,
    val webDomain: String?,
    val usernameValue: String?,
    val passwordValue: String?,
) {
    val allIds: List<AutofillId> get() = usernameIds + passwordIds
    val isEmpty: Boolean get() = usernameIds.isEmpty() && passwordIds.isEmpty()
}

/** Reads an app's or browser page's view tree and finds username / email and password fields. */
object FormParser {
    private val USER_WORDS = listOf("user", "email", "e-mail", "mail", "login", "account", "phone", "mobile", "username", "ইমেইল", "ফোন")
    private val PASS_WORDS = listOf("pass", "pwd", "pin", "পাসওয়ার্ড")

    private data class Field(val id: AutofillId, val kind: Int, val value: String?)

    fun parse(structure: AssistStructure): ParsedForm {
        val fields = ArrayList<Field>()
        val textFields = ArrayList<Field>()
        var domain: String? = null
        val web: (AssistStructure.ViewNode) -> String? = { it.webDomain }
        for (i in 0 until structure.windowNodeCount) {
            val root: AssistStructure.ViewNode? = structure.getWindowNodeAt(i)?.rootViewNode
            walk(root) { node ->
                if (domain == null) web(node)?.takeIf { it.isNotBlank() }?.let { domain = it }
                val id: AutofillId = node.autofillId ?: return@walk
                if (node.autofillType != View.AUTOFILL_TYPE_TEXT) return@walk
                val value = runCatching { node.autofillValue?.takeIf { it.isText }?.textValue?.toString() }.getOrNull()
                val kind = classify(node)
                if (kind != 0) fields += Field(id, kind, value)
                else if ((node.className as String?)?.contains("EditText") == true || (node.htmlInfo?.tag as String?) == "input") textFields += Field(id, 0, value)
            }
        }
        var users = fields.filter { it.kind == USER }
        val passes = fields.filter { it.kind == PASS }
        // A password with no labelled username: the text field just before it is the username.
        if (users.isEmpty() && passes.isNotEmpty() && textFields.isNotEmpty()) users = listOf(textFields.last())
        return ParsedForm(
            users.map { it.id }, passes.map { it.id }, (structure.activityComponent?.packageName as String?), domain,
            users.firstNotNullOfOrNull { it.value?.takeIf { v -> v.isNotBlank() } },
            passes.firstNotNullOfOrNull { it.value?.takeIf { v -> v.isNotBlank() } },
        )
    }

    private const val USER = 1
    private const val PASS = 2

    // Everything below comes from other apps and web pages: any value may be null (e.g. <input required> has no value).
    private fun classify(node: AssistStructure.ViewNode): Int {
        val hints: Array<String?>? = node.autofillHints
        hints?.forEach { h ->
            val l = h?.lowercase() ?: return@forEach
            if ("password" in l) return PASS
            if ("username" in l || "email" in l || "phone" in l) return USER
        }
        val variation = node.inputType and InputType.TYPE_MASK_VARIATION
        val cls = node.inputType and InputType.TYPE_MASK_CLASS
        if (cls == InputType.TYPE_CLASS_TEXT &&
            (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
        ) return PASS
        if (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) return PASS
        if (cls == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)) return USER
        val attrs: List<android.util.Pair<String?, String?>?>? = node.htmlInfo?.attributes
        attrs?.forEach { a ->
            val name = a?.first?.lowercase() ?: return@forEach
            val v = a.second?.lowercase() ?: return@forEach
            if (name == "type" && v == "password") return PASS
            if (name == "type" && v == "email") return USER
            if (name == "name" || name == "id" || name == "autocomplete") {
                if (PASS_WORDS.any { it in v }) return PASS
                if (USER_WORDS.any { it in v }) return USER
            }
        }
        val idEntry: String? = node.idEntry
        val hint: String? = node.hint
        val desc: CharSequence? = node.contentDescription
        val words = listOfNotNull(idEntry, hint, desc?.toString()).joinToString(" ").lowercase()
        if (PASS_WORDS.any { it in words }) return PASS
        if (USER_WORDS.any { it in words }) return USER
        return 0
    }

    private fun walk(node: AssistStructure.ViewNode?, visit: (AssistStructure.ViewNode) -> Unit) {
        if (node == null) return
        runCatching { visit(node) }
        for (i in 0 until node.childCount) {
            val child: AssistStructure.ViewNode? = node.getChildAt(i)
            walk(child, visit)
        }
    }
}
