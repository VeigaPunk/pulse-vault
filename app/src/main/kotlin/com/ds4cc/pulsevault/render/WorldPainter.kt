package com.ds4cc.pulsevault.render

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Shader
import com.ds4cc.pulsevault.core.Cues
import com.ds4cc.pulsevault.core.Kind
import com.ds4cc.pulsevault.core.Obstacle
import com.ds4cc.pulsevault.core.World
import com.ds4cc.pulsevault.game.Fx
import com.ds4cc.pulsevault.game.GameController
import com.ds4cc.pulsevault.game.GameState
import com.ds4cc.pulsevault.game.Phase
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Draws the playfield: ground, obstacles, flags, gate, cell and particles. */
class WorldPainter(private val pen: Pen) {
    private val backdrop = Backdrop(pen)
    private val steel = LinearGradient(0f, 0f, 0f, 1f, Palette.STEEL, Palette.STEEL_LOW, Shader.TileMode.CLAMP)
    private val pit = LinearGradient(0f, G, 0f, 540f, Palette.VOID, 0xFF0A0F1A.toInt(), Shader.TileMode.CLAMP)
    private var earth: Shader? = null
    private var soak: Shader? = null
    private var earthColor = 0

    fun draw(c: Canvas, s: GameState, w: Float) {
        val color = s.signal.color
        val camera = s.x - CAMERA
        val pulse = s.pulse
        val shaking = s.shake * s.shake
        val sx = sin(s.clock * 97).toFloat() * 7f * shaking
        val sy = cos(s.clock * 83).toFloat() * 5f * shaking

        backdrop.draw(c, w, s.selected, camera, s.beat, pulse, G, 0.12f, rackLight = 0.6f)
        c.save()
        c.translate(sx, sy)
        ground(c, w, camera, color, pulse)

        val obs = s.level.obstacles
        // Two passes: pits cut the ground before anything stands on it.
        for (i in obs.indices) {
            val o = obs[i]
            if (o.x > camera + w + 40) break
            if (o.right < camera - 40 || o.kind != Kind.GAP) continue
            gap(c, (o.x - camera).toFloat(), o.w.toFloat(), color)
        }
        for (i in obs.indices) {
            val o = obs[i]
            if (o.x > camera + w + 40) break
            if (o.right < camera - 40) continue
            if (o.kind == Kind.BLOCK) block(c, (o.x - camera).toFloat(), o, color, s.beat)
            if (o.kind == Kind.SPIKE) spike(c, (o.x - camera).toFloat(), o)
        }
        if (s.practiceRun || s.hint) takeoffs(c, s, w, camera, color)
        if (s.practiceRun) flags(c, s, w, camera)
        if (!s.endless && s.level.end < camera + w + 500) gate(c, s, (s.level.end - camera).toFloat(), color, pulse)
        if (s.sim.dead <= 0) {
            trail(c, s, camera, color)
            cell(c, s, color, pulse)
        } else impact(c, s, camera, color)
        particles(c, s.fx, camera, color)
        c.restore()
    }

    private fun ground(c: Canvas, w: Float, camera: Double, color: Int, pulse: Float) {
        if (earth == null || earthColor != color) {
            earthColor = color
            soak = LinearGradient(0f, G, 0f, G + 70f, color.fade(0.34f), color.fade(0f), Shader.TileMode.CLAMP)
            earth = LinearGradient(0f, G, 0f, 540f, intArrayOf(Palette.DEEP.mix(color, 0.16f), Palette.DEEP.mix(color, 0.03f), Palette.DEEP),
                floatArrayOf(0f, 0.3f, 1f), Shader.TileMode.CLAMP)
        }
        pen.shade.shader = earth
        c.drawRect(-20f, G, w + 20, 560f, pen.shade)
        pen.shade.shader = null
        // Beat graduations: long on the bar, short on the beat, dots on the half where jumps begin.
        val half = World.BEAT / 2
        var n = Math.floor(camera / half).toLong()
        while (n * half < camera + w) {
            val x = (n * half - camera).toFloat()
            when {
                n % 8 == 0L -> {
                    pen.rect(c, x - 1f, G, 2f, 46f, color.fade(0.5f))
                    pen.rect(c, x - 1f, 60f, 2f, G - 60f, color.fade(0.035f))
                }
                n % 2 == 0L -> pen.rect(c, x - 1f, G, 2f, 22f, color.fade(0.36f))
                else -> pen.rect(c, x - 1f, G, 2f, 9f, color.fade(0.22f))
            }
            n++
        }
        // Floor plates: seams that sink into the dark, so the space under the line reads as built.
        for (i in 0 until 3) {
            pen.rect(c, -20f, G + 54f + i * 21f, w + 40, 1.5f, color.fade(0.075f - i * 0.02f))
        }
        var plate = Math.floor(camera / (World.BEAT * 2)).toLong()
        while (plate * World.BEAT * 2 < camera + w) {
            val x = (plate * World.BEAT * 2 - camera).toFloat() + (if (plate % 2 == 0L) 0f else World.BEAT.toFloat() / 2)
            pen.rect(c, x - 0.75f, G + 54f, 1.5f, 21f, color.fade(0.06f))
            pen.rect(c, x - 0.75f + World.BEAT.toFloat(), G + 75f, 1.5f, 21f, color.fade(0.04f))
            plate++
        }
        // Light soaking into the floor on each beat.
        pen.shade.shader = soak
        pen.shade.alpha = ((0.35f + 0.65f * pulse) * 255).toInt()
        c.drawRect(-20f, G, w + 20, G + 70f, pen.shade)
        pen.shade.alpha = 255
        pen.shade.shader = null
        pen.rect(c, -20f, G - 0.5f, w + 40, 3f, color.mix(Palette.IVORY, 0.45f * pulse))
    }

    private fun gap(c: Canvas, x: Float, w: Float, color: Int) {
        pen.shade.shader = pit
        c.drawRect(x, G - 3f, x + w, 560f, pen.shade)
        pen.shade.shader = null
        // The sky line stops: cover the ground stroke, then mark both lips.
        for (i in 0 until 4) pen.rect(c, x + 8 + i * 5, G + 22 + i * 24, w - 16 - i * 10, 2f, color.fade(0.2f - i * 0.045f))
        pen.rect(c, x - 4f, G - 1f, 4f, 58f, color.fade(0.8f))
        pen.rect(c, x + w, G - 1f, 4f, 58f, color.fade(0.8f))
        pen.rect(c, x - 14f, G - 1f, 14f, 4f, Palette.IVORY.fade(0.9f))
        pen.rect(c, x + w, G - 1f, 14f, 4f, Palette.IVORY.fade(0.9f))
    }

    /** A deposit box you can stand on. The coral edge marks the face that is lethal. */
    private fun block(c: Canvas, x: Float, o: Obstacle, color: Int, beat: Double) {
        val w = o.w.toFloat()
        val h = o.h.toFloat()
        val top = G - h
        c.save()
        c.translate(x, top)
        c.scale(w, h)
        pen.shade.shader = steel
        c.drawRect(0f, 0f, 1f, 1f, pen.shade)
        pen.shade.shader = null
        c.restore()
        pen.line.color = 0xFF8BA0B5.toInt().fade(0.55f)
        pen.line.strokeWidth = 1.6f
        c.drawRect(x + 11, top + 13, x + w - 9, G - 8, pen.line)
        val cy = top + (h + 5) / 2 + 1
        val r = minOf(h * 0.24f, 20f)
        pen.circle(c, x + w / 2, cy, r + 4, Palette.STEEL_LOW)
        pen.ring(c, x + w / 2, cy, r, 2f, Palette.STEEL_HI.fade(0.85f))
        val a = Emblem.ratchet(beat) * PI.toFloat() / 4 + o.x.toFloat() % 7
        pen.stroke(c, x + w / 2, cy, x + w / 2 + cos(a) * r * 0.8f, cy + sin(a) * r * 0.8f, 2.4f, color)
        pen.rect(c, x, top, w, 5f, Palette.STEEL_HI)
        pen.rect(c, x, top + 5, 4f, h - 5, Palette.CORAL)
    }

    private fun spike(c: Canvas, x: Float, o: Obstacle) {
        val w = o.w.toFloat()
        val h = o.h.toFloat()
        pen.triangle(c, x, G, x + w / 2, G - h, x + w, G, Palette.SHARD)
        pen.triangle(c, x + w / 2, G - h + 3, x + w / 2 + 1, G, x + w - 2, G, Palette.CORAL)
        pen.stroke(c, x + 1, G - 1, x + w - 1, G - 1, 2f, Palette.CORAL)
    }

    /**
     * Practice aid: a pad on the floor where the cell should stand when it takes off for each
     * obstacle. It is the same moment the music plays its pickup note, and it lights as the cell
     * crosses it.
     */
    private fun takeoffs(c: Canvas, s: GameState, w: Float, camera: Double, color: Int) {
        val phrases = s.level.phrases
        val cell = World.CELL.toFloat()
        var k = maxOf(0, Math.floor(camera / World.PHRASE_LENGTH).toInt())
        while (k < phrases.size && k * World.PHRASE_LENGTH < camera + w) {
            val pattern = phrases[k]
            for (j in pattern.indices) {
                val ch = pattern[j]
                if (ch == '.') continue
                val at = (k * World.PHRASE_BEATS + World.RUNWAY_BEATS + j) * World.BEAT - Cues.pickupSixteenths(ch) * World.BEAT / 4
                val x = (at - camera).toFloat()
                if (x < -cell || x > w) continue
                // 1 while the cell stands on the pad, fading over the half beat before it.
                val lead = ((at - s.x) / (World.BEAT / 2)).toFloat()
                val on = if (lead <= 0f) (1f + lead * 2.5f).coerceIn(0f, 1f) else (1f - lead).coerceIn(0f, 1f) * 0.6f
                val tone = Palette.IVORY.mix(color, 0.35f).fade(0.55f + 0.45f * on)
                pen.rect(c, x, G + 7f, cell, 3f, tone)
                pen.rect(c, x, G + 7f, 3f, 9f, tone)
                pen.rect(c, x + cell - 3f, G + 7f, 3f, 9f, tone)
                pen.triangle(c, x + cell / 2 - 6f, G + 24f, x + cell / 2, G + 15f, x + cell / 2 + 6f, G + 24f, tone)
                if (on > 0f && lead <= 0f) pen.glow(c, x + cell / 2, G + 4f, 34f, color, 0.5f * on)
            }
            k++
        }
    }

    private fun flags(c: Canvas, s: GameState, w: Float, camera: Double) {
        val list = s.level.flags
        for (i in 1 until list.size) {
            val x = (list[i] - camera).toFloat()
            if (x < -60) continue
            if (x > w + 20) break
            val current = list[i] == s.sim.flag
            val reached = list[i] <= s.sim.flag
            val color = if (reached) Palette.SAFE else 0xFF7F98A9.toInt()
            if (current) pen.glow(c, x + 12, G - 66, 60f + 50f * s.flagPulse, Palette.SAFE, 0.25f + 0.5f * s.flagPulse)
            pen.rect(c, x, G - 84, 3.5f, 84f, color)
            pen.triangle(c, x + 3, G - 84, x + 34, G - 70, x + 3, G - 56, color)
            pen.circle(c, x + 1.7f, G - 86, 4f, color)
        }
    }

    /** The vault arch. Its bolts draw back as the cell approaches; light spills out on the clear. */
    private fun gate(c: Canvas, s: GameState, x: Float, color: Int, pulse: Float) {
        val cx = x + GameController.GLIDE_DISTANCE.toFloat() + 17f
        val cy = G - 17f
        val near = (1f - ((s.level.end - s.x) / 900.0).toFloat()).coerceIn(0f, 1f)
        val won = if (s.phase == Phase.CLEARING) minOf(1f, s.clearTime / 0.9f) else 0f
        val r = 196f
        c.save()
        c.clipRect(-20f, 0f, 4000f, G)
        pen.circle(c, cx, cy, r, 0xFF0C1220.toInt().mix(color, 0.05f + 0.12f * won))
        pen.glow(c, cx, cy, r * (1.1f + 0.5f * won), color, 0.15f + 0.1f * pulse + 0.4f * won)
        // Two leaves slide apart.
        val open = near * near * (3 - 2 * near)
        c.save()
        c.clipRect(cx - r, cy - r, cx - open * r, G)
        leaf(c, cx, cy, r, color)
        c.restore()
        c.save()
        c.clipRect(cx + open * r, cy - r, cx + r, G)
        leaf(c, cx, cy, r, color)
        c.restore()
        val turn = open * 14f + Emblem.ratchet(s.beat) * 0.5f
        Emblem.dial(c, pen, cx, cy, r + 26, turn, color.fade(0.95f), 2.4f, 60)
        pen.ring(c, cx, cy, r, 7f, Palette.STEEL_HI.mix(color, 0.3f))
        for (i in 0..6) {
            val a = (PI + i * PI / 6).toFloat()
            val out = r + 8 + open * 22
            pen.stroke(c, cx + cos(a) * (out - 14), cy + sin(a) * (out - 14), cx + cos(a) * out, cy + sin(a) * out, 9f, Palette.IVORY)
        }
        if (s.phase == Phase.CLEARING) for (i in 0 until 4) {
            val t = s.clearTime * 0.9f - i * 0.25f
            if (t in 0f..1.4f) pen.ring(c, cx, cy, 30 + t * 520, 5f * (1.4f - t), color.mix(Palette.IVORY, 0.4f).fade((1.4f - t) * 0.55f))
        }
        c.restore()
        // Finish line itself.
        for (i in 0 until 8) pen.rect(c, x, G - 8 - i * 22, 4f, 12f, Palette.IVORY.fade(0.85f * (1 - won)))
    }

    private fun leaf(c: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        pen.circle(c, cx, cy, r, Palette.STEEL_LOW)
        pen.ring(c, cx, cy, r * 0.72f, 3f, Palette.STEEL)
        pen.ring(c, cx, cy, r * 0.4f, 3f, Palette.STEEL)
        pen.rect(c, cx - 2, cy - r, 4f, r, color.fade(0.7f))
        for (i in 0..8) {
            val a = (PI + i * PI / 8).toFloat()
            pen.stroke(c, cx + cos(a) * r * 0.44f, cy + sin(a) * r * 0.44f, cx + cos(a) * r * 0.68f, cy + sin(a) * r * 0.68f, 3f, Palette.STEEL)
        }
    }

    private fun trail(c: Canvas, s: GameState, camera: Double, color: Int) {
        val fx = s.fx
        val half = (World.CELL / 2).toFloat()
        var age = fx.trailCount - 1
        while (age > 1) {
            val i = fx.trailIndex(age)
            val k = 1f - age / Fx.TRAIL.toFloat()
            val size = half * (0.25f + 0.7f * k)
            val x = (fx.trailX[i] - camera).toFloat() + half
            val y = fx.trailY[i] + half
            pen.rect(c, x - size, y - size, size * 2, size * 2, color.fade(0.03f * k + 0.006f))
            age--
        }
    }

    private fun cell(c: Canvas, s: GameState, color: Int, pulse: Float) {
        val half = (World.CELL / 2).toFloat()
        val cx = CAMERA.toFloat() + half
        val cy = s.y.toFloat() + half
        pen.glow(c, cx, cy, 58f + 16f * pulse, color, 0.5f + 0.25f * pulse)
        c.save()
        val sq = s.squash * s.squash
        c.translate(cx, cy + half * 0.22f * sq)
        c.scale(1f + 0.16f * sq, 1f - 0.22f * sq)
        c.rotate(Math.toDegrees(s.rot % (2 * PI)).toFloat())
        body(c, half, color, pulse)
        c.restore()
        if (s.pulseFlash > 0f) {
            // A take-off on the pickup: a ring opens from the cell and is gone in under half a second.
            val k = 1f - s.pulseFlash
            val grow = 1f - (1f - k) * (1f - k)
            pen.ring(c, cx, cy, 26f + 44f * grow, 4f * s.pulseFlash + 0.5f, Palette.IVORY.fade(0.85f * s.pulseFlash))
            pen.ring(c, cx, cy, 20f + 26f * grow, 2f, color.fade(0.7f * s.pulseFlash))
        }
        if (s.phase == Phase.COUNT_IN) {
            val k = (s.countIn / s.countInTotal).toFloat().coerceIn(0f, 1f)
            pen.arc(c, cx, cy, 46f, -90f, 360f * k, 3.5f, Palette.IVORY.fade(0.9f))
        }
    }

    /** The cell: accent shell, ivory inlay, and a core that lights on the beat. */
    fun body(c: Canvas, half: Float, color: Int, pulse: Float) {
        pen.rect(c, -half, -half, half * 2, half * 2, color)
        pen.line.color = 0xFFFFF7E8.toInt()
        pen.line.strokeWidth = half * 0.12f
        val q = half * 0.68f
        c.drawRect(-q, -q, q, q, pen.line)
        val r = half * (0.3f + 0.08f * pulse)
        pen.rect(c, -r, -r, r * 2, r * 2, 0xFF29293C.toInt().mix(Palette.IVORY, pulse))
    }

    private fun impact(c: Canvas, s: GameState, camera: Double, color: Int) {
        val k = 1f - (s.sim.dead / World.DEATH_TIME).toFloat().coerceIn(0f, 1f)
        val x = (s.x - camera).toFloat() + 17
        val y = minOf(s.y.toFloat() + 17, 420f)
        pen.glow(c, x, y, 130f, color.mix(Palette.IVORY, 0.5f), 0.75f * (1 - k))
        pen.ring(c, x, y, 14 + 80 * k, 6f * (1 - k) + 0.5f, Palette.IVORY.fade(1 - k))
        pen.ring(c, x, y, 8 + 46 * k, 3f, color.fade(1 - k))
    }

    private fun particles(c: Canvas, fx: Fx, camera: Double, color: Int) {
        for (i in 0 until Fx.MAX) {
            if (fx.life[i] <= 0f) continue
            val k = fx.life[i] / fx.span[i]
            val tone = when (fx.tone[i]) { 0 -> color; 1 -> Palette.IVORY; else -> Palette.MUTED }
            val x = (fx.px[i] - camera).toFloat()
            val h = fx.size[i] * (0.4f + 0.6f * k) / 2
            c.save()
            c.translate(x, fx.py[i])
            c.rotate(fx.spin[i] * (1 - k) * 57f)
            pen.rect(c, -h, -h, h * 2, h * 2, tone.fade(minOf(1f, k * 1.6f) * if (fx.tone[i] == 2) 0.5f else 1f))
            c.restore()
        }
    }

    companion object {
        /** Logical x at which the cell is held on screen, as in the web game. */
        const val CAMERA = 210.0
        private const val G = World.GROUND.toFloat()
    }
}
