package dev.pixelplus.appvolume

import android.media.audiofx.DynamicsProcessing
import android.util.Log
import kotlin.math.log10

/**
 * Ganancia aplicada a una sesión de audio de otra app.
 *
 * Usa DynamicsProcessing solo como etapa de ganancia de entrada, con un limitador
 * activo para que al subir por encima del 100 % no haya saturación.
 */
class SessionEffect private constructor(private val dp: DynamicsProcessing) {

    fun setPercent(percent: Int) {
        dp.setInputGainAllChannelsTo(gainDb(percent))
        dp.enabled = true
    }

    fun release() = dp.release()

    companion object {
        private const val TAG = "SessionEffect"
        private const val PRIORITY = 1000
        private const val MUTE_DB = -96f

        fun create(session: Int): SessionEffect? = try {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2,
                false, 0, // pre-EQ
                false, 0, // compresor multibanda
                false, 0, // post-EQ
                true,     // limitador
            ).build()
            config.setLimiterAllChannelsTo(
                DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -1f, 0f)
            )
            SessionEffect(DynamicsProcessing(PRIORITY, session, config))
        } catch (e: RuntimeException) {
            Log.w(TAG, "No se pudo enganchar la sesión $session", e)
            null
        }

        fun gainDb(percent: Int): Float =
            if (percent <= 0) MUTE_DB else (20 * log10(percent / 100.0)).toFloat()
    }
}
