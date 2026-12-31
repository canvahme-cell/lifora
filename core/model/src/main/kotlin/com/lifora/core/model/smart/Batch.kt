package com.lifora.core.model.smart

/**
 * Several money messages pasted at once (e.g. a week of bKash SMS): split into one Inbox item each, and find the
 * transaction ID so the same message is never added twice.
 */
object Batch {
    private val TRX = Regex("""(?i)\b(?:trx\s*id|txn\s*id|trxid|txnid|transaction\s*id|ট্রানজেকশন\s*আইডি)\s*[:#.]?\s*([A-Z0-9][A-Z0-9-]{4,28}[A-Z0-9])""")

    /** Where a new money message starts in pasted text. */
    private val START = Regex(
        """(?im)^(?=\s*(?:you have received|you have sent|cash\s*in|cash\s*out|send money|payment|bill payment|received tk|tk\s*[\d,]+(?:\.\d+)? (?:sent|received|paid)|money received|your a/c|dear customer|আপনি\s|প্রিয় গ্রাহক))""",
    )

    /** Whether [text] has the transaction id [id], whole and not as a part of a longer one. */
    fun holds(text: String, id: String): Boolean = Regex("(?i)(?<![A-Z0-9-])" + Regex.escape(id) + "(?![A-Z0-9]|-[A-Z0-9])").containsMatchIn(text)

    fun trxId(text: String): String? = TRX.find(text)?.groupValues?.get(1)?.uppercase()

    /**
     * One part per message. Split only when it clearly holds several money messages (two or more transaction IDs
     * or amounts in separate paragraphs); a normal note stays whole.
     */
    fun split(text: String): List<String> {
        val t = text.trim()
        if (t.isEmpty()) return emptyList()
        val ids = TRX.findAll(t).count()
        // 1) Blank-line separated paragraphs that each look like a money message.
        val paras = t.split(Regex("""\n\s*\n""")).map { it.trim() }.filter { it.isNotEmpty() }
        if (paras.size >= 2 && paras.all { looksLikeMoney(it) }) return paras
        if (ids < 2) return listOf(t)
        // 2) Lines that start a new message.
        val starts = START.findAll(t).map { it.range.first }.toList()
        if (starts.size >= 2) {
            val parts = (starts + t.length).zipWithNext { a, b -> t.substring(a, b).trim() }.filter { it.isNotEmpty() }
            val head = t.substring(0, starts.first()).trim()
            val all = if (head.isNotEmpty()) listOf(head) + parts else parts
            if (all.count { trxId(it) != null } >= 2) return all
        }
        // 3) Cut just after each transaction ID.
        val out = mutableListOf<String>()
        var from = 0
        TRX.findAll(t).forEach { m ->
            val end = t.indexOfAny(charArrayOf('\n', '.'), m.range.last + 1).let { if (it < 0) t.length else it + 1 }
            val part = t.substring(from, end).trim()
            if (part.isNotEmpty()) out += part
            from = end
        }
        t.substring(from).trim().takeIf { it.isNotEmpty() }?.let { rest -> if (out.isEmpty()) out += rest else out[out.lastIndex] = out.last() + "\n" + rest }
        return out.ifEmpty { listOf(t) }
    }

    private fun looksLikeMoney(p: String): Boolean =
        trxId(p) != null || Regex("""(?i)(tk|৳|bdt|টাকা)\s*[\d০-৯,]+|[\d০-৯,]+\s*(tk|৳|টাকা)""").containsMatchIn(p)
}
