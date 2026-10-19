package dev.pixelplus.volumepanel

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.provider.MediaStore

/**
 * Apps en las que los botones de volumen hacen lo de siempre, sin el panel de Pixel Plus:
 * la cámara (disparar), lectores (pasar página), etc.
 *
 * Mientras el usuario no elija nada se excluyen las apps de cámara instaladas; en cuanto
 * guarda su propia lista, manda esa.
 */
class KeyExclusions(context: Context) {
    private val pm = context.packageManager
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Volatile
    private var cached: Set<String> = load()

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> cached = load() }

    /** Mantiene [isExcluded] al día cuando la lista cambia desde la app. */
    fun watch() = prefs.registerOnSharedPreferenceChangeListener(prefsListener)
    fun unwatch() = prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)

    fun isExcluded(pkg: String) = pkg in cached

    fun selected(): Set<String> = cached

    fun save(packages: Set<String>) {
        prefs.edit().putStringSet(KEY_SELECTED, packages).apply()
        cached = packages
    }

    private fun load(): Set<String> = prefs.getStringSet(KEY_SELECTED, null)?.toSet() ?: cameraApps()

    /** Apps de cámara instaladas: las que responden a abrir la cámara o hacer una foto o vídeo. */
    fun cameraApps(): Set<String> =
        listOf(
            MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA,
            MediaStore.INTENT_ACTION_VIDEO_CAMERA,
            MediaStore.ACTION_IMAGE_CAPTURE,
        ).flatMap { action ->
            pm.queryIntentActivities(Intent(action), PackageManager.ResolveInfoFlags.of(0))
                .map { it.activityInfo.packageName }
        }.toSet()

    private companion object {
        const val PREFS = "key_exclusions"
        const val KEY_SELECTED = "selected"
    }
}
