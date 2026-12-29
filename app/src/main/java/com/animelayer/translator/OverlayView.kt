package com.animelayer.translator

import android.content.Context
import android.graphics.*
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View

class OverlayView(context: Context, private val items: List<Pair<Rect, String>>, private val maxText: Float) : View(context) {
    private val background = Paint().apply { color = Color.BLACK }
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val origin = IntArray(2)

    override fun onDraw(canvas: Canvas) {
        getLocationOnScreen(origin)
        canvas.translate(-origin[0].toFloat(), -origin[1].toFloat())
        val density = resources.displayMetrics.density
        for ((box, value) in items) {
            val width = maxOf(box.width(), (80 * density).toInt())
            var size = maxText * density
            var layout: StaticLayout
            do {
                text.textSize = size
                layout = StaticLayout.Builder.obtain(value, 0, value.length, text, width).build()
                size -= density
            } while (layout.height > box.height() && size >= 10 * density)
            val height = maxOf(box.height(), layout.height)
            canvas.drawRect(box.left.toFloat(), box.top.toFloat(), (box.left + width).toFloat(), (box.top + height).toFloat(), background)
            canvas.save()
            canvas.translate(box.left.toFloat(), box.top.toFloat())
            layout.draw(canvas)
            canvas.restore()
        }
    }
}
