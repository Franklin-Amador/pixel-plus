package dev.pixelplus

import android.app.PendingIntent
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.pixelplus.appvolume.AppVolumeEngine

/** Botón de ajustes rápidos que abre el mezclador. */
class QuickTile : TileService() {

    override fun onStartListening() {
        qsTile?.apply {
            state = if (AppVolumeEngine.running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
    }
}
