package com.lifora.app

import android.content.Context
import android.os.Build
import java.io.File
import java.time.ZonedDateTime

/**
 * Saves the stack trace of a crash so it can be shared on the next start.
 * Reports contain only technical details (versions, device model, stack trace), never user data.
 */
object CrashReporter {
    private const val FILE_NAME = "last_crash.txt"

    fun install(context: Context) {
        val file = File(context.filesDir, FILE_NAME)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { file.writeText(report(error)) }
            previous?.uncaughtException(thread, error)
        }
    }

    fun read(context: Context): String? =
        File(context.filesDir, FILE_NAME).takeIf { it.exists() }?.let { runCatching { it.readText() }.getOrNull() }

    fun clear(context: Context) {
        File(context.filesDir, FILE_NAME).delete()
    }

    private fun report(error: Throwable): String = buildString {
        appendLine("Lifora ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${BuildConfig.BUILD_TYPE}")
        appendLine("Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine(ZonedDateTime.now().toString())
        appendLine()
        append(error.stackTraceToString().take(12_000))
    }
}
