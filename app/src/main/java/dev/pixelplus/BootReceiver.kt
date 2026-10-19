package dev.pixelplus

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.pixelplus.appvolume.AppVolumeService

/** Vuelve a arrancar las funciones activadas tras reiniciar el móvil. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            AppVolumeService.ensureRunning(context)
        }
    }
}
