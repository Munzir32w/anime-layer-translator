package com.animelayer.translator

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import com.google.mlkit.vision.text.Text

// Merges OCR blocks of one speech bubble and widens the box into the surrounding white area.
fun bubbles(bitmap: Bitmap, blocks: List<Text.TextBlock>): List<Pair<Rect, String>> {
    val gap = bitmap.width / 45
    val groups = mutableListOf<Pair<Rect, MutableList<Text.TextBlock>>>()
    for (block in blocks) {
        val box = Rect(block.boundingBox!!)
        val parts = mutableListOf(block)
        while (true) {
            val wide = Rect(box).apply { inset(-gap, -gap) }
            val other = groups.firstOrNull { Rect.intersects(wide, it.first) } ?: break
            box.union(other.first)
            parts.addAll(other.second)
            groups.remove(other)
        }
        groups.add(box to parts)
    }
    return groups.map { (box, parts) ->
        val japanese = parts.any { p -> p.text.any { it in '\u3040'..'\u30ff' } }
        val vertical = parts.count { it.boundingBox!!.height() > it.boundingBox!!.width() } * 2 > parts.size
        val sorted = if (vertical) parts.sortedByDescending { it.boundingBox!!.right } else parts.sortedBy { it.boundingBox!!.top }
        val joiner = if (japanese) "" else " "
        grow(bitmap, box) to sorted.joinToString(joiner) { it.text.replace("\n", joiner) }
    }
}

private fun grow(bitmap: Bitmap, source: Rect): Rect {
    val box = Rect(source)
    if (!box.intersect(0, 0, bitmap.width, bitmap.height)) return source
    fun light(x: Int, y: Int) = bitmap.getPixel(x, y).let { Color.red(it) + Color.green(it) + Color.blue(it) > 660 }
    fun column(x: Int) = (box.top until box.bottom step 3).let { r -> r.count { light(x, it) } >= r.count() * 0.95 }
    fun row(y: Int) = (box.left until box.right step 3).let { r -> r.count { light(it, y) } >= r.count() * 0.95 }
    val maxX = maxOf(box.width(), bitmap.width / 14)
    val maxY = box.height() / 5
    val start = Rect(box)
    while (box.left > 0 && start.left - box.left < maxX && column(box.left - 1)) box.left--
    while (box.right < bitmap.width && box.right - start.right < maxX && column(box.right)) box.right++
    while (box.top > 0 && start.top - box.top < maxY && row(box.top - 1)) box.top--
    while (box.bottom < bitmap.height && box.bottom - start.bottom < maxY && row(box.bottom)) box.bottom++
    return box
}
