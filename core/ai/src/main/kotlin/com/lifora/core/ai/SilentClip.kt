package com.lifora.core.ai

/** One second of silence (AAC, 16 kHz mono), to check that a model accepts recorded speech. */
internal object SilentClip {
    const val MIME = "audio/aac"
    val bytes: ByteArray by lazy { java.util.Base64.getDecoder().decode(DATA) }

    private const val DATA =
        "//FgQAOf/N4CAExhdmM2MC4zMS4xMDIAAjBADv/xYEABf/wBGCAH//FgQAF//AEYIAf/8WBAAX/8ARggB//xYEABf/wBGCAH//FgQAF//AEYIA" +
            "f/8WBAAX/8ARggB//xYEABf/wBGCAH//FgQAF//AEYIAf/8WBAAX/8ARggB//xYEABf/wBGCAH//FgQAF//AEYIAf/8WBAAX/8ARggB//xYEAB" +
            "f/wBGCAH//FgQAF//AEYIAf/8WBAAX/8ARggB//xYEABf/wBGCAH"
}
