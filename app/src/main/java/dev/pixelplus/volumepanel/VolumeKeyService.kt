package dev.pixelplus.volumepanel

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent
import dev.pixelplus.appvolume.AppVolumeService
import dev.pixelplus.screenshot.ScreenshotSharer

/**
 * Sustituye el panel de volumen del sistema: captura los botones de volumen,
 * ajusta el volumen multimedia y muestra [VolumePanel].
 *
 * Además vigila los cambios de volumen que no pasan por los botones (p. ej. desde
 * unos audífonos Bluetooth) para mantener el panel al día y aplicar [VolumeGuard].
 *
 * Durante llamadas o mientras suena el tono de llamada no intercepta nada,
 * para que los botones sigan funcionando como siempre (volumen de llamada, silenciar).
 * Tampoco en las apps de [KeyExclusions] (cámara, lectores…): para eso solo escucha qué app
 * pasa a primer plano, sin leer el contenido de la pantalla.
 */
class VolumeKeyService : AccessibilityService() {

    private lateinit var audio: AudioManager
    private lateinit var guard: VolumeGuard
    private lateinit var panel: VolumePanel
    private lateinit var exclusions: KeyExclusions

    /** App en primer plano, según el último cambio de ventana. */
    @Volatile
    private var foreground: String? = null

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == VOLUME_CHANGED_ACTION &&
                intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, -1) == AudioManager.STREAM_MUSIC
            ) {
                val index = intent.getIntExtra(EXTRA_VOLUME_STREAM_VALUE, -1)
                if (guard.exceeds(index)) {
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, guard.limit, 0)
                    panel.askToExceed()
                    return
                }
                guard.onVolumeChanged(index)
            }
            panel.refresh()
        }
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = guard.reset()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = guard.reset()
    }

    override fun onServiceConnected() {
        audio = getSystemService(AudioManager::class.java)
        guard = VolumeGuard(audio)
        panel = VolumePanel(this, guard)
        exclusions = KeyExclusions(this).apply { watch() }
        val filter = IntentFilter().apply {
            addAction(VOLUME_CHANGED_ACTION)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
        }
        registerReceiver(volumeReceiver, filter, RECEIVER_NOT_EXPORTED)
        audio.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
        instance = this
        AppVolumeService.ensureRunning(this)
    }

    /** Captura la pantalla (sin el panel de volumen encima) y abre el menú de compartir. */
    fun captureAndShare() {
        panel.dismiss()
        ScreenshotSharer.captureAndShare(this)
    }

    /** Vuelve a abrir el panel con el estilo actual, p. ej. tras cambiar el tamaño de las barras. */
    fun previewPanel() {
        panel.dismiss()
        panel.show()
    }

    /** Bloquea la pantalla como el botón de encendido (la huella sigue funcionando). */
    fun lockScreen() {
        panel.dismiss()
        performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val raise = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> true
            KeyEvent.KEYCODE_VOLUME_DOWN -> false
            else -> return false
        }
        if (audio.mode != AudioManager.MODE_NORMAL || foreground?.let(exclusions::isExcluded) == true) {
            stopRepeat()
            return false
        }

        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                // Si el sistema llegara a mandar repeticiones, ya las cubre el temporizador.
                if (event.repeatCount > 0) return true
                stopRepeat()
                if (step(raise)) {
                    heldRaise = raise
                    keyHandler.postDelayed(repeatRunnable, REPEAT_TIMEOUT_MS)
                }
            }
            KeyEvent.ACTION_UP -> if (heldRaise == raise) stopRepeat()
        }
        return true
    }

    /** Sube o baja un paso. Devuelve false si hay que dejar de repetir (se pidió confirmación). */
    private fun step(raise: Boolean): Boolean {
        val target = audio.getStreamVolume(AudioManager.STREAM_MUSIC) + 1
        if (raise && guard.exceeds(target)) {
            panel.askToExceed()
            return false
        }
        val direction = if (raise) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
        panel.show()
        return true
    }

    /**
     * Las teclas que filtra un servicio de accesibilidad no generan repeticiones al mantenerlas
     * pulsadas (solo llega un DOWN y un UP), así que se simulan aquí.
     */
    private val keyHandler = Handler(Looper.getMainLooper())
    private var heldRaise: Boolean? = null
    private val repeatRunnable = object : Runnable {
        override fun run() {
            val raise = heldRaise ?: return
            if (audio.mode != AudioManager.MODE_NORMAL || !step(raise)) {
                heldRaise = null
                return
            }
            keyHandler.postDelayed(this, REPEAT_INTERVAL_MS)
        }
    }

    private fun stopRepeat() {
        heldRaise = null
        keyHandler.removeCallbacks(repeatRunnable)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // La barra de estado, el teclado, los diálogos del sistema y el propio panel no cambian la app de fondo.
        if (pkg in NOT_APPS || pkg == packageName || pkg == currentKeyboard()) return
        foreground = pkg
    }

    private fun currentKeyboard(): String? =
        Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.substringBefore('/')

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        instance = null
        stopRepeat()
        if (::panel.isInitialized) {
            exclusions.unwatch()
            unregisterReceiver(volumeReceiver)
            audio.unregisterAudioDeviceCallback(deviceCallback)
            panel.dismiss()
        }
        super.onDestroy()
    }

    companion object {
        // Difusión del sistema no incluida en el SDK público, pero estable desde hace muchas versiones.
        private const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        private const val EXTRA_VOLUME_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"
        private const val EXTRA_VOLUME_STREAM_VALUE = "android.media.EXTRA_VOLUME_STREAM_VALUE"

        /** Espera antes de empezar a repetir y ritmo de repetición al mantener pulsado. */
        private val REPEAT_TIMEOUT_MS = ViewConfiguration.getKeyRepeatTimeout().toLong()
        private const val REPEAT_INTERVAL_MS = 60L

        private val NOT_APPS = setOf("android", "com.android.systemui")

        /** Servicio conectado, o null si el usuario no lo ha activado en Accesibilidad. */
        @Volatile
        var instance: VolumeKeyService? = null
            private set

        val running get() = instance != null
    }
}
