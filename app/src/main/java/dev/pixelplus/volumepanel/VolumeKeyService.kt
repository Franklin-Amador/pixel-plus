package dev.pixelplus.volumepanel

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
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
        registerReceiver(unlockReceiver, IntentFilter(Intent.ACTION_USER_PRESENT), RECEIVER_NOT_EXPORTED)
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
        // Quick Tap abre el atajo en una tarea que al cerrarse "vuelve al inicio", así que al
        // desbloquear se vería la pantalla de inicio. Se recuerda la app de antes para volver a ella.
        // Si el inicio acaba de aparecer (Quick Tap pasa por él antes de abrir el atajo), la app de
        // verdad es la anterior a ese inicio.
        val home = homePackage()
        val recentHome = System.currentTimeMillis() - homeSeenAt < HOME_GRACE_MS
        // lastApp es la última app "de verdad" (con icono y que no es el inicio): si lo que hay al frente
        // es el inicio desde hace rato, el usuario estaba en el inicio y no hay a dónde volver.
        restoreAfterUnlock = if (foreground == home && !recentHome) null else lastApp
        Log.i(TAG, "bloqueo: al frente=$foreground inicio=$home inicioReciente=$recentHome ultimaApp=$lastApp -> volver a $restoreAfterUnlock")
        performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        // Cuando Android ya puso el inicio (al cerrarse el atajo), se trae la app de antes detrás de la
        // pantalla de bloqueo: al desbloquear ya está ahí. El aviso de desbloqueo queda como respaldo.
        restoreAfterUnlock?.let { pkg ->
            keyHandler.postDelayed({
                Log.i(TAG, "tras bloquear: al frente=$foreground, volver a $pkg")
                reopen(pkg)
            }, REOPEN_BEHIND_LOCK_MS)
        }
    }

    /** App que estaba al frente al bloquear; se recupera al desbloquear. */
    private var restoreAfterUnlock: String? = null
    /** Última app que no es el inicio, y cuándo apareció el inicio por última vez. */
    private var lastApp: String? = null
    private var homeSeenAt = 0L
    private val launchable = HashMap<String, Boolean>()

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val pkg = restoreAfterUnlock ?: return
            restoreAfterUnlock = null
            // Un momento para que el desbloqueo termine; si esa app no quedó al frente, se trae.
            keyHandler.postDelayed({
                Log.i(TAG, "desbloqueo: al frente=$foreground, volver a $pkg")
                if (foreground != pkg) reopen(pkg)
            }, RESTORE_DELAY_MS)
        }
    }

    private fun homePackage(): String? = homeCache ?: resolveHome().also { homeCache = it }

    /** El lanzador predeterminado no cambia casi nunca: se resuelve una vez por conexión del servicio. */
    private var homeCache: String? = null

    private fun resolveHome(): String? =
        packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
        )?.activityInfo?.packageName

    /** Como tocar su icono: trae al frente la tarea de la app tal como estaba, sin reiniciarla. */
    private fun reopen(pkg: String) {
        val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        runCatching { startActivity(intent) }.onFailure { Log.w(TAG, "No se pudo volver a $pkg", it) }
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
        when {
            pkg == homePackage() -> homeSeenAt = System.currentTimeMillis()
            // Solo apps que se pueden volver a abrir (no ventanas sueltas del sistema, como la de Quick Tap).
            launchable.getOrPut(pkg) { packageManager.getLaunchIntentForPackage(pkg) != null } -> lastApp = pkg
        }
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
            unregisterReceiver(unlockReceiver)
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
        private const val RESTORE_DELAY_MS = 250L
        /** Tras bloquear: tiempo para que el atajo se cierre y Android muestre el inicio. */
        private const val REOPEN_BEHIND_LOCK_MS = 600L
        /** Si el inicio apareció hace menos que esto al bloquear, se considera de paso. */
        private const val HOME_GRACE_MS = 3000L
        private const val TAG = "PixelPlusLock"

        private val NOT_APPS = setOf("android", "com.android.systemui")

        /** Servicio conectado, o null si el usuario no lo ha activado en Accesibilidad. */
        @Volatile
        var instance: VolumeKeyService? = null
            private set

        val running get() = instance != null
    }
}
