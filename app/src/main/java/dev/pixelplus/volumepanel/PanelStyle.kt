package dev.pixelplus.volumepanel

import android.content.Context
import dev.pixelplus.R

/**
 * Tamaño de las barras del panel de volumen, elegido por el usuario en la app.
 *
 * El volumen multimedia (y los del sistema en el panel ampliado) usa barras anchas con el icono
 * dentro; cada app que suena, barras finas con su icono debajo, para que se lea qué es lo principal.
 */
enum class BarSize(val scale: Float, val label: Int) {
    COMPACT(0.8f, R.string.size_compact),
    NORMAL(1f, R.string.size_normal),
    LARGE(1.2f, R.string.size_large);

    companion object {
        private const val PREFS = "panel_style"
        private const val KEY = "bar_size"

        fun get(context: Context): BarSize =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
                ?.let { name -> entries.firstOrNull { it.name == name } } ?: NORMAL

        fun set(context: Context, size: BarSize) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, size.name).apply()
        }
    }
}

/** Medidas en dp a tamaño normal; se multiplican por [BarSize.scale]. */
object PanelDimens {
    /** Barra ancha: ancho total de la vista (la barra es 12 dp menos: la agarradera sobresale 6 dp por lado). */
    const val MAIN_WIDTH = 52f
    const val MAIN_HEIGHT = 200f
    /** Barra fina de cada app. */
    const val APP_WIDTH = 30f
    const val APP_HEIGHT = 172f
    const val APP_ICON = 24f
}
