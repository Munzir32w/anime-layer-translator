package com.animelayer.translator

import android.content.Context
import android.graphics.*
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View

class OverlayView(context: Context, box: Rect, value: String, maxText: Float) : View(context) {
    private val density = resources.displayMetrics.density
    val boxWidth = maxOf(box.width(), (80 * density).toInt())
    private val layout = fit(value, maxText * density, box.height())
    val boxHeight = maxOf(box.height(), layout.height)

    private fun fit(value: String, max: Float, height: Int): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        var size = max
        while (true) {
            paint.textSize = size
            val result = StaticLayout.Builder.obtain(value, 0, value.length, paint, boxWidth).build()
            size -= density
            if (result.height <= height || size < 10 * density) return result
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        layout.draw(canvas)
    }
}
