package com.lifora.core.model.clip

/** What a copied text is, for the clipboard history's chips and quick buttons. */
enum class ClipKind { TEXT, LINK, PHONE, EMAIL, OTP, AMOUNT, CODE, ADDRESS }

/** One clip in the history (the database row without Room). */
data class Clip(
    val id: String,
    val text: String,
    val kind: ClipKind,
    val hash: String,
    val source: String,
    val pinned: Boolean = false,
    val label: String = "",
    val sortOrder: Int = 0,
    val createdAt: Long,
    val lastUsedAt: Long,
    val useCount: Int = 1,
    /** When it is removed by itself (OTPs); null = by the keep-for setting. */
    val expiresAt: Long? = null,
)

/**
 * The clipboard history's rules, pure and unit tested: what a copied text is, what is never kept, and what is
 * removed when (pinned clips never are).
 */
object ClipRules {
    const val MAX_LENGTH = 10_000

    private val url = Regex("""^(https?://|www\.)\S+$""", RegexOption.IGNORE_CASE)
    private val email = Regex("""^[\w.+-]+@[\w-]+(\.[\w-]+)+$""")
    private val bdPhone = Regex("""^(\+?880|0)1[3-9]\d{8}$""")
    private val phone = Regex("""^\+?\d{7,15}$""")
    // Bangla words without \b: Java's word boundary may not count Bangla letters as word characters.
    private val otpWord = Regex("""\b(otp|code|pin|verification)\b|কোড|ওটিপি|পিন""", RegexOption.IGNORE_CASE)
    private val otpDigits = Regex("""(?<!\d)\d{4,8}(?!\d)""")
    private val money = Regex("""(৳|tk\.?|taka|bdt|টাকা)\s*[\d,০-৯]+|[\d,০-৯]+(\.\d+)?\s*(৳|tk\.?|taka|bdt|টাকা)""", RegexOption.IGNORE_CASE)
    private val addressWord = Regex("""\b(road|rd\.?|house|flat|lane|block|sector|avenue|street|thana|upazila|district)\b|রোড|বাসা|বাড়ি|ফ্ল্যাট|লেন|ব্লক|সেক্টর|থানা|উপজেলা|জেলা""", RegexOption.IGNORE_CASE)

    fun detect(raw: String): ClipKind {
        val t = raw.trim()
        if (t.isEmpty()) return ClipKind.TEXT
        val oneLine = !t.contains('\n')
        val compact = t.replace(Regex("""[\s-]"""), "")
        return when {
            oneLine && url.matches(t) -> ClipKind.LINK
            oneLine && email.matches(t) -> ClipKind.EMAIL
            oneLine && (bdPhone.matches(compact) || (phone.matches(compact) && compact.length >= 10)) -> ClipKind.PHONE
            otp(t) != null -> ClipKind.OTP
            money.containsMatchIn(t) && t.length <= 120 -> ClipKind.AMOUNT
            looksLikeCode(t) -> ClipKind.CODE
            t.length <= 200 && addressWord.containsMatchIn(t) && t.count { it == ',' } >= 1 -> ClipKind.ADDRESS
            else -> ClipKind.TEXT
        }
    }

    /** The code in a one-time-password text: just 4–8 digits, or a short text with "code/OTP/কোড" and such digits. */
    fun otp(text: String): String? {
        val t = text.trim()
        if (Regex("""^\d{4,8}$""").matches(t)) return t
        if (t.length > 300 || !otpWord.containsMatchIn(t)) return null
        return otpDigits.find(t)?.value
    }

    private fun looksLikeCode(t: String): Boolean {
        val lines = t.lines().filter { it.isNotBlank() }
        val symbols = t.count { it in "{};=()<>[]" }
        return lines.size >= 2 && symbols >= 4 && (t.contains('{') || t.contains(';'))
    }

    /**
     * Looks like a password: one word, 8–64 characters, no spaces, and a mix of at least three of lower case, upper
     * case, digits and symbols, and not a link, e-mail, phone or number. With the setting on, such text is not kept.
     */
    fun looksLikePassword(raw: String): Boolean {
        val t = raw.trim()
        if (t.length !in 8..64 || t.any { it.isWhitespace() }) return false
        if (detect(t) in setOf(ClipKind.LINK, ClipKind.EMAIL, ClipKind.PHONE)) return false
        if (t.all { it.isDigit() }) return false
        val classes = listOf(t.any { it.isLowerCase() }, t.any { it.isUpperCase() }, t.any { it.isDigit() }, t.any { !it.isLetterOrDigit() }).count { it }
        return classes >= 3
    }

    /** Whether [text] may be kept at all (not empty, not sensitive, not a password when that is turned on). */
    fun keep(text: String, sensitive: Boolean, skipPasswords: Boolean): Boolean {
        val t = text.trim()
        if (t.isEmpty() || sensitive) return false
        if (skipPasswords && looksLikePassword(t)) return false
        return true
    }

    /** When an OTP is removed by itself; null for every other kind. */
    fun expiresAt(kind: ClipKind, now: Long, otpMinutes: Int): Long? = if (kind == ClipKind.OTP) now + otpMinutes.coerceAtLeast(1) * 60_000L else null

    /**
     * Which clips to remove now: expired ones (OTPs), those not used for [keepDays] (0 = never by age), and the
     * oldest beyond [max]. Pinned clips are never removed.
     */
    fun purge(items: List<Clip>, now: Long, keepDays: Int, max: Int): Set<String> {
        val loose = items.filter { !it.pinned }
        val gone = HashSet<String>()
        loose.filter { (it.expiresAt ?: Long.MAX_VALUE) <= now }.forEach { gone += it.id }
        if (keepDays > 0) loose.filter { now - it.lastUsedAt > keepDays * 86_400_000L }.forEach { gone += it.id }
        val left = loose.filter { it.id !in gone }.sortedByDescending { it.lastUsedAt }
        val room = (max - items.count { it.pinned }).coerceAtLeast(0)
        left.drop(room).forEach { gone += it.id }
        return gone
    }

    /** The history as shown: pinned first in their own order, then the rest, last used first. */
    fun ordered(items: List<Clip>): List<Clip> =
        items.filter { it.pinned }.sortedWith(compareBy<Clip> { it.sortOrder }.thenByDescending { it.lastUsedAt }) +
            items.filter { !it.pinned }.sortedByDescending { it.lastUsedAt }
}
