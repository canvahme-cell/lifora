package com.lifora.core.common

/** Conversion between Latin (0-9) and Bangla (০-৯) digits. */
object Digits {
    private const val BANGLA_ZERO = '০'

    fun toBangla(text: String): String = buildString(text.length) {
        for (c in text) append(if (c in '0'..'9') BANGLA_ZERO + (c - '0') else c)
    }

    fun toLatin(text: String): String = buildString(text.length) {
        for (c in text) append(if (c in BANGLA_ZERO..'৯') '0' + (c - BANGLA_ZERO) else c)
    }
}
