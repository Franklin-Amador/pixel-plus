package dev.pixelplus

import android.app.Activity
import android.app.AlertDialog
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.TextView
import dev.pixelplus.appvolume.AppVolumeEngine
import dev.pixelplus.screenshot.ScreenshotTile
import dev.pixelplus.volumepanel.BarSize
import dev.pixelplus.volumepanel.KeyExclusions
import dev.pixelplus.volumepanel.RingerAccess
import dev.pixelplus.volumepanel.VolumeKeyService

/** Detalle de una función: qué hace, cómo configurarla y su estado. */
class FeatureActivity : Activity() {

    enum class Feature { MIXER, PANEL, SCREENSHOT, LOCK }

    private lateinit var feature: Feature

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_feature)
        feature = Feature.valueOf(intent.getStringExtra(EXTRA_FEATURE) ?: Feature.MIXER.name)

        findViewById<View>(R.id.back).setOnClickListener { finish() }
        findViewById<View>(R.id.warning).setOnClickListener { openAccessibilitySettings() }
        findViewById<TextView>(R.id.title).setText(
            when (feature) {
                Feature.MIXER -> R.string.title_app_volume
                Feature.PANEL -> R.string.title_volume_panel
                Feature.SCREENSHOT -> R.string.title_screenshot
                Feature.LOCK -> R.string.title_lock
            }
        )

        val action = findViewById<Button>(R.id.action)
        when (feature) {
            Feature.SCREENSHOT -> {
                action.setText(R.string.screenshot_add_tile)
                action.setOnClickListener { addScreenshotTile() }
                action.visibility = View.VISIBLE
            }
            else -> Unit
        }
    }

    override fun onResume() {
        super.onResume()
        // Se refresca al volver de Ajustes, por si se activó algo allí.
        // El panel ya explica el permiso en su texto; captura y bloqueo dependen de él sin decirlo.
        val needsWarning = feature == Feature.SCREENSHOT || feature == Feature.LOCK
        findViewById<View>(R.id.warning).visibility =
            if (needsWarning && !VolumeKeyService.running) View.VISIBLE else View.GONE

        findViewById<TextView>(R.id.body).text = when (feature) {
            // Primero qué es la barra de 0 a 200 %, luego qué apps se detectan y cómo restablecer.
            Feature.MIXER ->
                getString(R.string.app_volume_explained) + "\n\n" +
                    (if (AppVolumeEngine.hasDumpPermission(this)) getString(R.string.mode_full)
                    else getString(R.string.mode_basic, packageName)) +
                    "\n\n" + getString(R.string.mixer_reset_hint)
            Feature.PANEL -> when {
                !VolumeKeyService.running -> getString(R.string.panel_off)
                !RingerAccess.granted(this) -> getString(R.string.panel_on) + "\n\n" + getString(R.string.panel_no_ringer_access)
                else -> getString(R.string.panel_on)
            }
            Feature.SCREENSHOT -> getString(R.string.screenshot_info)
            Feature.LOCK -> getString(R.string.lock_info)
        }
        when (feature) {
            Feature.PANEL -> {
                bindPanelAction()
                bindExclusions()
                bindBarSize()
            }
            Feature.LOCK -> bindLockAction()
            else -> Unit
        }
    }

    /**
     * Bloquear con Quick Tap: el botón lleva a lo que falte, primero la accesibilidad y luego
     * los ajustes de Quick Tap. Las instrucciones siguen a la vista para que el usuario decida.
     */
    private fun bindLockAction() {
        val action = findViewById<Button>(R.id.action)
        if (!VolumeKeyService.running) {
            action.setText(R.string.panel_open_settings)
            action.setOnClickListener { openAccessibilitySettings() }
        } else {
            action.setText(R.string.lock_open_quick_tap)
            action.setOnClickListener { openQuickTapSettings() }
        }
        action.visibility = View.VISIBLE
    }

    /** Ajustes de Quick Tap del Pixel; si este teléfono no los tiene, los de Gestos o los generales. */
    private fun openQuickTapSettings() {
        val candidates = listOf(
            Intent(QUICK_TAP_SETTINGS),
            Intent(GESTURE_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        val intent = candidates.first { packageManager.resolveActivity(it, PackageManager.ResolveInfoFlags.of(0)) != null }
        startActivity(intent)
    }

    /** Tamaño de las barras del panel; al elegirlo se muestra el panel para verlo al momento. */
    private fun bindBarSize() {
        val button = findViewById<Button>(R.id.tertiary)
        button.text = getString(R.string.size_button, getString(BarSize.get(this).label))
        button.setOnClickListener {
            val sizes = BarSize.entries
            val current = sizes.indexOf(BarSize.get(this))
            AlertDialog.Builder(this)
                .setTitle(R.string.size_title)
                .setSingleChoiceItems(sizes.map { getString(it.label) }.toTypedArray(), current) { dialog, index ->
                    BarSize.set(this, sizes[index])
                    bindBarSize()
                    dialog.dismiss()
                    VolumeKeyService.instance?.previewPanel()
                }
                .setNegativeButton(R.string.safety_cancel, null)
                .show()
        }
        button.visibility = View.VISIBLE
    }

    /** Botón para elegir en qué apps los botones de volumen funcionan como siempre. */
    private fun bindExclusions() {
        val button = findViewById<Button>(R.id.secondary)
        button.text = getString(R.string.exclusions_button, KeyExclusions(this).selected().size)
        button.setOnClickListener { pickExclusions() }
        button.visibility = View.VISIBLE
    }

    private fun pickExclusions() {
        val exclusions = KeyExclusions(this)
        val selected = exclusions.selected().toMutableSet()
        val cameras = exclusions.cameraApps()
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        // Apps con icono en el lanzador, más las ya elegidas aunque no lo tengan.
        val apps = (packageManager.queryIntentActivities(launcher, PackageManager.ResolveInfoFlags.of(0))
            .map { it.activityInfo.packageName } + selected)
            .filter { it != packageName }
            .distinct()
            .mapNotNull { pkg ->
                runCatching { packageManager.getApplicationInfo(pkg, 0) }.getOrNull()
                    ?.let { pkg to packageManager.getApplicationLabel(it).toString() }
            }
            // Arriba las elegidas y las cámaras; luego el resto por nombre.
            .sortedWith(compareBy<Pair<String, String>>({ it.first !in selected }, { it.first !in cameras }, { it.second.lowercase() }))

        val labels = apps.map { (pkg, label) ->
            if (pkg in cameras) getString(R.string.exclusions_camera, label) else label
        }.toTypedArray()
        val checked = BooleanArray(apps.size) { apps[it].first in selected }

        AlertDialog.Builder(this)
            .setTitle(R.string.exclusions_title)
            .setMultiChoiceItems(labels, checked) { _, index, isChecked ->
                if (isChecked) selected += apps[index].first else selected -= apps[index].first
            }
            .setPositiveButton(R.string.exclusions_save) { _, _ ->
                exclusions.save(selected)
                bindExclusions()
            }
            .setNegativeButton(R.string.safety_cancel, null)
            .show()
    }

    /** El botón lleva al permiso que falte: primero accesibilidad, luego acceso a Modos. */
    private fun bindPanelAction() {
        val action = findViewById<Button>(R.id.action)
        when {
            !VolumeKeyService.running -> {
                action.setText(R.string.panel_open_settings)
                action.setOnClickListener { openAccessibilitySettings() }
            }
            !RingerAccess.granted(this) -> {
                action.setText(R.string.panel_allow_silent)
                action.setOnClickListener { RingerAccess.openSettings(this) }
            }
            else -> {
                action.setText(R.string.panel_open_settings)
                action.setOnClickListener { openAccessibilitySettings() }
            }
        }
        action.visibility = View.VISIBLE
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun addScreenshotTile() {
        // Diálogo del sistema para añadir el botón sin tener que editar los ajustes rápidos a mano.
        getSystemService(StatusBarManager::class.java).requestAddTileService(
            ComponentName(this, ScreenshotTile::class.java),
            getString(R.string.screenshot_tile_label),
            Icon.createWithResource(this, R.drawable.ic_screenshot),
            mainExecutor,
        ) {}
    }

    companion object {
        private const val EXTRA_FEATURE = "feature"
        /** Pantalla de Quick Tap en los Pixel (comprobado en el Pixel 8 Pro). */
        private const val QUICK_TAP_SETTINGS = "com.google.android.settings.gestures.QUICK_TAP_SETTINGS"
        private const val GESTURE_SETTINGS = "android.settings.GESTURE_SETTINGS"

        fun open(context: Context, feature: Feature) {
            context.startActivity(
                Intent(context, FeatureActivity::class.java).putExtra(EXTRA_FEATURE, feature.name)
            )
        }
    }
}
