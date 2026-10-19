package dev.pixelplus.volumepanel

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings

/** Acceso a Modos ("No molestar"): Android lo exige para poner el teléfono en silencio. */
object RingerAccess {

    fun granted(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

    fun openSettings(context: Context) {
        context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
    }
}
