package dev.pixelplus.volumepanel

import android.media.AudioManager
import dev.pixelplus.appvolume.AudioOutput
import dev.pixelplus.appvolume.Output

/**
 * Pide confirmación antes de subir el volumen multimedia por encima del 60 %,
 * venga el cambio de los botones, del panel o de unos audífonos Bluetooth.
 * Solo actúa si el audio sale por audífonos: por el altavoz no hay límite.
 *
 * La confirmación dura mientras el volumen siga por encima del límite: al bajar
 * hasta él, o al cambiar de dispositivo de audio, se vuelve a pedir.
 */
class VolumeGuard(private val audio: AudioManager) {

    private var confirmed = false

    val limit: Int
        get() {
            val min = audio.getStreamMinVolume(AudioManager.STREAM_MUSIC)
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            return min + ((max - min) * LIMIT_FRACTION).toInt()
        }

    fun exceeds(index: Int) = !confirmed && index > limit && headphonesActive()

    fun confirm() {
        confirmed = true
    }

    fun onVolumeChanged(index: Int) {
        if (index <= limit) confirmed = false
    }

    fun reset() {
        confirmed = false
    }

    /** Si el audio multimedia sale ahora mismo por audífonos (con cable, USB o Bluetooth). */
    private fun headphonesActive() = AudioOutput.current(audio) == Output.HEADPHONES

    private companion object {
        const val LIMIT_FRACTION = 0.6
    }
}
