package com.windroid.engine

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View

/**
 * "Show touches" for recording tutorials: a circle under every finger, fading out after it lifts.
 * Draws only; touches pass through to the program.
 */
class TouchCirclesView(context: Context) : View(context) {
    private class Touch(var x: Float, var y: Float, var upAt: Long = 0)

    private val touches = HashMap<Int, Touch>()
    private val fading = ArrayList<Touch>()
    private val radius = 26 * resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(90, 255, 255, 255); style = Paint.Style.FILL }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 2, 136, 209); style = Paint.Style.STROKE; strokeWidth = 3 * resources.displayMetrics.density
    }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onTouchEvent(event: MotionEvent) = false

    /** Fed with every touch the activity receives. */
    fun track(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                touches[e.getPointerId(i)] = Touch(e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) touches[e.getPointerId(i)]?.let { it.x = e.getX(i); it.y = e.getY(i) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                touches.remove(e.getPointerId(e.actionIndex))?.let { it.upAt = SystemClock.uptimeMillis(); fading += it }
            }
            MotionEvent.ACTION_CANCEL -> { touches.values.forEach { it.upAt = SystemClock.uptimeMillis(); fading += it }; touches.clear() }
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        for (t in touches.values) draw(canvas, t, 1f)
        val it = fading.iterator()
        while (it.hasNext()) {
            val t = it.next()
            val a = 1f - (now - t.upAt) / FADE_MS.toFloat()
            if (a <= 0f) it.remove() else draw(canvas, t, a)
        }
        if (fading.isNotEmpty()) postInvalidateOnAnimation()
    }

    private fun draw(canvas: Canvas, t: Touch, alpha: Float) {
        fill.alpha = (90 * alpha).toInt()
        ring.alpha = (220 * alpha).toInt()
        canvas.drawCircle(t.x, t.y, radius, fill)
        canvas.drawCircle(t.x, t.y, radius, ring)
    }

    companion object { private const val FADE_MS = 350L }
}
