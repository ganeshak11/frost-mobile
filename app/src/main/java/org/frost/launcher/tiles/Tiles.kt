package org.frost.launcher.tiles

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import org.frost.launcher.MainActivity
import org.frost.launcher.system.LockService
import org.frost.launcher.system.Notes

/** Open an activity and fold the quick settings panel away. */
@Suppress("DEPRECATION")
private fun TileService.openAndCollapse(intent: Intent) {
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (Build.VERSION.SDK_INT >= 34)
        startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    else startActivityAndCollapse(intent)
}

private fun TileService.idle() { qsTile?.apply { state = Tile.STATE_INACTIVE; updateTile() } }

/** Frost Notes over whatever app is open. */
class NotesTile : TileService() {
    override fun onStartListening() = idle()
    override fun onClick() {
        // from the lock screen: unlock first, then open
        if (isLocked) unlockAndRun { open() } else open()
    }
    private fun open() {
        if (!Notes.openFromPanel(this))
            openAndCollapse(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:$packageName")))
    }
}

/** Spotlight: Frost's home with the search open. */
class SpotlightTile : TileService() {
    override fun onStartListening() = idle()
    override fun onClick() {
        val open = { openAndCollapse(Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_SPOTLIGHT)) }
        if (isLocked) unlockAndRun { open() } else open()
    }
}

/** Lock the screen. */
class LockTile : TileService() {
    override fun onStartListening() = idle()
    override fun onClick() {
        if (!LockService.tryLock(this)) openAndCollapse(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }
}
