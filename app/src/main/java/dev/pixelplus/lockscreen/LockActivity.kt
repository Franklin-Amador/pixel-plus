package dev.pixelplus.lockscreen

import android.app.Activity
import android.os.Bundle
import dev.pixelplus.FeatureActivity
import dev.pixelplus.volumepanel.VolumeKeyService

/**
 * Acceso directo "Bloquear pantalla", pensado para asignarlo a Quick Tap
 * (doble toque en la parte trasera). No muestra nada: bloquea y se cierra.
 *
 * Bloquea igual que el botón de encendido, así que la huella sigue sirviendo para desbloquear.
 */
class LockActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val service = VolumeKeyService.instance
        if (service != null) {
            service.lockScreen()
        } else {
            // Sin el servicio de accesibilidad no se puede bloquear: se abre la explicación de la función,
            // que avisa del permiso y lleva a activarlo.
            FeatureActivity.open(this, FeatureActivity.Feature.LOCK)
        }
        finish()
    }
}
