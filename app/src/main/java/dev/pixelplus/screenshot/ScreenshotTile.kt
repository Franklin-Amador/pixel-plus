package dev.pixelplus.screenshot

import android.app.PendingIntent
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.pixelplus.MainActivity
import dev.pixelplus.volumepanel.VolumeKeyService

/** Botón de ajustes rápidos: captura la pantalla y la comparte sin guardarla. */
class ScreenshotTile : TileService() {

    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        val service = VolumeKeyService.instance
        if (service != null) {
            service.captureAndShare()
        } else {
            // Sin el servicio de accesibilidad no se puede capturar: se abre la app para activarlo.
            val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        }
    }
}
