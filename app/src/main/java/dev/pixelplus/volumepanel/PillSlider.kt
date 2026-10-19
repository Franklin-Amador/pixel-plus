package dev.pixelplus.volumepanel

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.widget.SeekBar
import dev.pixelplus.R
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Deslizador al estilo del panel de volumen de Android 17 (Material 3 Expressive):
 * relleno y riel separados por una agarradera que sobresale del ancho de la barra.
 * Vertical u horizontal (atributo `android:orientation`). Si se define [markValue],
 * dibuja un punto en esa posición (p. ej. el 100 % de una app). Si se define [icon], lo dibuja
 * dentro de la barra junto al mínimo, como el panel del sistema.
 *
 * En horizontal no se adueña del toque hasta que el gesto es claramente horizontal,
 * para no estorbar al desplazarse por una lista vertical.
 *
 * Movimiento suave: al arrastrar, la barra sigue al dedo sin saltos aunque el valor vaya por
 * pasos (el volumen multimedia solo tiene 25), y los cambios desde fuera se animan. Si hay pocos
 * pasos, cada uno da un toque de vibración al arrastrar.
 */
class PillSlider @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    interface Listener {
        fun onStart() {}
        fun onChange(value: Int) {}
        fun onStop() {}
    }

    var min = 0
    var max = 100
    var markValue: Int? = null

    /** Icono dentro de la barra; si [iconTinted], cambia de color según quede sobre el relleno o el riel. */
    var icon: Drawable? = null
        set(d) {
            field = d?.mutate()
            invalidate()
        }
    var iconTinted = true
    var listener: Listener? = null

    var value = 0
        set(v) {
            field = v.coerceIn(min, max)
            // Mientras el dedo arrastra, la barra sigue al dedo; si no, se desliza hasta el valor.
            if (fingerFraction == null) slideTo(fraction(field))
        }

    /** Posición dibujada (0–1). Va detrás de [value] con una animación corta. */
    private var shown = 0f
    /** Posición del dedo mientras arrastra, sin redondear al paso. */
    private var fingerFraction: Float? = null
    private var animator: ValueAnimator? = null

    private val vertical =
        attrs?.getAttributeIntValue(ANDROID_NS, "orientation", VERTICAL) != HORIZONTAL

    private val trackPaint = paint(R.color.slider_track)
    private val fillPaint = paint(R.color.slider_fill)
    private val markPaint = paint(R.color.slider_mark)
    private val iconOnFill = context.getColor(R.color.slider_on_fill)
    private val iconOnTrack = context.getColor(R.color.panel_on_surface)
    private val density = resources.displayMetrics.density
    private val markRadius = 3 * density
    /** Lo que la agarradera sobresale a cada lado de la barra. */
    private val overhang = 6 * density
    private val handleThickness = 4 * density
    /** Espacio entre la agarradera y el relleno o el riel. */
    private val gap = 4 * density
    /** Esquinas junto a la agarradera. */
    private val innerRadius = 4 * density
    private val iconSize = 24 * density
    /** Distancia del icono al extremo del mínimo. */
    private val iconInset = 14 * density
    private val path = Path()
    private val rect = RectF()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var downX = 0f
    private var downY = 0f
    private var dragging = false

    init {
        isFocusable = true
        isClickable = true
    }

    private val length get() = (if (vertical) height else width).toFloat()

    /** Centro de la agarradera a lo largo de la barra para un valor dado. */
    private fun position(v: Int) = positionOf(fraction(v))

    private fun positionOf(f: Float) = handleThickness / 2 + f * (length - handleThickness)

    /** Vibración por paso solo si son pocos (volúmenes del sistema), no en el 0–200 % de las apps. */
    private val tickSteps get() = max - min in 2..MAX_TICK_STEPS

    private fun slideTo(target: Float) {
        animator?.cancel()
        if (!isAttachedToWindow || !isLaidOut) {
            shown = target
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(shown, target).apply {
            duration = SLIDE_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { shown = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val thickness = (if (vertical) width else height) - 2 * overhang
        // Esquinas suaves en los extremos, como el panel de Android 17 (no una píldora completa).
        val outerRadius = thickness * 0.3f
        val handle = positionOf(shown)
        val handleEdge = handleThickness / 2 + gap

        drawSegment(canvas, 0f, handle - handleEdge, outerRadius, innerRadius, fillPaint)
        drawSegment(canvas, handle + handleEdge, length, innerRadius, outerRadius, trackPaint)
        markValue?.let {
            val mark = position(it)
            if (abs(mark - handle) > handleEdge + markRadius) {
                val across = (if (vertical) width else height) / 2f
                if (vertical) canvas.drawCircle(across, height - mark, markRadius, markPaint)
                else canvas.drawCircle(mark, across, markRadius, markPaint)
            }
        }

        icon?.let { drawIcon(canvas, it, handle - handleEdge) }

        // La agarradera ocupa todo el ancho de la vista, más que la barra.
        val half = handleThickness / 2
        if (vertical) rect.set(0f, height - handle - half, width.toFloat(), height - handle + half)
        else rect.set(handle - half, 0f, handle + half, height.toFloat())
        canvas.drawRoundRect(rect, half, half, fillPaint)
    }

    private fun drawIcon(canvas: Canvas, d: Drawable, fillEnd: Float) {
        val size = iconSize.toInt()
        val along = (iconInset + iconSize / 2).toInt()
        val across = (if (vertical) width else height) / 2
        if (vertical) d.setBounds(across - size / 2, height - along - size / 2, across + size / 2, height - along + size / 2)
        else d.setBounds(along - size / 2, across - size / 2, along + size / 2, across + size / 2)
        if (iconTinted) d.setTint(if (fillEnd >= along + size / 2) iconOnFill else iconOnTrack)
        d.draw(canvas)
    }

    /**
     * Tramo de la barra entre [start] y [end], medidos desde el mínimo, con [startRadius]
     * en la esquina del lado del mínimo y [endRadius] en la del otro lado.
     */
    private fun drawSegment(canvas: Canvas, start: Float, end: Float, startRadius: Float, endRadius: Float, paint: Paint) {
        val size = end - start
        if (size <= 0f) return
        val r1 = startRadius.coerceAtMost(size / 2)
        val r2 = endRadius.coerceAtMost(size / 2)
        val radii = if (vertical) {
            rect.set(overhang, height - end, width - overhang, height - start)
            floatArrayOf(r2, r2, r2, r2, r1, r1, r1, r1)
        } else {
            rect.set(start, overhang, end, height - overhang)
            floatArrayOf(r1, r1, r2, r2, r2, r2, r1, r1)
        }
        path.reset()
        path.addRoundRect(rect, radii, Path.Direction.CW)
        canvas.drawPath(path, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                dragging = false
                if (vertical) startDrag(event)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) {
                    val dx = abs(event.x - downX)
                    if (dx > touchSlop && dx > abs(event.y - downY)) startDrag(event)
                }
                if (dragging) updateFromTouch(event)
            }
            MotionEvent.ACTION_UP -> {
                // Un toque sin arrastrar también fija el valor.
                if (!dragging) startDrag(event)
                performClick()
                endDrag()
                listener?.onStop()
            }
            MotionEvent.ACTION_CANCEL -> {
                val was = dragging
                endDrag()
                if (was) listener?.onStop()
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    /** Al soltar, la barra se acomoda en el paso real. */
    private fun endDrag() {
        dragging = false
        if (fingerFraction != null) {
            fingerFraction = null
            slideTo(fraction(value))
        }
    }

    private fun startDrag(event: MotionEvent) {
        dragging = true
        animator?.cancel()
        parent?.requestDisallowInterceptTouchEvent(true)
        listener?.onStart()
        updateFromTouch(event)
    }

    private fun updateFromTouch(event: MotionEvent) {
        val along = if (vertical) height - event.y else event.x
        val f = ((along - handleThickness / 2) / (length - handleThickness).coerceAtLeast(1f)).coerceIn(0f, 1f)
        fingerFraction = f
        shown = f
        invalidate()
        setFromUser((min + f * (max - min)).roundToInt())
    }

    private fun setFromUser(v: Int) {
        val clamped = v.coerceIn(min, max)
        if (clamped == value) return
        value = clamped
        // Un toque leve por grada, como el panel del sistema.
        if (tickSteps) performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
        listener?.onChange(clamped)
    }

    private fun fraction(v: Int) = if (max == min) 0f else (v - min).toFloat() / (max - min)

    private fun paint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = context.getColor(color) }

    // Accesibilidad: se anuncia como un SeekBar y admite subir/bajar con gestos de TalkBack.
    override fun getAccessibilityClassName(): CharSequence = SeekBar::class.java.name

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo(
            AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, min.toFloat(), max.toFloat(), value.toFloat()
        )
        if (value < max) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        if (value > min) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        val step = ((max - min) / 20).coerceAtLeast(1)
        return when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> { setFromUser(value + step); true }
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> { setFromUser(value - step); true }
            else -> super.performAccessibilityAction(action, arguments)
        }
    }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
        const val HORIZONTAL = 0
        const val VERTICAL = 1
        const val MAX_TICK_STEPS = 40
        const val SLIDE_MS = 140L
    }
}
