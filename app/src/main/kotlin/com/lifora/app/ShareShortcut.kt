package com.lifora.app

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/**
 * "Lifora Inbox" as a direct share target: it shows in the top row of Android's share sheet, including Share from the
 * copy preview that appears after copying text. Tapping it opens the floating capture with the shared text.
 */
object ShareShortcut {
    private const val ID = "share_inbox"
    const val CATEGORY = "com.lifora.app.category.SHARE_CAPTURE"

    fun publish(c: Context) {
        runCatching {
            val info = ShortcutInfoCompat.Builder(c, ID)
                .setShortLabel(c.getString(R.string.share_shortcut_short))
                .setLongLabel(c.getString(R.string.share_shortcut_long))
                .setIcon(IconCompat.createWithResource(c, R.mipmap.ic_launcher))
                .setIntent(Intent(c, QuickCaptureActivity::class.java).setAction(Intent.ACTION_DEFAULT))
                .setCategories(setOf(CATEGORY))
                .setLongLived(true)
                .build()
            ShortcutManagerCompat.pushDynamicShortcut(c, info)
        }
    }
}
