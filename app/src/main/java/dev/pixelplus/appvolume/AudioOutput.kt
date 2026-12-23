package dev.pixelplus.appvolume

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager

/** Por dónde sale el audio: cada salida tiene su propio volumen por app. */
enum class Output { SPEAKER, HEADPHONES }

object AudioOutput {

    /** Salida del audio multimedia ahora mismo: audífonos (con cable, USB o Bluetooth) o altavoz. */
    fun current(audio: AudioManager): Output =
        if (audio.getAudioDevicesForAttributes(MEDIA).any { it.type in HEADPHONE_TYPES }) Output.HEADPHONES
        else Output.SPEAKER

    private val MEDIA: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .build()

    // A2DP también incluye bocinas y autos Bluetooth: Android no los distingue de unos audífonos.
    private val HEADPHONE_TYPES = setOf(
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
