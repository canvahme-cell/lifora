package com.lifora.core.security.vault

import java.security.SecureRandom
import kotlin.math.log2

data class PasswordOptions(
    val length: Int = 20,
    val upper: Boolean = true,
    val lower: Boolean = true,
    val digits: Boolean = true,
    val symbols: Boolean = true,
    val avoidAmbiguous: Boolean = true,
)

enum class Strength { VERY_WEAK, WEAK, FAIR, STRONG, VERY_STRONG }

object PasswordGenerator {
    private val random = SecureRandom()
    private const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private const val LOWER = "abcdefghijklmnopqrstuvwxyz"
    private const val DIGITS = "0123456789"
    private const val SYMBOLS = "!@#$%^&*()-_=+[]{};:,.?/"
    private const val AMBIGUOUS = "Il1O0o"

    /** Generates a password that contains at least one character of every chosen kind. */
    fun generate(o: PasswordOptions): String {
        fun set(s: String) = if (o.avoidAmbiguous) s.filter { it !in AMBIGUOUS } else s
        val sets = buildList {
            if (o.upper) add(set(UPPER))
            if (o.lower) add(set(LOWER))
            if (o.digits) add(set(DIGITS))
            if (o.symbols) add(SYMBOLS)
        }.ifEmpty { listOf(set(LOWER)) }
        val length = o.length.coerceIn(sets.size.coerceAtLeast(4), 128)
        val all = sets.joinToString("")
        val chars = ArrayList<Char>(length)
        sets.forEach { chars += it[random.nextInt(it.length)] }
        while (chars.size < length) chars += all[random.nextInt(all.length)]
        for (i in chars.indices.reversed()) {
            val j = random.nextInt(i + 1)
            val t = chars[i]; chars[i] = chars[j]; chars[j] = t
        }
        return chars.joinToString("")
    }

    /** Rough strength from length and the kinds of characters used, with penalties for obvious patterns. */
    fun strength(password: String): Strength {
        if (password.isEmpty()) return Strength.VERY_WEAK
        var pool = 0
        if (password.any { it.isLowerCase() }) pool += 26
        if (password.any { it.isUpperCase() }) pool += 26
        if (password.any { it.isDigit() }) pool += 10
        if (password.any { !it.isLetterOrDigit() }) pool += 32
        var bits = password.length * log2(pool.coerceAtLeast(2).toDouble())
        val distinct = password.toSet().size
        if (distinct <= password.length / 3) bits *= 0.5
        val lower = password.lowercase()
        if (COMMON.any { lower.contains(it) }) bits *= 0.5
        return when {
            bits < 28 -> Strength.VERY_WEAK
            bits < 45 -> Strength.WEAK
            bits < 60 -> Strength.FAIR
            bits < 85 -> Strength.STRONG
            else -> Strength.VERY_STRONG
        }
    }

    private val COMMON = listOf("password", "123456", "qwerty", "abc123", "111111", "iloveyou", "admin", "welcome", "bangladesh")
}
