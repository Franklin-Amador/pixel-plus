package dev.pixelplus.appvolume

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.audiofx.AudioEffect
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.util.Log
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Detecta qué apps están reproduciendo audio y aplica a cada sesión el volumen guardado.
 *
 * Dos fuentes de sesiones:
 *  - Difusión estándar de efectos de audio: la anuncian Spotify, YouTube Music, VLC, etc.
 *  - `dumpsys audio`, si se ha concedido el permiso DUMP por ADB: cubre casi cualquier app.
 *
 * Todo el estado mutable se toca solo desde el hilo [handler].
 */
object AppVolumeEngine {
    private const val TAG = "AppVolume"
    private const val SCAN_DELAY_MS = 250L
    private const val STOP_TIMEOUT_MS = 2000L
    private const val ROUTE_DELAY_MS = 400L

    fun interface Listener {
        fun onChanged()
    }

    @Volatile
    var running = false
        private set

    /** Paquete → sesiones activas (sonando o en pausa). Copia inmutable para leer desde la UI. */
    @Volatile
    var activeApps: Map<String, Set<Int>> = emptyMap()
        private set

    /** Apps que están sonando ahora mismo. */
    @Volatile
    var playingApps: Set<String> = emptySet()
        private set

    private val listeners = CopyOnWriteArraySet<Listener>()
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var appContext: Context
    private lateinit var store: VolumeStore
    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler

    private val broadcastSessions = HashMap<Int, String>()
    private val scannedSessions = HashMap<Int, String>()
    private val scannedPlaying = HashSet<String>()
    private var scanWorks = false
    private val sessions = HashMap<Int, String>()
    private val effects = HashMap<Int, SessionEffect>()
    private val uidPackages = HashMap<Int, String?>()

    fun addListener(listener: Listener) = listeners.add(listener)
    fun removeListener(listener: Listener) = listeners.remove(listener)

    fun hasDumpPermission(context: Context) =
        context.checkSelfPermission("android.permission.DUMP") == PackageManager.PERMISSION_GRANTED

    fun start(context: Context) {
        if (running) return
        // Si se apagó hace un momento, el hilo viejo puede seguir limpiando el mismo estado:
        // se espera a que termine para que dos hilos no toquen los mapas a la vez.
        if (::thread.isInitialized && thread.isAlive) thread.join(STOP_TIMEOUT_MS)
        appContext = context.applicationContext
        store = VolumeStore(appContext)
        thread = HandlerThread("app-volume").apply { start() }
        handler = Handler(thread.looper)

        val filter = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        appContext.registerReceiver(sessionReceiver, filter, null, handler, Context.RECEIVER_EXPORTED)
        audioManager().registerAudioPlaybackCallback(playbackCallback, handler)
        audioManager().registerAudioDeviceCallback(deviceCallback, handler)
        running = true
        scheduleScan()
    }

    fun stop() {
        if (!running) return
        running = false
        appContext.unregisterReceiver(sessionReceiver)
        audioManager().unregisterAudioPlaybackCallback(playbackCallback)
        audioManager().unregisterAudioDeviceCallback(deviceCallback)
        handler.post {
            effects.values.forEach { it.release() }
            effects.clear()
            sessions.clear()
            broadcastSessions.clear()
            scannedSessions.clear()
            scannedPlaying.clear()
            activeApps = emptyMap()
            playingApps = emptySet()
            notifyListeners()
        }
        thread.quitSafely()
    }

    /** Guarda el volumen (de la salida indicada, o la actual) y, si el servicio está activo, lo aplica al momento. */
    fun setVolume(context: Context, pkg: String, percent: Int, output: Output? = null) {
        VolumeStore(context).set(pkg, percent, output ?: AudioOutput.current(context.getSystemService(AudioManager::class.java)))
        // Aunque el motor esté parado, la pantalla debe reflejar el cambio (p. ej. el hecho desde el panel).
        notifyListeners()
        if (!running) return
        handler.post {
            sessions.filterValues { it == pkg }.keys.forEach { apply(it, pkg) }
        }
    }

    /** Fuerza una nueva búsqueda (p. ej. tras conceder el permiso DUMP). */
    fun rescan() {
        if (running) scheduleScan()
    }

    private val sessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val session = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, 0)
            val pkg = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME)
            if (session == 0 || pkg == null || pkg == appContext.packageName) return
            when (intent.action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> broadcastSessions[session] = pkg
                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> broadcastSessions.remove(session)
            }
            reconcile()
        }
    }

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
            scheduleScan()
        }
    }

    /** Al conectar o quitar unos audífonos, cada sesión pasa al volumen de su nueva salida. */
    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) = reapplyLater()
        override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) = reapplyLater()
    }

    private val reapplyRunnable = Runnable {
        sessions.forEach { (session, pkg) -> apply(session, pkg) }
        notifyListeners()
    }

    /** El enrutado tarda un instante en cambiar tras el evento: se reaplica pasado un momento. */
    private fun reapplyLater() {
        handler.removeCallbacks(reapplyRunnable)
        handler.postDelayed(reapplyRunnable, ROUTE_DELAY_MS)
    }

    private val scanRunnable = Runnable { scan() }

    private fun scheduleScan() {
        handler.removeCallbacks(scanRunnable)
        handler.postDelayed(scanRunnable, SCAN_DELAY_MS)
    }

    private fun scan() {
        scannedSessions.clear()
        scannedPlaying.clear()
        scanWorks = false
        if (hasDumpPermission(appContext)) {
            try {
                readPlayers().forEach { player ->
                    val pkg = packageForUid(player.uid) ?: return@forEach
                    scannedSessions[player.session] = pkg
                    if (player.playing) scannedPlaying += pkg
                }
                scanWorks = true
            } catch (e: Exception) {
                Log.w(TAG, "Fallo leyendo dumpsys audio", e)
            }
        }
        reconcile()
    }

    private class Player(val uid: Int, val session: Int, val playing: Boolean)

    /**
     * Lee los reproductores actuales de `dumpsys audio`. Cada uno aparece en una línea como:
     * `AudioPlaybackConfiguration piid:… u/pid:10234/5678 state:started attr:… sessionId:337 …`
     */
    private fun readPlayers(): List<Player> {
        val process = ProcessBuilder("dumpsys", "audio").redirectErrorStream(true).start()
        val players = process.inputStream.bufferedReader().useLines { lines ->
            lines.filter { "AudioPlaybackConfiguration" in it }
                .mapNotNull { line ->
                    val uid = UID.find(line)?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
                    val session = SESSION.find(line)?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
                    val state = STATE.find(line)?.groupValues?.get(1)
                    if (state == "released" || session == 0) return@mapNotNull null
                    if (uid < Process.FIRST_APPLICATION_UID || uid == Process.myUid()) return@mapNotNull null
                    Player(uid, session, state == "started")
                }
                .toList()
        }
        process.waitFor()
        return players
    }

    private val UID = Regex("""u/pid:(\d+)/""")
    private val SESSION = Regex("""sessionId:(\d+)""")
    private val STATE = Regex("""state:(\w+)""")

    private fun packageForUid(uid: Int): String? =
        uidPackages.getOrPut(uid) { appContext.packageManager.getPackagesForUid(uid)?.firstOrNull() }

    private fun reconcile() {
        val current = HashMap(scannedSessions).apply { putAll(broadcastSessions) }

        (effects.keys - current.keys).forEach { effects.remove(it)?.release() }
        sessions.clear()
        sessions.putAll(current)
        current.forEach { (session, pkg) -> apply(session, pkg) }

        activeApps = current.entries.groupBy({ it.value }, { it.key }).mapValues { it.value.toSet() }
        // Sin dumpsys no se sabe el estado real: se asume que las sesiones anunciadas están sonando.
        playingApps = if (scanWorks) scannedPlaying.toSet() else activeApps.keys
        notifyListeners()
    }

    /** Solo se engancha un efecto si el volumen es distinto del 100 %, para no tocar el audio sin motivo. */
    private fun apply(session: Int, pkg: String) {
        val percent = store.get(pkg)
        if (percent == VolumeStore.DEFAULT) {
            effects.remove(session)?.release()
            return
        }
        val effect = effects[session] ?: SessionEffect.create(session)?.also { effects[session] = it } ?: return
        try {
            effect.setPercent(percent)
        } catch (e: RuntimeException) {
            // Otra app de efectos tomó el control de la sesión; se reintentará en el próximo cambio.
            Log.w(TAG, "No se pudo aplicar volumen a la sesión $session", e)
            effects.remove(session)?.release()
        }
    }

    private fun notifyListeners() {
        mainHandler.post { listeners.forEach { it.onChanged() } }
    }

    private fun audioManager() = appContext.getSystemService(AudioManager::class.java)
}
