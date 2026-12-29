package com.animelayer.translator

import android.content.Context
import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View

class OverlayView(context: Context, box: Rect, value: String, prefs: Prefs) : View(context) {
    private val density = resources.displayMetrics.density
    private val manga = prefs.manga
    private val pad = ((if (manga) prefs.padding else 3f) * density).toInt()
    val boxWidth = maxOf(box.width(), (64 * density).toInt())
    private val text = fit(value, prefs, box.height() - 2 * pad)
    val boxHeight = maxOf(box.height(), text.height + 2 * pad)

    private fun fit(value: String, prefs: Prefs, height: Int): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (manga) Color.BLACK else Color.WHITE
            if (manga && prefs.comic) typeface = resources.getFont(R.font.comic_neue)
        }
        var size = prefs.textSize * density
        while (true) {
            paint.textSize = size
            val result = StaticLayout.Builder.obtain(value, 0, value.length, paint, boxWidth - 2 * pad)
                .setAlignment(if (manga && prefs.center) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, if (manga) prefs.spacing else 1f)
                .build()
            size -= density
            if (result.height <= height || size < 9 * density) return result
        }
    }

    override fun onDraw(canvas: Canvas) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (manga) Color.WHITE else Color.BLACK }
        val radius = (if (manga) 10 else 2) * density
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, fill)
        canvas.translate(pad.toFloat(), if (manga) (height - text.height) / 2f else pad.toFloat())
        text.draw(canvas)
    }
}
