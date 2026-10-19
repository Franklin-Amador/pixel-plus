package dev.pixelplus.screenshot

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.widget.Toast
import dev.pixelplus.R
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Captura la pantalla y abre directamente el menú de compartir, sin guardar nada en la galería.
 * La imagen vive en la caché privada de la app; las de hace más de 10 minutos se borran en la siguiente captura.
 */
object ScreenshotSharer {
    private const val TAG = "Screenshot"
    /** Tiempo para que se cierre el panel de notificaciones antes de capturar. */
    private const val SHADE_CLOSE_DELAY_MS = 600L
    /** Cuánto se guarda cada captura antes de borrarla en la siguiente. */
    private const val KEEP_MS = 10 * 60 * 1000L
    private val NAME_FORMAT = DateTimeFormatter.ofPattern("'Captura_'yyyyMMdd_HHmmss'.png'")

    private val mainHandler = Handler(Looper.getMainLooper())

    fun captureAndShare(service: AccessibilityService) {
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        mainHandler.postDelayed({ capture(service) }, SHADE_CLOSE_DELAY_MS)
    }

    private fun capture(service: AccessibilityService) {
        service.takeScreenshot(
            Display.DEFAULT_DISPLAY,
            service.mainExecutor,
            object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                    val buffer = result.hardwareBuffer
                    val hardware = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                    val bitmap = hardware?.copy(Bitmap.Config.ARGB_8888, false)
                    hardware?.recycle()
                    buffer.close()
                    if (bitmap == null) return fail(service, -1)
                    // Comprimir una captura completa lleva unos cientos de ms: fuera del hilo principal.
                    Thread {
                        val file = save(service, bitmap)
                        mainHandler.post { share(service, file) }
                    }.start()
                }

                override fun onFailure(errorCode: Int) = fail(service, errorCode)
            },
        )
    }

    private fun save(service: AccessibilityService, bitmap: Bitmap): File {
        val dir = ScreenshotProvider.directory(service).apply { mkdirs() }
        // No se borran las recientes: la app con la que se compartió puede seguir leyéndolas (p. ej. subiéndolas).
        val cutoff = System.currentTimeMillis() - KEEP_MS
        dir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
        val file = File(dir, LocalDateTime.now().format(NAME_FORMAT))
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return file
    }

    private fun share(service: AccessibilityService, file: File) {
        val uri = ScreenshotProvider.uriFor(file)
        val send = Intent(Intent.ACTION_SEND)
            .setType(ScreenshotProvider.MIME_TYPE)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // ClipData permite que el menú de compartir muestre la vista previa de la captura.
        send.clipData = ClipData.newRawUri(file.name, uri)
        service.startActivity(
            Intent.createChooser(send, null)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    }

    private fun fail(service: AccessibilityService, errorCode: Int) {
        Log.w(TAG, "Captura fallida: $errorCode")
        Toast.makeText(service, R.string.screenshot_failed, Toast.LENGTH_SHORT).show()
    }
}
