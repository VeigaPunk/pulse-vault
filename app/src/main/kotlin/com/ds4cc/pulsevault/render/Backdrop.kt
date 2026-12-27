package com.ds4cc.pulsevault.render

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Shader
import com.ds4cc.pulsevault.core.Signals
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The scene behind everything: a tinted night sky, the signal's emblem, two ranges of vault
 * racks and a live waveform, each scrolling at its own rate.
 */
class Backdrop(private val pen: Pen) {
    private var accent = 0
    private var width = 0f
    private var sky: Shader? = null
    private val wave = FloatArray(4 * 100)

    /** [horizon] is where the racks stand; [quiet] dims everything behind menu content. */
    fun draw(c: Canvas, w: Float, signal: Int, camera: Double, beat: Double, pulse: Float, horizon: Float, quiet: Float, emblem: Boolean = true, rackLight: Float = 1f) {
        val color = Signals.get(signal).color
        if (sky == null || color != accent || w != width) {
            accent = color
            width = w
            sky = LinearGradient(0f, 0f, 0f, 540f,
                intArrayOf(Palette.DUSK.mix(color, 0.17f), Palette.DUSK.mix(color, 0.05f), Palette.NIGHT),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        }
        pen.shade.shader = sky
        c.drawRect(0f, 0f, w, 540f, pen.shade)
        pen.shade.shader = null

        val k = 1f - quiet
        // 1: emblem, almost still.
        val ex = w * 0.66f - ((camera * 0.012) % 240).toFloat() * 0.5f
        pen.glow(c, ex, 200f, 330f + 20f * pulse, color, (0.07f + 0.05f * pulse) * k)
        if (emblem) Emblem.draw(c, pen, signal, ex, 200f, 150f, beat, color.fade((0.13f + 0.07f * pulse) * k), 2f)

        // 2 and 3: racks.
        racks(c, w, camera * 0.10, 0.62f, horizon, 7, color, beat, k * rackLight)
        racks(c, w, camera * 0.24, 1f, horizon, 3, color, beat, k * rackLight)

        // 4: waveform just above the horizon.
        waveform(c, w, camera * 0.45, horizon - 34f, color.fade((0.16f + 0.14f * pulse) * k), beat)
    }

    /** Towers of deposit boxes. Heights come from a hash of the tower index, so the range never repeats visibly. */
    private fun racks(c: Canvas, w: Float, offset: Double, size: Float, horizon: Float, salt: Int, color: Int, beat: Double, k: Float) {
        val pitch = 138f * size
        val first = Math.floor(offset / pitch).toLong()
        var x = -(offset - first * pitch).toFloat()
        var i = first
        val near = size >= 1f
        val body = (if (near) 0xFF101725.toInt() else 0xFF141C2B.toInt()).mix(color, if (near) 0.02f else 0.05f)
        val edge = color.fade((if (near) 0.11f else 0.07f) * k)
        val step = Math.floor(beat).toLong()
        while (x < w) {
            val h = hash(i * 31 + salt)
            val cols = 1 + (h % 3).toInt()
            val rows = 2 + (h / 3 % 4).toInt()
            val cell = 36f * size
            val tw = cols * cell + 8 * size
            val th = rows * cell + 6 * size
            val top = horizon - th
            pen.rect(c, x, top, tw, th, body)
            pen.rect(c, x, top, tw, 1.5f, edge)
            for (r in 0 until rows) for (q in 0 until cols) {
                val b = hash(i * 131 + r * 17 + q * 5 + salt)
                val lit = b % 7 == 0L || (b + step) % 23 == 0L
                val bx = x + 6 * size + q * cell
                val by = top + 6 * size + r * cell
                val door = cell - 5 * size
                // A deposit door: plate, dial, and a dial mark whose angle is the box's own.
                pen.rect(c, bx, by, door, door, if (lit) color.fade(0.13f * k * size) else Palette.IVORY.fade(0.022f * k))
                val dx = bx + door / 2
                val dy = by + door / 2
                val dr = door * 0.25f
                val tone = color.fade((if (lit) 0.62f else 0.15f) * k)
                pen.ring(c, dx, dy, dr, 1.4f * size, tone)
                if (lit) {
                    val a = (b % 8) * 0.785f + step % 8 * 0.785f
                    pen.stroke(c, dx, dy, dx + cos(a) * dr, dy + sin(a) * dr, 1.6f * size, tone)
                }
            }
            x += pitch
            i++
        }
    }

    private fun waveform(c: Canvas, w: Float, offset: Double, y: Float, color: Int, beat: Double) {
        val n = wave.size / 4
        val step = w / n
        val shift = (offset % 100000).toFloat()
        val t = (beat % 1024).toFloat()
        var px = 0f
        var py = y + height(shift, t)
        for (i in 0 until n) {
            val x = (i + 1) * step
            val yy = y + height(shift + x, t)
            wave[i * 4] = px
            wave[i * 4 + 1] = py
            wave[i * 4 + 2] = x
            wave[i * 4 + 3] = yy
            px = x
            py = yy
        }
        pen.line.color = color
        pen.line.strokeWidth = 1.6f
        c.drawLines(wave, 0, n * 4, pen.line)
    }

    private fun height(x: Float, t: Float): Float {
        val e = sin(x * 0.0113f + 1.3f) * sin(x * 0.0041f)
        return e * 26f * sin(x * 0.061f + t * PI.toFloat() * 0.5f)
    }

    private fun hash(v: Long): Long {
        var h = v * -0x61c8864680b583ebL
        h = h xor (h ushr 29)
        h *= -0x40a7b892e31b1a47L
        return (h xor (h ushr 32)) and 0x7FFFFFFF
    }
}
