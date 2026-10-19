package dev.pixelplus.volumepanel

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.media.MediaRouter2
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import dev.pixelplus.MainActivity
import dev.pixelplus.R
import dev.pixelplus.appvolume.AppVolumeEngine
import dev.pixelplus.appvolume.VolumeStore
import kotlin.math.roundToInt

/**
 * Panel flotante de volumen, con dos estados como el del sistema:
 *  - Compacto: modo de timbre, volumen multimedia y una barra por cada app que suena.
 *  - Ampliado: además tono, notificaciones, alarma y llamada, selector de salida y acceso a la app.
 *
 * Se oculta solo tras unos segundos sin tocarlo, o al tocar fuera.
 */
class VolumePanel(
    private val service: AccessibilityService,
    private val guard: VolumeGuard,
) {
    private val context = ContextThemeWrapper(service, R.style.AppTheme)
    private val inflater = LayoutInflater.from(context)
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val audio = service.getSystemService(AudioManager::class.java)
    private val store = VolumeStore(service)
    private val handler = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable { dismiss() }
    private val engineListener = AppVolumeEngine.Listener { if (!dragging) bindApps() }

    private var root: View? = null
    private lateinit var prompt: View
    private lateinit var ringer: ImageView
    private lateinit var mediaColumns: LinearLayout
    private lateinit var appColumnsLayout: LinearLayout
    private lateinit var appDivider: View
    /** Tamaño elegido en la app; se lee al abrir el panel. */
    private var size = BarSize.NORMAL
    private val density = service.resources.displayMetrics.density
    private lateinit var master: Column
    private val streamColumns = ArrayList<Pair<Int, Column>>()
    /** Columnas de apps por paquete, para no rehacerlas en cada cambio de reproducción. */
    private val appColumns = HashMap<String, Column>()
    private val expandedOnly = ArrayList<View>()
    private lateinit var expandButton: ImageView

    private var dragging = false
    private var expanded = false

    fun show() {
        if (root == null) attach()
        refresh()
        scheduleHide()
    }

    /** Pide confirmación para subir el volumen multimedia por encima del límite. */
    fun askToExceed() {
        if (root == null) attach()
        prompt.visibility = View.VISIBLE
        refresh()
        scheduleHide()
    }

    /** Vuelve a leer los volúmenes del sistema; útil si cambiaron desde fuera (audífonos). */
    fun refresh() {
        if (root == null || dragging) return
        master.set(audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        streamColumns.forEach { (stream, column) -> column.set(audio.getStreamVolume(stream)) }
        val (icon, description) = when (audio.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> R.drawable.ic_ringer_normal to R.string.ringer_normal
            AudioManager.RINGER_MODE_VIBRATE -> R.drawable.ic_ringer_vibrate to
                if (RingerAccess.granted(service)) R.string.ringer_vibrate else R.string.ringer_vibrate_no_silent
            else -> R.drawable.ic_ringer_silent to R.string.ringer_silent
        }
        ringer.setImageResource(icon)
        ringer.contentDescription = service.getString(description)
    }

    fun dismiss() {
        handler.removeCallbacks(hideRunnable)
        AppVolumeEngine.removeListener(engineListener)
        root?.let { windowManager.removeView(it) }
        root = null
        dragging = false
        expanded = false
        streamColumns.clear()
        appColumns.clear()
        expandedOnly.clear()
    }

    // Ventana flotante: no hay vista padre. El toque se usa solo para detectar pulsaciones fuera del panel.
    @SuppressLint("InflateParams", "ClickableViewAccessibility")
    private fun attach() {
        val view = inflater.inflate(R.layout.panel_volume, null)
        prompt = view.findViewById(R.id.safety_prompt)
        ringer = view.findViewById(R.id.ringer)
        mediaColumns = view.findViewById(R.id.media_columns)
        appColumnsLayout = view.findViewById(R.id.app_columns)
        appDivider = view.findViewById(R.id.app_divider)
        size = BarSize.get(service)
        // Separadores a la medida de las barras.
        view.findViewById<View>(R.id.divider).layoutParams.height = px(PanelDimens.MAIN_HEIGHT * 0.85f)
        appDivider.layoutParams.height = px(PanelDimens.MAIN_HEIGHT * 0.8f)
        expandButton = view.findViewById(R.id.expand)
        expandedOnly += listOf(
            view.findViewById(R.id.system_columns),
            view.findViewById(R.id.divider),
            view.findViewById(R.id.output),
            view.findViewById(R.id.open_app),
        )

        val min = audio.getStreamMinVolume(AudioManager.STREAM_MUSIC)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        master = Column(
            parent = mediaColumns,
            icon = context.getDrawable(R.drawable.ic_speaker),
            iconTinted = true,
            description = service.getString(R.string.panel_media),
            min = min,
            max = max,
            label = { v -> service.getString(R.string.percent, ((v - min) * 100f / (max - min)).roundToInt()) },
            onChange = { v -> setMediaVolume(v) },
            onStop = { it.value = audio.getStreamVolume(AudioManager.STREAM_MUSIC) },
        )
        buildStreamColumns(view.findViewById(R.id.system_columns))

        ringer.setOnClickListener { cycleRingerMode() }
        expandButton.setOnClickListener { setExpanded(!expanded) }
        view.findViewById<View>(R.id.output).setOnClickListener {
            dismiss()
            MediaRouter2.getInstance(service).showSystemOutputSwitcher()
        }
        view.findViewById<View>(R.id.open_app).setOnClickListener {
            dismiss()
            startActivity(Intent(service, MainActivity::class.java))
        }
        view.findViewById<View>(R.id.prompt_allow).setOnClickListener {
            guard.confirm()
            // Solo un paso por encima del límite, aunque se pidiera más (los audífonos o un arrastre
            // pueden pedir varios pasos de golpe): a partir de ahí se sube con normalidad.
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, guard.limit + 1, 0)
            hidePrompt()
        }
        view.findViewById<View>(R.id.prompt_cancel).setOnClickListener { hidePrompt() }
        view.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE) dismiss()
            false
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            // Anclado a la derecha: al ampliarse crece hacia la izquierda y la barra multimedia no se mueve.
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = (16 * service.resources.displayMetrics.density).toInt()
        }
        windowManager.addView(view, params)
        root = view
        setExpanded(false)
        AppVolumeEngine.addListener(engineListener)
        bindApps()
    }

    private fun buildStreamColumns(parent: LinearLayout) {
        val streams = listOf(
            Triple(AudioManager.STREAM_RING, R.drawable.ic_ringer_normal, R.string.stream_ring),
            Triple(AudioManager.STREAM_NOTIFICATION, R.drawable.ic_notification, R.string.stream_notification),
            Triple(AudioManager.STREAM_ALARM, R.drawable.ic_alarm, R.string.stream_alarm),
            Triple(AudioManager.STREAM_VOICE_CALL, R.drawable.ic_call, R.string.stream_call),
        )
        for ((stream, icon, label) in streams) {
            val min = audio.getStreamMinVolume(stream)
            val max = audio.getStreamMaxVolume(stream)
            streamColumns += stream to Column(
                parent = parent,
                icon = context.getDrawable(icon),
                iconTinted = true,
                description = service.getString(label),
                min = min,
                max = max,
                label = { v -> service.getString(R.string.percent, ((v - min) * 100f / (max - min)).roundToInt()) },
                onChange = { v ->
                    // Con No molestar activo, Android puede negar el cambio: se deja como estaba.
                    runCatching { audio.setStreamVolume(stream, v, 0) }
                    v
                },
                onStop = { it.value = audio.getStreamVolume(stream) },
            )
        }
    }

    private fun px(dp: Float) = (dp * size.scale * density).roundToInt()

    /**
     * Pone al día las barras finas de las apps que suenan, detrás de la del volumen multimedia.
     * Reutiliza las que ya estaban para que el panel no parpadee con cada cambio de reproducción.
     */
    private fun bindApps() {
        if (root == null) return
        val pm = service.packageManager
        val playing = AppVolumeEngine.playingApps
            .filter { it != service.packageName }
            .mapNotNull { pkg -> runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()?.let { pkg to it } }
            .map { (pkg, info) -> Triple(pkg, info, pm.getApplicationLabel(info)) }
            .sortedBy { it.third.toString().lowercase() }
        val keep = playing.map { it.first }.toSet()

        appColumns.keys.filter { it !in keep }.forEach { pkg ->
            appColumnsLayout.removeView(appColumns.remove(pkg)!!.view)
        }
        appDivider.visibility = if (playing.isEmpty()) View.GONE else View.VISIBLE
        playing.forEachIndexed { index, (pkg, info, label) ->
            val column = appColumns.getOrPut(pkg) {
                Column(
                    parent = appColumnsLayout,
                    icon = null,
                    appIcon = pm.getApplicationIcon(info),
                    iconTinted = false,
                    description = label,
                    min = 0,
                    max = VolumeStore.MAX,
                    mark = VolumeStore.DEFAULT,
                    label = { v -> service.getString(R.string.percent, v) },
                    onChange = { v ->
                        // Facilita volver exactamente al volumen normal.
                        val snapped = if (v in 95..105) VolumeStore.DEFAULT else v
                        AppVolumeEngine.setVolume(service, pkg, snapped)
                        snapped
                    },
                    onStop = { it.value = store.get(pkg) },
                )
            }
            if (appColumnsLayout.getChildAt(index) !== column.view) {
                appColumnsLayout.removeView(column.view)
                appColumnsLayout.addView(column.view, index)
            }
            column.set(store.get(pkg))
        }
    }

    private fun setMediaVolume(value: Int): Int {
        if (guard.exceeds(value)) {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, guard.limit, 0)
            prompt.visibility = View.VISIBLE
            return guard.limit
        }
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0)
        return value
    }

    private fun hidePrompt() {
        prompt.visibility = View.GONE
        refresh()
        scheduleHide()
    }

    private fun cycleRingerMode() {
        val next = when (audio.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
            // Silencio activa "No molestar" y exige acceso a Modos; sin él se alterna sonido/vibración.
            AudioManager.RINGER_MODE_VIBRATE ->
                if (RingerAccess.granted(service)) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_NORMAL
            else -> AudioManager.RINGER_MODE_NORMAL
        }
        try {
            audio.ringerMode = next
        } catch (e: SecurityException) {
            // El permiso se retiró justo ahora; el aviso de la app explica cómo concederlo.
        }
        refresh()
        scheduleHide()
    }

    private fun setExpanded(value: Boolean) {
        expanded = value
        val visibility = if (value) View.VISIBLE else View.GONE
        expandedOnly.forEach { it.visibility = visibility }
        expandButton.setImageResource(if (value) R.drawable.ic_chevron_right else R.drawable.ic_chevron_left)
        expandButton.contentDescription =
            service.getString(if (value) R.string.panel_collapse else R.string.panel_expand)
        refresh()
        scheduleHide()
    }

    private fun startActivity(intent: Intent) {
        service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun scheduleHide() {
        handler.removeCallbacks(hideRunnable)
        val delay = if (expanded || prompt.visibility == View.VISIBLE) LONG_HIDE_DELAY_MS else HIDE_DELAY_MS
        handler.postDelayed(hideRunnable, delay)
    }

    /**
     * Una columna del panel: porcentaje arriba y barra vertical. Ancha con el icono dentro,
     * o fina con el icono de la app debajo si se pasa [appIcon].
     */
    private inner class Column(
        parent: LinearLayout,
        icon: Drawable?,
        appIcon: Drawable? = null,
        iconTinted: Boolean,
        description: CharSequence,
        min: Int,
        max: Int,
        mark: Int? = null,
        private val label: (Int) -> String,
        /** Aplica el valor y devuelve el que debe mostrarse. */
        onChange: (Int) -> Int,
        /** Al soltar: deja la barra en el valor real. */
        onStop: (PillSlider) -> Unit,
    ) {
        val view: View = inflater.inflate(R.layout.panel_column, parent, false)
        private val valueText = view.findViewById<TextView>(R.id.value)
        private val slider = view.findViewById<PillSlider>(R.id.slider)

        init {
            val thin = appIcon != null
            // Ancho fijo para el porcentaje (el del texto más largo posible): si no, la columna
            // se ensancha y encoge al pasar de "70 %" a "100 %".
            valueText.minWidth = valueText.paint.measureText(label(max)).roundToInt() + px(2f)
            valueText.gravity = Gravity.CENTER_HORIZONTAL
            slider.layoutParams = slider.layoutParams.apply {
                width = px(if (thin) PanelDimens.APP_WIDTH else PanelDimens.MAIN_WIDTH)
                height = px(if (thin) PanelDimens.APP_HEIGHT else PanelDimens.MAIN_HEIGHT)
            }
            if (thin) {
                view.findViewById<ImageView>(R.id.app_icon).apply {
                    setImageDrawable(appIcon)
                    layoutParams = layoutParams.apply { width = px(PanelDimens.APP_ICON); height = width }
                    visibility = View.VISIBLE
                }
                // Menos aire entre barras finas.
                view.setPaddingRelative(px(3f), view.paddingTop, px(3f), view.paddingBottom)
            }
            slider.icon = icon
            slider.iconTinted = iconTinted
            slider.contentDescription = description
            slider.min = min
            slider.max = max
            slider.markValue = mark
            slider.listener = object : PillSlider.Listener {
                override fun onStart() {
                    dragging = true
                    handler.removeCallbacks(hideRunnable)
                }

                override fun onChange(value: Int) {
                    valueText.text = label(onChange(value))
                }

                override fun onStop() {
                    dragging = false
                    onStop(slider)
                    valueText.text = label(slider.value)
                    scheduleHide()
                }
            }
            parent.addView(view)
        }

        fun set(value: Int) {
            slider.value = value
            valueText.text = label(slider.value)
        }
    }

    private companion object {
        const val HIDE_DELAY_MS = 3000L
        const val LONG_HIDE_DELAY_MS = 8000L
    }
}
