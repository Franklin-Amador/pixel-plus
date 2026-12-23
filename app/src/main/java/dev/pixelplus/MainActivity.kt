package dev.pixelplus

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import dev.pixelplus.FeatureActivity.Feature
import dev.pixelplus.appvolume.AppVolumeEngine
import dev.pixelplus.appvolume.AppVolumeService
import dev.pixelplus.appvolume.AudioOutput
import dev.pixelplus.appvolume.Output
import dev.pixelplus.appvolume.VolumeStore
import dev.pixelplus.volumepanel.PillSlider
import dev.pixelplus.volumepanel.RingerAccess
import dev.pixelplus.volumepanel.VolumeKeyService

/**
 * Pantalla principal: estado general arriba, el mezclador (lo que se usa a diario)
 * y la lista de funciones, cada una con su detalle en [FeatureActivity].
 */
class MainActivity : Activity() {

    private lateinit var store: VolumeStore
    private lateinit var serviceSwitch: Switch
    private lateinit var appList: LinearLayout
    private lateinit var savedList: LinearLayout
    private lateinit var savedToggle: TextView
    private lateinit var emptyHint: TextView

    /** Filas ya creadas, por paquete, para no reconstruirlas mientras se arrastra un deslizador. */
    private val rows = HashMap<String, Row>()

    private var savedExpanded = false

    private val engineListener = AppVolumeEngine.Listener { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        store = VolumeStore(this)
        serviceSwitch = findViewById(R.id.service_switch)
        appList = findViewById(R.id.app_list)
        savedList = findViewById(R.id.saved_list)
        savedToggle = findViewById(R.id.saved_toggle)
        emptyHint = findViewById(R.id.empty_hint)

        val version = packageManager.getPackageInfo(packageName, 0).versionName
        findViewById<TextView>(R.id.version).text = getString(R.string.version, version)

        serviceSwitch.isChecked = AppVolumeService.isEnabled(this)
        serviceSwitch.setOnCheckedChangeListener { _, checked ->
            AppVolumeService.setEnabled(this, checked)
            render()
        }

        savedToggle.setOnClickListener {
            savedExpanded = !savedExpanded
            render()
        }

        bindFeature(R.id.feature_mixer, Feature.MIXER, R.drawable.ic_volume, R.string.title_app_volume, R.string.feature_mixer_sub)
        bindFeature(R.id.feature_panel, Feature.PANEL, R.drawable.ic_speaker, R.string.title_volume_panel, R.string.feature_panel_sub)
        bindFeature(R.id.feature_screenshot, Feature.SCREENSHOT, R.drawable.ic_screenshot, R.string.title_screenshot, R.string.feature_screenshot_sub)
        bindFeature(R.id.feature_lock, Feature.LOCK, R.drawable.ic_lock, R.string.lock_label, R.string.feature_lock_sub)

        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
    }

    override fun onStart() {
        super.onStart()
        forgetUninstalled()
        AppVolumeEngine.addListener(engineListener)
        AppVolumeService.ensureRunning(this)
        // Por si el permiso DUMP se concedió por ADB mientras la app estaba cerrada.
        AppVolumeEngine.rescan()
        render()
    }

    override fun onStop() {
        AppVolumeEngine.removeListener(engineListener)
        super.onStop()
    }

    /** Borra los volúmenes guardados de apps que ya no están instaladas. */
    private fun forgetUninstalled() {
        store.customized()
            .filter { pkg -> runCatching { packageManager.getApplicationInfo(pkg, 0) }.isFailure }
            .forEach { pkg ->
                rows.remove(pkg)?.let { (it.view.parent as? LinearLayout)?.removeView(it.view) }
                store.clear(pkg)
            }
    }

    private fun bindFeature(id: Int, feature: Feature, icon: Int, title: Int, subtitle: Int) {
        val row = findViewById<View>(id)
        row.findViewById<ImageView>(R.id.feature_icon).setImageResource(icon)
        row.findViewById<TextView>(R.id.feature_title).setText(title)
        row.findViewById<TextView>(R.id.feature_subtitle).setText(subtitle)
        row.setOnClickListener { FeatureActivity.open(this, feature) }
    }

    private fun render() {
        renderStatus()

        val active = AppVolumeEngine.activeApps.keys
        val playing = AppVolumeEngine.playingApps
        val packages = (active + store.customized()).filter { it != packageName }

        rows.keys.filter { it !in packages }.forEach { pkg ->
            val view = rows.remove(pkg)!!.view
            (view.parent as? LinearLayout)?.removeView(view)
        }
        val sorted = packages
            .map { pkg -> rows.getOrPut(pkg) { createRow(pkg) } }
            .sortedWith(compareBy<Row>({ it.pkg !in playing }, { it.pkg !in active }, { it.label.lowercase() }))

        // Arriba lo que tiene sesión de audio ahora; abajo, plegado, lo que solo tiene un volumen guardado.
        val (current, saved) = sorted.partition { it.pkg in active }
        current.forEach { row ->
            row.status.setText(if (row.pkg in playing) R.string.status_playing else R.string.status_paused)
        }
        saved.forEach { it.status.setText(R.string.status_idle) }
        place(appList, current)
        place(savedList, saved)
        sorted.forEach { it.refresh() }

        emptyHint.visibility = if (current.isEmpty()) View.VISIBLE else View.GONE
        emptyHint.setText(if (AppVolumeEngine.running) R.string.empty_running else R.string.empty_stopped)

        savedToggle.visibility = if (saved.isEmpty()) View.GONE else View.VISIBLE
        savedToggle.text = getString(R.string.section_saved, saved.size)
        savedToggle.setCompoundDrawablesRelativeWithIntrinsicBounds(
            0, 0, if (savedExpanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more, 0
        )
        savedList.visibility = if (savedExpanded && saved.isNotEmpty()) View.VISIBLE else View.GONE
    }

    /** Coloca las filas en [list] en ese orden, moviéndolas solo si hace falta. */
    private fun place(list: LinearLayout, ordered: List<Row>) {
        ordered.forEachIndexed { index, row ->
            if (list.getChildAt(index) !== row.view) {
                (row.view.parent as? LinearLayout)?.removeView(row.view)
                list.addView(row.view, index)
            }
        }
    }

    private fun renderStatus() {
        val banner = findViewById<View>(R.id.status_banner)
        val icon = findViewById<ImageView>(R.id.status_icon)
        val text = findViewById<TextView>(R.id.status_text)

        val (background, foreground) = when {
            !VolumeKeyService.running -> {
                icon.setImageResource(R.drawable.ic_warning)
                text.setText(R.string.status_no_accessibility)
                banner.setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                R.color.banner_warn to R.color.on_banner_warn
            }
            !RingerAccess.granted(this) -> {
                icon.setImageResource(R.drawable.ic_info)
                text.setText(R.string.status_no_ringer_access)
                banner.setOnClickListener { RingerAccess.openSettings(this) }
                R.color.banner_info to R.color.on_banner_info
            }
            !AppVolumeEngine.hasDumpPermission(this) -> {
                icon.setImageResource(R.drawable.ic_info)
                text.setText(R.string.status_basic)
                banner.setOnClickListener { FeatureActivity.open(this, Feature.MIXER) }
                R.color.banner_info to R.color.on_banner_info
            }
            else -> {
                icon.setImageResource(R.drawable.ic_check_circle)
                text.setText(R.string.status_ok)
                banner.setOnClickListener(null)
                banner.isClickable = false
                R.color.banner_ok to R.color.on_banner_ok
            }
        }
        banner.backgroundTintList = getColorStateList(background)
        icon.imageTintList = getColorStateList(foreground)
        text.setTextColor(getColor(foreground))
    }

    private fun createRow(pkg: String): Row {
        val view = layoutInflater.inflate(R.layout.row_app, appList, false)
        val (label, icon) = appInfo(pkg)
        view.findViewById<ImageView>(R.id.icon).setImageDrawable(icon)
        view.findViewById<TextView>(R.id.label).text = label
        val percentText = view.findViewById<TextView>(R.id.percent)
        val slider = view.findViewById<PillSlider>(R.id.seek)
        val outputChip = view.findViewById<TextView>(R.id.output)

        val audio = getSystemService(AudioManager::class.java)
        // Salida cuyo volumen edita la barra; empieza en la que suena ahora.
        var profile = AudioOutput.current(audio)
        var activeOutput = profile
        var touching = false
        fun showProfile() {
            outputChip.setText(if (profile == Output.HEADPHONES) R.string.output_headphones else R.string.output_speaker)
            outputChip.setCompoundDrawablesRelativeWithIntrinsicBounds(
                if (profile == Output.HEADPHONES) R.drawable.ic_headphones else R.drawable.ic_speaker, 0, 0, 0
            )
            slider.value = store.get(pkg, profile)
            percentText.text = getString(R.string.percent, slider.value)
        }

        slider.contentDescription = label
        slider.max = VolumeStore.MAX
        // Punto en el 100 %: el volumen normal de la app.
        slider.markValue = VolumeStore.DEFAULT
        showProfile()
        outputChip.setOnClickListener {
            profile = if (profile == Output.HEADPHONES) Output.SPEAKER else Output.HEADPHONES
            showProfile()
        }
        slider.listener = object : PillSlider.Listener {
            override fun onStart() {
                touching = true
            }

            override fun onChange(value: Int) {
                // Facilita volver exactamente al volumen normal.
                val percent = if (value in 95..105) VolumeStore.DEFAULT else value
                percentText.text = getString(R.string.percent, percent)
                AppVolumeEngine.setVolume(this@MainActivity, pkg, percent, profile)
            }

            override fun onStop() {
                touching = false
                slider.value = store.get(pkg, profile)
            }
        }
        // Vuelve a leer lo guardado (lo cambiado desde el panel) y sigue a la salida activa si cambia.
        val refresh = {
            if (!touching) {
                val now = AudioOutput.current(audio)
                if (now != activeOutput) {
                    activeOutput = now
                    profile = now
                }
                showProfile()
            }
        }
        // Pulsación larga en la tarjeta: vuelve al volumen normal de la app en la salida que se edita.
        view.setOnLongClickListener {
            AppVolumeEngine.setVolume(this, pkg, VolumeStore.DEFAULT, profile)
            slider.value = VolumeStore.DEFAULT
            percentText.text = getString(R.string.percent, VolumeStore.DEFAULT)
            Toast.makeText(this, getString(R.string.reset_done, label), Toast.LENGTH_SHORT).show()
            render()
            true
        }
        return Row(pkg, label, view, view.findViewById(R.id.status), refresh)
    }

    private fun appInfo(pkg: String): Pair<String, Drawable?> = try {
        val info = packageManager.getApplicationInfo(pkg, 0)
        packageManager.getApplicationLabel(info).toString() to packageManager.getApplicationIcon(info)
    } catch (e: PackageManager.NameNotFoundException) {
        pkg to null
    }

    private class Row(val pkg: String, val label: String, val view: View, val status: TextView, val refresh: () -> Unit)
}
