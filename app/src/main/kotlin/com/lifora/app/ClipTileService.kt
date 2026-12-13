package com.lifora.app

import android.app.PendingIntent
import android.os.Build
import android.service.quicksettings.TileService
import com.lifora.core.data.capture.ClipNotification

/** Quick Settings tile "Save copied": saves what is copied now into Lifora's clipboard history. */
class ClipTileService : TileService() {
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val intent = ClipNotification.grabIntent(this, "tile")
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 12, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
