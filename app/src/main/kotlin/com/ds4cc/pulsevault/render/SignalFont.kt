package com.ds4cc.pulsevault.render

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/**
 * The game's own display face: single-stroke capitals with cut corners, like stencilled dial
 * markings. Glyphs live on a grid 4 wide and 6 tall, drawn as polylines "x,y x,y; x,y ...".
 */
object SignalFont {
    private const val GAP = 1.5f

    private class Glyph(val path: Path, val width: Float)

    private val glyphs = arrayOfNulls<Glyph>(128)

    init {
        def('A', "0,6 0,1.4 1.4,0 2.6,0 4,1.4 4,6;0,3.7 4,3.7")
        def('B', "0,0 2.9,0 3.8,0.9 3.8,2 2.9,2.9 0,2.9;2.9,2.9 4,3.9 4,5 3,6 0,6 0,0")
        def('C', "4,1.2 2.8,0 1.2,0 0,1.2 0,4.8 1.2,6 2.8,6 4,4.8")
        def('D', "0,0 2.4,0 4,1.6 4,4.4 2.4,6 0,6 0,0")
        def('E', "3.7,0 0,0 0,6 3.7,6;0,3 3,3", 3.7f)
        def('F', "3.7,0 0,0 0,6;0,3 3,3", 3.7f)
        def('G', "4,1.2 2.8,0 1.2,0 0,1.2 0,4.8 1.2,6 2.8,6 4,4.8 4,3.1 2.4,3.1")
        def('H', "0,0 0,6;4,0 4,6;0,3 4,3")
        def('I', "0,0 0,6", 0f)
        def('J', "3.6,0 3.6,4.8 2.4,6 1.2,6 0,4.8 0,4.3", 3.6f)
        def('K', "0,0 0,6;3.8,0 0,3.8;1.3,2.6 4,6")
        def('L', "0,0 0,6 3.5,6", 3.5f)
        def('M', "0,6 0,0 2.4,3.1 4.8,0 4.8,6", 4.8f)
        def('N', "0,6 0,0 4,6 4,0")
        def('O', "1.2,0 2.8,0 4,1.2 4,4.8 2.8,6 1.2,6 0,4.8 0,1.2 1.2,0")
        def('P', "0,6 0,0 2.8,0 4,1.1 4,2.4 2.8,3.5 0,3.5")
        def('Q', "1.2,0 2.8,0 4,1.2 4,4.8 2.8,6 1.2,6 0,4.8 0,1.2 1.2,0;2.6,4.4 4.2,6.2")
        def('R', "0,6 0,0 2.8,0 4,1.1 4,2.4 2.8,3.5 0,3.5;2.1,3.5 4,6")
        def('S', "3.9,1 2.9,0 1.1,0 0,1 0,2 1,3 3,3 4,4 4,5 2.9,6 1.1,6 0,5")
        def('T', "0,0 4,0;2,0 2,6")
        def('U', "0,0 0,4.8 1.2,6 2.8,6 4,4.8 4,0")
        def('V', "0,0 2.1,6 4.2,0", 4.2f)
        def('W', "0,0 1.3,6 2.7,1.8 4.1,6 5.4,0", 5.4f)
        def('X', "0,0 4,6;4,0 0,6")
        def('Y', "0,0 2,2.9 4,0;2,2.9 2,6")
        def('Z', "0,0 4,0 0,6 4,6")
        def('0', "1.2,0 2.8,0 4,1.2 4,4.8 2.8,6 1.2,6 0,4.8 0,1.2 1.2,0;2,2.8 2,3.2")
        def('1', "0,1.2 1.4,0 1.4,6", 1.4f)
        def('2', "0,1.1 1.1,0 2.9,0 4,1.1 4,2.2 0,6 4,6")
        def('3', "0,0.8 1,0 3,0 3.9,0.9 3.9,2 2.9,2.9 1.4,2.9;2.9,2.9 4,3.9 4,5 3,6 1,6 0,5.2")
        def('4', "3,6 3,0 0,4.2 4.2,4.2")
        def('5', "3.7,0 0.3,0 0,2.8 2.8,2.6 4,3.7 4,4.9 2.9,6 1,6 0,5.1")
        def('6', "4,1 2.9,0 1.2,0 0,1.2 0,4.8 1.2,6 2.8,6 4,4.8 4,3.8 2.8,2.7 0.4,2.7")
        def('7', "0,0 4,0 1.4,6")
        def('8', "1.1,0 2.9,0 3.7,0.8 3.7,1.9 2.8,2.8 4,4 4,5 3,6 1,6 0,5 0,4 1.2,2.8 0.3,1.9 0.3,0.8 1.1,0;1.2,2.8 2.8,2.8")
        def('9', "0,5 1.1,6 2.8,6 4,4.8 4,1.2 2.8,0 1.2,0 0,1.2 0,2.2 1.2,3.3 3.6,3.3")
        def('%', "0,6 4,0;0,1 1,0 1.6,0.6 0.6,1.6 0,1;2.4,5.4 3.4,4.4 4,5 3,6 2.4,5.4")
        def('.', "0,5.8 0,6", 0f)
        def('-', "0,3 2.6,3", 2.6f)
        def('+', "0,3 3,3;1.5,1.5 1.5,4.5", 3f)
        def('/', "0,6 2.8,0", 2.8f)
        def(':', "0,1.8 0,2;0,4.4 0,4.6", 0f)
        def('\'', "0,0 0,1.4", 0f)
        def('?', "0,1.1 1.1,0 2.9,0 4,1.1 4,2 2,3.5 2,4.2;2,5.8 2,6")
        def('!', "0,0 0,4;0,5.8 0,6", 0f)
    }

    private fun def(c: Char, strokes: String, width: Float = 4f) {
        val p = Path()
        for (s in strokes.split(';')) {
            var first = true
            val points = s.split(' ')
            // Closed outlines are joined properly instead of ending in two overlapping caps.
            val closed = points.size > 2 && points.first() == points.last()
            for (pt in if (closed) points.dropLast(1) else points) {
                val k = pt.indexOf(',')
                val x = pt.substring(0, k).toFloat()
                val y = pt.substring(k + 1).toFloat()
                if (first) p.moveTo(x, y) else p.lineTo(x, y)
                first = false
            }
            if (closed) p.close()
        }
        glyphs[c.code] = Glyph(p, width)
    }

    /** Width of [text] at cap height [size]. */
    fun measure(text: String, size: Float): Float {
        var w = 0f
        for (i in text.indices) w += advance(text[i])
        return maxOf(0f, w - GAP) * size / 6f
    }

    private fun advance(c: Char): Float = (glyphs.getOrNull(c.uppercaseChar().code)?.width ?: 1.6f) + GAP

    /**
     * Draws [text] with its caps between [top] and [top] + [size]. [weight] is the stroke width in
     * units. [paint] supplies colour or shader and is switched to stroking.
     */
    fun draw(c: Canvas, text: String, x: Float, top: Float, size: Float, weight: Float, paint: Paint) {
        val k = size / 6f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = weight / k
        paint.strokeJoin = Paint.Join.MITER
        paint.strokeCap = Paint.Cap.SQUARE
        // Blunt the tips of V, N, M and W so they stay inside the cap height.
        paint.strokeMiter = 2f
        c.save()
        c.translate(x, top)
        c.scale(k, k)
        for (i in text.indices) {
            val ch = text[i].uppercaseChar()
            glyphs.getOrNull(ch.code)?.let { c.drawPath(it.path, paint) }
            c.translate(advance(ch), 0f)
        }
        c.restore()
    }

    /** Largest cap height up to [size] at which [text] fits into [width]. */
    fun fit(text: String, size: Float, width: Float): Float {
        val w = measure(text, size)
        return if (w <= width) size else size * width / w
    }
}
