package dev.pixelplus.appvolume

import android.content.Context

/** Volumen guardado por paquete, en porcentaje (100 = sin cambios). */
class VolumeStore(context: Context) {
    private val prefs = context.getSharedPreferences("app_volume", Context.MODE_PRIVATE)

    fun get(pkg: String): Int = prefs.getInt(pkg, DEFAULT)

    fun set(pkg: String, percent: Int) {
        val editor = prefs.edit()
        if (percent == DEFAULT) editor.remove(pkg) else editor.putInt(pkg, percent)
        editor.apply()
    }

    /** Apps con un volumen distinto del normal. */
    fun customized(): Map<String, Int> =
        prefs.all.mapNotNull { (pkg, value) -> (value as? Int)?.let { pkg to it } }.toMap()

    companion object {
        const val DEFAULT = 100
        const val MAX = 200
    }
}
