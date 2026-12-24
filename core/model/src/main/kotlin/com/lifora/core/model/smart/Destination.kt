package com.lifora.core.model.smart

/**
 * Where a captured note goes: the Inbox, a kind (task, note, expense…), a project (as idea, task or note), the
 * medicine list or the price book. [key] is how it is remembered for learning.
 */
data class Destination(val type: Type, val kind: SmartKind? = null, val projectId: String? = null) {
    enum class Type { INBOX, KIND, PROJECT, MEDICINE, PRODUCT, GUIDE, VAULT }

    val key: String get() = when (type) {
        Type.INBOX -> "inbox"
        Type.KIND -> "kind:${kind!!.name}"
        Type.PROJECT -> "project:$projectId:${kind?.name ?: SmartKind.IDEA.name}"
        Type.MEDICINE -> "medicine"
        Type.PRODUCT -> "product"
        Type.GUIDE -> "guide"
        Type.VAULT -> "vault"
    }

    companion object {
        const val DEFAULT = "default"
        val INBOX = Destination(Type.INBOX)
        val MEDICINE = Destination(Type.MEDICINE)
        val PRODUCT = Destination(Type.PRODUCT)
        /** The medicine guide's health tips (Health → Guide). */
        val GUIDE = Destination(Type.GUIDE)
        /** The encrypted Vault: a login / password / key goes here, never a plain record. */
        val VAULT = Destination(Type.VAULT)
        /** A secret always goes to the Vault; every other kind becomes its own record. */
        fun of(kind: SmartKind) = if (kind == SmartKind.SECRET) VAULT else Destination(Type.KIND, kind)
        fun project(id: String, kind: SmartKind) = Destination(Type.PROJECT, kind, id)

        fun parse(key: String): Destination? {
            val p = key.split(':')
            return when (p[0]) {
                "inbox" -> INBOX
                "medicine" -> MEDICINE
                "product" -> PRODUCT
                "guide" -> GUIDE
                "vault" -> VAULT
                "kind" -> SmartKind.entries.firstOrNull { it.name == p.getOrNull(1) }?.let { of(it) }
                "project" -> p.getOrNull(1)?.takeIf { it.isNotEmpty() }?.let { id -> project(id, SmartKind.entries.firstOrNull { it.name == p.getOrNull(2) } ?: SmartKind.IDEA) }
                else -> null
            }
        }
    }
}
