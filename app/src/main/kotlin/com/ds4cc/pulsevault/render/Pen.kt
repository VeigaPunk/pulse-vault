package com.ds4cc.pulsevault.render

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import com.ds4cc.pulsevault.game.Spot

object Palette {
    const val NIGHT = 0xFF13161E.toInt()
    const val DUSK = 0xFF171D2A.toInt()
    const val DEEP = 0xFF090E18.toInt()
    const val VOID = 0xFF04060C.toInt()
    const val PANEL = 0xFF1D2433.toInt()
    const val RAISED = 0xFF252C3B.toInt()
    const val IVORY = 0xFFF9EFE2.toInt()
    const val TEXT = 0xFFF3EEE6.toInt()
    const val MUTED = 0xFFB4C0D3.toInt()
    const val FAINT = 0xFF8796AF.toInt()
    const val CORAL = 0xFFD97474.toInt()
    const val SHARD = 0xFFF9DFDC.toInt()
    const val STEEL_HI = 0xFFC6D3DF.toInt()
    const val STEEL = 0xFF5B6A7D.toInt()
    const val STEEL_LOW = 0xFF36414F.toInt()
    const val SAFE = 0xFFA4E6B5.toInt()
}

/** [this] colour with its alpha replaced by [a] (0..1). */
fun Int.fade(a: Float): Int = (this and 0xFFFFFF) or ((a.coerceIn(0f, 1f) * 255f + 0.5f).toInt() shl 24)

/** Linear blend from [this] to [to]; result is opaque. */
fun Int.mix(to: Int, t: Float): Int {
    val k = t.coerceIn(0f, 1f)
    val r = (this ushr 16 and 255) + ((to ushr 16 and 255) - (this ushr 16 and 255)) * k
    val g = (this ushr 8 and 255) + ((to ushr 8 and 255) - (this ushr 8 and 255)) * k
    val b = (this and 255) + ((to and 255) - (this and 255)) * k
    return -0x1000000 or (r.toInt() shl 16) or (g.toInt() shl 8) or b.toInt()
}

enum class Align { LEFT, CENTER, RIGHT }

/** Shared paints and small drawing helpers. One instance per renderer; nothing here allocates per frame. */
class Pen {
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    /** Carries shaders; reset after use. */
    val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val regular = text(Typeface.create("sans-serif", Typeface.NORMAL))
    private val strong = text(Typeface.create("sans-serif-medium", Typeface.BOLD))
    private val path = Path()

    // Unit-radius glows, drawn scaled. A few colours are kept so alternating between them is free.
    private val glowColors = IntArray(8)
    private val glowShaders = arrayOfNulls<Shader>(8)
    private var glowNext = 0

    private fun glowShader(color: Int): Shader {
        for (i in glowColors.indices) if (glowColors[i] == color) glowShaders[i]?.let { return it }
        val s = RadialGradient(0f, 0f, 1f, intArrayOf(color.fade(1f), color.fade(0.36f), color.fade(0.1f), color.fade(0f)),
            floatArrayOf(0f, 0.34f, 0.66f, 1f), Shader.TileMode.CLAMP)
        glowColors[glowNext] = color
        glowShaders[glowNext] = s
        glowNext = (glowNext + 1) % glowColors.size
        return s
    }

    private fun text(t: Typeface) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = t }

    fun rect(c: Canvas, x: Float, y: Float, w: Float, h: Float, color: Int) {
        fill.color = color
        c.drawRect(x, y, x + w, y + h, fill)
    }

    fun circle(c: Canvas, x: Float, y: Float, r: Float, color: Int) {
        fill.color = color
        c.drawCircle(x, y, r, fill)
    }

    fun ring(c: Canvas, x: Float, y: Float, r: Float, width: Float, color: Int) {
        line.color = color
        line.strokeWidth = width
        c.drawCircle(x, y, r, line)
    }

    fun arc(c: Canvas, x: Float, y: Float, r: Float, from: Float, sweep: Float, width: Float, color: Int) {
        line.color = color
        line.strokeWidth = width
        c.drawArc(x - r, y - r, x + r, y + r, from, sweep, false, line)
    }

    /** A curve given as [count] segments. Butt caps, so translucent joints do not show as dots. */
    fun segments(c: Canvas, pts: FloatArray, count: Int, width: Float, color: Int) {
        line.color = color
        line.strokeWidth = width
        line.strokeCap = Paint.Cap.BUTT
        c.drawLines(pts, 0, count * 4, line)
        line.strokeCap = Paint.Cap.ROUND
    }

    fun stroke(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, width: Float, color: Int) {
        line.color = color
        line.strokeWidth = width
        c.drawLine(x0, y0, x1, y1, line)
    }

    /** Soft light at ([x], [y]). */
    fun glow(c: Canvas, x: Float, y: Float, r: Float, color: Int, alpha: Float) {
        if (alpha <= 0.004f) return
        glow.shader = glowShader(color)
        glow.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
        c.save()
        c.translate(x, y)
        c.scale(r, r)
        c.drawCircle(0f, 0f, 1f, glow)
        c.restore()
    }

    /** Body text on baseline [y]. */
    fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, align: Align = Align.LEFT, bold: Boolean = false, spacing: Float = 0f) {
        val p = if (bold) strong else regular
        p.textSize = size
        p.letterSpacing = spacing
        p.color = color
        p.textAlign = when (align) { Align.LEFT -> Paint.Align.LEFT; Align.CENTER -> Paint.Align.CENTER; Align.RIGHT -> Paint.Align.RIGHT }
        c.drawText(s, x, y, p)
    }

    /** Draws [s] wrapped to [width]; returns the baseline after the last line. */
    fun paragraph(c: Canvas, s: String, x: Float, y: Float, width: Float, size: Float, leading: Float, color: Int): Float {
        text(c, "", x, y, size, color)
        var start = 0
        var at = y
        while (start < s.length) {
            var end = start + regular.breakText(s, start, s.length, true, width, null)
            if (end < s.length) {
                val space = s.lastIndexOf(' ', end)
                if (space > start) end = space
            }
            c.drawText(s, start, end, x, at, regular)
            at += leading
            start = end
            while (start < s.length && s[start] == ' ') start++
        }
        return at
    }

    fun textWidth(s: String, size: Float, bold: Boolean = false): Float {
        val p = if (bold) strong else regular
        p.textSize = size
        p.letterSpacing = 0f
        return p.measureText(s)
    }

    /** Display text in the signal face; [y] is the top of the caps. */
    fun display(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, align: Align = Align.LEFT, weight: Float = size * 0.13f, shader: Shader? = null) {
        val w = if (align == Align.LEFT) 0f else SignalFont.measure(s, size)
        glyph.shader = shader
        glyph.color = color
        SignalFont.draw(c, s, if (align == Align.CENTER) x - w / 2 else x - w, y, size, weight, glyph)
        glyph.shader = null
    }

    /** Panel with two cut corners, the shape every surface in the game shares. */
    fun plate(c: Canvas, x: Float, y: Float, w: Float, h: Float, cut: Float, paint: Paint) {
        path.rewind()
        path.moveTo(x + cut, y)
        path.lineTo(x + w, y)
        path.lineTo(x + w, y + h - cut)
        path.lineTo(x + w - cut, y + h)
        path.lineTo(x, y + h)
        path.lineTo(x, y + cut)
        path.close()
        c.drawPath(path, paint)
    }

    fun plate(c: Canvas, x: Float, y: Float, w: Float, h: Float, cut: Float, color: Int, border: Int = 0, borderWidth: Float = 1.5f) {
        fill.color = color
        plate(c, x, y, w, h, cut, fill)
        if (border != 0) {
            line.color = border
            line.strokeWidth = borderWidth
            plate(c, x, y, w, h, cut, line)
        }
    }

    fun button(c: Canvas, s: Spot, label: String, accent: Int, primary: Boolean, pressed: Boolean, border: Int = 0xFFFFFF.fade(0.2f)) {
        val inset = if (pressed) 2.5f else 0f
        val x = s.x + inset
        val y = s.y + inset
        val w = s.w - inset * 2
        val h = s.h - inset * 2
        val body = if (primary) (if (pressed) accent.mix(Palette.IVORY, 0.35f) else accent) else if (pressed) 0xFF3C465A.toInt() else Palette.RAISED
        plate(c, x, y, w, h, 14f, body, if (primary) 0 else border)
        val size = SignalFont.fit(label, 18f, w - 28)
        display(c, label, s.cx, s.cy - size / 2, size, if (primary) 0xFF1A1620.toInt() else Palette.TEXT, Align.CENTER, size * 0.15f)
    }

    fun diamond(c: Canvas, x: Float, y: Float, r: Float, color: Int, filled: Boolean) {
        path.rewind()
        path.moveTo(x, y - r)
        path.lineTo(x + r * 0.86f, y)
        path.lineTo(x, y + r)
        path.lineTo(x - r * 0.86f, y)
        path.close()
        paint(c, color, filled, r)
    }

    fun star(c: Canvas, x: Float, y: Float, r: Float, color: Int, filled: Boolean) {
        path.rewind()
        for (i in 0 until 10) {
            val a = -Math.PI / 2 + i * Math.PI / 5
            val q = if (i % 2 == 0) r else r * 0.46f
            val px = x + (Math.cos(a) * q).toFloat()
            val py = y + (Math.sin(a) * q).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        paint(c, color, filled, r)
    }

    private fun paint(c: Canvas, color: Int, filled: Boolean, r: Float) {
        if (filled) {
            fill.color = color
            c.drawPath(path, fill)
        } else {
            line.color = color
            line.strokeWidth = maxOf(1.4f, r * 0.14f)
            c.drawPath(path, line)
        }
    }

    fun triangle(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, color: Int) {
        path.rewind()
        path.moveTo(x0, y0)
        path.lineTo(x1, y1)
        path.lineTo(x2, y2)
        path.close()
        fill.color = color
        c.drawPath(path, fill)
    }
}
