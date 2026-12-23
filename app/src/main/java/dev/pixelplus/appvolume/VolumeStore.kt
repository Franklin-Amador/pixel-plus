package dev.pixelplus.appvolume

import android.content.Context
import android.media.AudioManager

/**
 * Volumen guardado por paquete y salida de audio, en porcentaje (100 = sin cambios).
 *
 * El del altavoz se guarda con el paquete a secas (como antes de existir las salidas).
 * El de los audífonos, con el sufijo [HEADPHONES_SUFFIX]; si no tiene el suyo, usa el del altavoz.
 * Sin indicar salida, se usa la que suena ahora.
 */
class VolumeStore(context: Context) {
    private val prefs = context.getSharedPreferences("app_volume", Context.MODE_PRIVATE)
    private val audio = context.getSystemService(AudioManager::class.java)

    fun get(pkg: String, output: Output = AudioOutput.current(audio)): Int {
        val speaker = prefs.getInt(pkg, DEFAULT)
        return if (output == Output.HEADPHONES) prefs.getInt(pkg + HEADPHONES_SUFFIX, speaker) else speaker
    }

    fun set(pkg: String, percent: Int, output: Output = AudioOutput.current(audio)) {
        val editor = prefs.edit()
        when {
            // Se guarda siempre, también el 100 %: así no vuelve a seguir al altavoz.
            output == Output.HEADPHONES -> editor.putInt(pkg + HEADPHONES_SUFFIX, percent)
            percent == DEFAULT -> editor.remove(pkg)
            else -> editor.putInt(pkg, percent)
        }
        editor.apply()
    }

    /** Olvida los volúmenes de la app en todas las salidas. */
    fun clear(pkg: String) {
        prefs.edit().remove(pkg).remove(pkg + HEADPHONES_SUFFIX).apply()
    }

    /** Apps con un volumen distinto del normal en alguna salida. */
    fun customized(): Set<String> =
        prefs.all.filterValues { it is Int && it != DEFAULT }.keys.map { it.removeSuffix(HEADPHONES_SUFFIX) }.toSet()

    companion object {
        const val DEFAULT = 100
        const val MAX = 200
        private const val HEADPHONES_SUFFIX = "|hp"
    }
}
