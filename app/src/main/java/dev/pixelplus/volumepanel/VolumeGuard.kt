package dev.pixelplus.volumepanel

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager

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
    private fun headphonesActive() =
        audio.getAudioDevicesForAttributes(MEDIA).any { it.type in HEADPHONE_TYPES }

    private companion object {
        const val LIMIT_FRACTION = 0.6

        val MEDIA: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .build()

        // A2DP también incluye bocinas y autos Bluetooth: Android no los distingue de unos audífonos.
        val HEADPHONE_TYPES = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            // Algunos adaptadores USB-C a 3,5 mm se anuncian así (el Pixel 8 Pro no tiene jack).
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_HEARING_AID,
        )
    }
}
