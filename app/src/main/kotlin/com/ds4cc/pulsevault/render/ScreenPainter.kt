package com.ds4cc.pulsevault.render

import android.graphics.Canvas
import com.ds4cc.pulsevault.core.Level
import com.ds4cc.pulsevault.core.SaveData
import com.ds4cc.pulsevault.core.Signals
import com.ds4cc.pulsevault.core.World
import com.ds4cc.pulsevault.game.Action
import com.ds4cc.pulsevault.game.GameState
import com.ds4cc.pulsevault.game.Layout
import com.ds4cc.pulsevault.game.Outcome
import com.ds4cc.pulsevault.game.Phase
import com.ds4cc.pulsevault.game.Screen
import com.ds4cc.pulsevault.game.Spot

/** Draws the HUD and every menu screen. */
class ScreenPainter(private val pen: Pen, private val world: WorldPainter) {
    private val backdrop = Backdrop(pen)
    private val percent = Array(101) { "$it%" }
    private val prints = arrayOfNulls<FloatArray>(Signals.COUNT)
    private var attemptValue = -1
    private var attemptPractice = false
    private var attemptEndless = false
    private var attemptText = ""
    private var beatsValue = -1
    private var beatsText = "0"
    private var bestValue = -1
    private var bestText = ""

    // ---- Gameplay overlay ------------------------------------------------------------------

    fun hud(c: Canvas, s: GameState, w: Float) {
        val l = s.layout
        val color = s.signal.color
        val x = l.left
        val top = l.top + 22
        if (s.attempt != attemptValue || s.practiceRun != attemptPractice || s.endless != attemptEndless) {
            attemptValue = s.attempt
            attemptPractice = s.practiceRun
            attemptEndless = s.endless
            attemptText = "ATTEMPT ${s.attempt}  ·  ${if (s.practiceRun) "PRACTICE" else if (s.endless) "ENDLESS" else "NORMAL"}"
        }
        pen.display(c, s.signal.name, x, top, 17f, Palette.TEXT, weight = 2.6f)
        pen.text(c, attemptText, x, top + 42, 17f, if (s.practiceRun) Palette.SAFE else Palette.MUTED)

        val pause = l.find(Action.PAUSE)
        val right = pause?.x ?: l.right
        // Beat lamps: four diamonds, one per beat of the bar.
        val beat = Math.floorMod(Math.floor(s.beat).toLong(), 4L).toInt()
        for (i in 0 until 4) {
            val on = i == beat
            pen.diamond(c, right - 100 + i * 21f, top + 20, if (on) 6.5f + 2.5f * s.pulse else 5f, if (on) color.mix(Palette.IVORY, s.pulse * 0.6f) else 0xFFFFFF.fade(0.22f), true)
        }

        val barL = maxOf(x + 292, w * 0.36f)
        val barR = right - 140
        if (s.endless) {
            val b = s.beatsSurvived
            if (b != beatsValue) {
                beatsValue = b
                beatsText = b.toString()
            }
            if (bestValue != s.save.endlessBest) {
                bestValue = s.save.endlessBest
                bestText = "BEST $bestValue"
            }
            val mid = (barL + barR) / 2
            pen.display(c, beatsText, mid - 8, top, 28f, if (b > bestValue) color else Palette.TEXT, Align.RIGHT, 4f)
            pen.text(c, "BEATS", mid + 8, top + 13, 16f, Palette.MUTED, spacing = 0.08f)
            pen.text(c, bestText, mid + 8, top + 32, 16f, Palette.MUTED)
        } else if (barR - barL > 60) {
            val p = (s.x / s.level.end).coerceIn(0.0, 1.0).toFloat()
            val y = top + 5
            pen.rect(c, barL, y, barR - barL, 7f, 0xFFFFFF.fade(0.14f))
            pen.rect(c, barL, y, (barR - barL) * p, 7f, color)
            val n = s.level.flags.size
            for (i in 1 until n) pen.rect(c, barL + (barR - barL) * i / n - 0.75f, y, 1.5f, 7f, Palette.NIGHT.fade(0.8f))
            pen.rect(c, barL + (barR - barL) * p - 1.5f, y - 4, 3f, 15f, Palette.IVORY)
            val best = (if (s.practiceRun) s.save.practiceBest else s.save.best)[s.selected] / 1000f
            if (best > p && best < 1f) pen.diamond(c, barL + (barR - barL) * best, y + 3.5f, 6f, Palette.IVORY.fade(0.75f), true)
            pen.text(c, percent[(p * 100).toInt()], (barL + barR) / 2, top + 42, 19f, Palette.TEXT, Align.CENTER, bold = true)
        }
        if (pause != null) {
            pen.plate(c, pause.x, pause.y, pause.w, pause.h, 12f, Palette.NIGHT.fade(0.55f), 0xFFFFFF.fade(0.28f))
            pen.rect(c, pause.cx - 9, pause.cy - 11, 6f, 22f, Palette.TEXT)
            pen.rect(c, pause.cx + 3, pause.cy - 11, 6f, 22f, Palette.TEXT)
        }
        overlays(c, s, w, color)
    }

    private fun overlays(c: Canvas, s: GameState, w: Float, color: Int) {
        val mid = w / 2
        when {
            s.phase == Phase.LOADING -> {
                pen.rect(c, 0f, 0f, w, 540f, Palette.NIGHT.fade(0.55f))
                pen.display(c, "TUNING SIGNAL", mid, 196f, 26f, Palette.TEXT, Align.CENTER)
                pen.rect(c, mid - 150, 246f, 300f, 6f, 0xFFFFFF.fade(0.16f))
                pen.rect(c, mid - 150, 246f, 300f * s.loading.coerceIn(0.02f, 1f), 6f, color)
            }
            s.phase == Phase.COUNT_IN && s.countInTotal > 1 -> {
                val n = Math.ceil(s.countIn / World.BEAT_SECONDS).toInt().coerceIn(1, 3)
                val f = (s.countIn / World.BEAT_SECONDS % 1.0).toFloat()
                pen.display(c, DIGITS[n], mid, 190f - 10 * f, 84f + 20 * f, color.fade(0.4f + 0.6f * f), Align.CENTER)
            }
            s.phase == Phase.CLEARING -> {
                val k = ((s.clearTime - 0.35f) * 3).coerceIn(0f, 1f)
                pen.display(c, if (s.practiceRun) "REHEARSED" else "SECURED", mid, 128f - 14 * (1 - k), 52f, Palette.IVORY.fade(k), Align.CENTER)
            }
            s.attempt == 1 && s.x < 900 && !s.hint -> {
                val k = (1f - ((s.x - 500) / 400).toFloat()).coerceIn(0f, 1f)
                pen.display(c, s.signal.name, mid, 150f, SignalFont.fit(s.signal.name, 44f, w * 0.7f), Palette.IVORY.fade(k), Align.CENTER)
                pen.text(c, if (s.endless) "SURVIVE AS MANY BEATS AS YOU CAN" else "120 BPM  ·  ${s.signal.lengthSeconds} SECONDS", mid, 228f, 18f, color.fade(k), Align.CENTER, spacing = 0.12f)
            }
        }
        if (s.hint && s.phase != Phase.LOADING) hint(c, s, mid, color)
        if (s.toastTime > 0 && s.sim.dead <= 0) {
            val k = minOf(1f, s.toastTime * 3)
            pen.display(c, s.toast, mid, if (s.hint) 78f else 120f, 30f, color.mix(Palette.IVORY, 0.25f).fade(k), Align.CENTER)
        }
    }

    /** First-run coaching, tied to where the player is in the first phrase. */
    private fun hint(c: Canvas, s: GameState, mid: Float, color: Int) {
        val beat = s.x / World.BEAT
        val title: String
        val body: String
        if (beat < 5.2) {
            title = "TAP ANYWHERE TO JUMP"
            body = "Take off on the marked pad, half a beat early. The music plays the pickup."
        } else if (beat < 10) {
            title = "EVERY JUMP IS THE SAME"
            body = "Same height, same length. Only the moment is yours."
        } else {
            title = "HOLD TO KEEP JUMPING"
            body = "While you hold, the cell jumps again each time it lands."
        }
        val w = 620f
        pen.plate(c, mid - w / 2, 116f, w, 92f, 14f, Palette.NIGHT.fade(0.82f), color.fade(0.55f))
        pen.display(c, title, mid, 134f, 21f, Palette.IVORY, Align.CENTER, 3.1f)
        pen.text(c, body, mid, 188f, 18f, Palette.MUTED, Align.CENTER)
    }

    fun pause(c: Canvas, s: GameState, w: Float) {
        val color = s.signal.color
        val k = minOf(1f, s.screenTime * 6)
        pen.rect(c, 0f, 0f, w, 540f, Palette.NIGHT.fade(0.8f * k))
        val mid = w / 2
        pen.text(c, "PAUSED", mid, 138f, 18f, color, Align.CENTER, bold = true, spacing = 0.22f)
        val title = "HOLD THE SIGNAL"
        pen.display(c, title, mid, 160f, SignalFont.fit(title, 48f, w - 120), Palette.IVORY, Align.CENTER)
        val where = if (s.endless) "${s.beatsSurvived} beats survived" else "${percent[(s.sim.progress * 100).toInt()]} of the way"
        pen.text(c, "${s.signal.name}  ·  attempt ${s.attempt}  ·  $where", mid, 256f, 20f, Palette.MUTED, Align.CENTER)
        pen.text(c, "Your place in the music is held. Resume counts you back in.", mid, 288f, 18f, Palette.FAINT, Align.CENTER)
        for (b in s.layout.spots) pen.button(c, b, when (b.action) {
            Action.RESUME -> "RESUME"
            Action.RESTART -> "RESTART"
            Action.SETTINGS -> "SETTINGS"
            else -> "LEAVE"
        }, color, b.action == Action.RESUME, s.pressed === b)
        focusRing(c, s)
    }

    // ---- Menus -------------------------------------------------------------------------------

    fun title(c: Canvas, s: GameState, w: Float) {
        val l = s.layout
        val color = s.signal.color
        backdrop.draw(c, w, s.selected, s.clock * 46, s.beat, s.pulse, 540f, 0.45f, emblem = false)
        // The vault door, sized to whatever the wordmark leaves free.
        val reach = ((l.right - l.left - 478) / 2).coerceIn(80f, 190f)
        val dx = l.right - reach + 8
        val dy = 250f
        c.save()
        val open = rise(s.screenTime, 0.05f)
        c.scale(reach / 190f * (0.9f + 0.1f * open), reach / 190f * (0.9f + 0.1f * open), dx, dy)
        pen.glow(c, dx, dy, 300f + 24 * s.pulse, color, 0.17f + 0.1f * s.pulse)
        pen.circle(c, dx, dy, 190f, Palette.NIGHT.mix(color, 0.05f))
        val notch = Emblem.ratchet(s.beat)
        Emblem.dial(c, pen, dx, dy, 190f, notch, color.fade(0.9f), 2.6f, 60)
        Emblem.dial(c, pen, dx, dy, 128f, -notch * 2, Palette.IVORY.fade(0.34f), 1.8f, 36)
        for (i in 0 until 5) {
            val a = -90f + i * 72f + 5
            val got = s.save.secured[i]
            pen.arc(c, dx, dy, 78f, a, 62f, if (got) 9f else 4f, Signals.all[i].color.fade(if (got) 1f else 0.45f))
        }
        c.save()
        c.translate(dx, dy)
        c.rotate(notch % 4 * 90f)
        world.body(c, 32f, color, s.pulse)
        c.restore()
        c.restore()

        val x = l.left + 4
        pen.text(c, "ONE BUTTON  ·  FIVE SIGNALS", x, 92f, 18f, color, bold = true, spacing = 0.16f)
        pen.display(c, "PULSE", x + 5 - (1f - rise(s.screenTime, 0f)) * 40f, 122f, 104f, Palette.IVORY, weight = 13f)
        pen.display(c, "VAULT", x + 5 - (1f - rise(s.screenTime, 0.08f)) * 40f, 250f, 104f, color, weight = 13f)
        for (b in l.spots) pen.button(c, b, if (b.action == Action.PLAY) "OPEN THE VAULT" else "SETTINGS", color, b.action == Action.PLAY, s.pressed === b)
        focusRing(c, s)
        pen.text(c, "Jump on the pulse. Reach the gate.", x, 502f, 18f, Palette.MUTED)
    }

    fun select(c: Canvas, s: GameState, w: Float) {
        val l = s.layout
        val color = s.signal.color
        backdrop.draw(c, w, s.selected, s.clock * 24, s.beat, s.pulse, 540f, 0.7f)
        header(c, s, "SIGNALS")
        for (b in l.spots) when (b.action) {
            Action.SETTINGS -> iconPlate(c, b, s.pressed === b).also { sliders(c, b) }
            Action.PRACTICE -> {
                val on = s.save.practice
                pen.plate(c, b.x, b.y, b.w, b.h, 12f, Palette.RAISED, if (on) Palette.SAFE.fade(0.8f) else 0xFFFFFF.fade(0.2f))
                if (b.w >= 170f) {
                    pen.text(c, "Practice", b.x + 18, b.cy + 7, 20f, if (on) Palette.SAFE else Palette.TEXT, bold = true)
                    switch(c, b.right - 72, b.cy, on, Palette.SAFE)
                } else {
                    val label = "Practice"
                    val size = minOf(18f, 18f * (b.w - 14f).coerceAtLeast(0f) / pen.textWidth(label, 18f, true))
                    if (size > 0f) pen.text(c, label, b.cx, b.cy + size * 0.35f, size, if (on) Palette.SAFE else Palette.TEXT, Align.CENTER, bold = true)
                }
            }
            Action.SELECT -> {
                // Cards rise into place one after another.
                val k = rise(s.screenTime, 0.035f * b.index)
                c.save()
                c.translate(0f, (1f - k) * 30f)
                if (b.index == Signals.ENDLESS) endlessCard(c, s, b) else signalCard(c, s, b)
                c.restore()
            }
            Action.ENTER -> pen.button(c, b, if (s.save.practice && !s.endless) "REHEARSE" else "ENTER", color, true, s.pressed === b)
            else -> Unit
        }
        focusRing(c, s)
        // Footer: what the selection means.
        val enter = l.find(Action.ENTER) ?: return
        val x = l.left + 4
        val y = enter.y + 26
        val medal = !s.endless && !s.save.practice
        val first: String
        val second: String
        when {
            s.endless -> {
                first = "Open Channel never ends; it gets harder."
                second = "One life, no flags. Score = beats survived."
            }
            s.save.practice -> {
                first = "Practice flags every phrase and marks take-offs."
                second = "You restart from the last flag; medals need it off."
            }
            else -> {
                first = "Secured: reach the gate"
                second = "Flawless: reach it on the first attempt of a run"
            }
        }
        val indent = if (medal) 26f else 0f
        val avail = (enter.x - x - 16f - indent).coerceAtLeast(0f)
        val secondSize = if (medal) 19f else 18f
        val need = maxOf(pen.textWidth(first, 19f), pen.textWidth(second, secondSize))
        // Narrow windows may scale or hide the footer; tablet and desktop widths use full-size copy.
        val scale = if (need > 0f) minOf(1f, avail / need) else 1f
        if (scale >= 0.65f) {
            if (medal) {
                pen.diamond(c, x + 8, y - 6, 8f, color, true)
                pen.star(c, x + 8, y + 20, 9.5f, color, true)
            }
            pen.text(c, first, x + indent, y, 19f * scale, Palette.TEXT)
            pen.text(c, second, x + indent, y + 27, secondSize * scale, if (medal) Palette.TEXT else Palette.MUTED)
        }
    }

    private fun header(c: Canvas, s: GameState, title: String) {
        val b = s.layout.find(Action.BACK) ?: return
        iconPlate(c, b, s.pressed === b)
        pen.line.color = Palette.TEXT
        pen.line.strokeWidth = 3.2f
        c.drawLine(b.cx + 5, b.cy - 11, b.cx - 6, b.cy, pen.line)
        c.drawLine(b.cx - 6, b.cy, b.cx + 5, b.cy + 11, pen.line)
        val limit = minOf(
            s.layout.find(Action.PRACTICE)?.x ?: s.layout.right,
            s.layout.find(Action.SETTINGS)?.x ?: s.layout.right,
        )
        val avail = limit - 16f - (b.right + 24f)
        val size = if (avail > 0f) SignalFont.fit(title, 28f, avail) else 0f
        if (size >= 18f) pen.display(c, title, b.right + 24, b.cy - 14, size, Palette.IVORY)
    }

    private fun iconPlate(c: Canvas, b: Spot, pressed: Boolean) =
        pen.plate(c, b.x, b.y, b.w, b.h, 12f, if (pressed) 0xFF3C465A.toInt() else Palette.RAISED, 0xFFFFFF.fade(0.2f))

    /** Settings sign: three faders. */
    private fun sliders(c: Canvas, b: Spot) {
        for (i in -1..1) {
            val x = b.cx + i * 11
            pen.stroke(c, x, b.cy - 13, x, b.cy + 13, 2.4f, Palette.MUTED)
            pen.rect(c, x - 4.5f, b.cy + (if (i == 0) 3f else -8f), 9f, 6f, Palette.IVORY)
        }
    }

    private fun switch(c: Canvas, x: Float, y: Float, on: Boolean, color: Int) {
        pen.plate(c, x, y - 14, 54f, 28f, 7f, if (on) color.fade(0.35f) else Palette.NIGHT, if (on) color else 0xFFFFFF.fade(0.35f))
        pen.rect(c, if (on) x + 31 else x + 5, y - 9, 18f, 18f, if (on) color else Palette.MUTED)
    }

    private fun cardPlate(c: Canvas, s: GameState, b: Spot, accent: Int) {
        val on = s.selected == b.index
        if (on) pen.glow(c, b.cx, b.cy, b.w * 0.75f, accent, 0.16f + 0.08f * s.pulse)
        val body = if (on) Palette.PANEL.mix(accent, 0.13f) else Palette.PANEL.fade(0.94f)
        pen.plate(c, b.x, b.y, b.w, b.h, 16f, if (s.pressed === b) body.mix(Palette.IVORY, 0.08f) else body, if (on) accent else 0xFFFFFF.fade(0.13f), if (on) 2.6f else 1.5f)
    }

    private fun signalCard(c: Canvas, s: GameState, b: Spot) {
        val sig = Signals.all[b.index]
        cardPlate(c, s, b, sig.color)
        if (b.w < 200f) {
            val x = b.x + 12f
            val w = (b.w - 24f).coerceAtLeast(0f)
            pen.display(c, NUMBERS[b.index], x, b.y + 16f, 14f, sig.color)
            if (w > 0f) pen.display(c, sig.name, x, b.y + 38f, SignalFont.fit(sig.name, 15f, w), Palette.TEXT)
            val best = if (s.save.practice) s.save.practiceBest[b.index] else s.save.best[b.index]
            if (w > 0f) print(c, s.levels[b.index], b.index, x, b.y + 68f, w, 22f, best / 1000f, sig.color)
            pen.text(c, percent[(best / 10).coerceIn(0, 100)], b.cx, b.bottom - 12f, 16f, if (best > 0) Palette.TEXT else Palette.FAINT, Align.CENTER, bold = true)
            return
        }
        val x = b.x + 18
        val r = b.right - 18
        pen.display(c, NUMBERS[b.index], x, b.y + 18, 15f, sig.color)
        pen.text(c, "${sig.lengthSeconds} s", x + 38, b.y + 33, 18f, Palette.MUTED)
        pen.star(c, r - 10, b.y + 25, 11f, if (s.save.flawless[b.index]) sig.color else 0xFFFFFF.fade(0.3f), s.save.flawless[b.index])
        pen.diamond(c, r - 38, b.y + 25, 10f, if (s.save.secured[b.index]) sig.color else 0xFFFFFF.fade(0.3f), s.save.secured[b.index])
        val size = SignalFont.fit(sig.name, 17f, b.w - 36)
        pen.display(c, sig.name, x, b.y + 48 + (17 - size) / 2, size, Palette.TEXT, weight = size * 0.15f)

        val best = if (s.save.practice) s.save.practiceBest[b.index] else s.save.best[b.index]
        print(c, s.levels[b.index], b.index, x, b.y + 98, b.w - 36, 26f, best / 1000f, sig.color)
        val y = b.bottom - 14
        pen.text(c, if (s.save.practice) "Practice ${percent[best / 10]}" else "Best ${percent[best / 10]}", x, y, 18f, if (best > 0) Palette.TEXT else Palette.FAINT)
        val n = s.save.attempts[b.index]
        if (b.w > 240) attempts(c, n, r, y) else pen.text(c, "x$n", r, y, 18f, Palette.FAINT, Align.RIGHT)
    }

    private fun attempts(c: Canvas, n: Int, x: Float, y: Float) =
        pen.text(c, if (n == 1) "1 attempt" else "$n attempts", x, y, 18f, Palette.FAINT, Align.RIGHT)

    private fun endlessCard(c: Canvas, s: GameState, b: Spot) {
        val sig = Signals.endless
        cardPlate(c, s, b, sig.color)
        if (b.w < 200f) {
            Emblem.draw(c, pen, Signals.ENDLESS, b.cx, b.cy - 6f, (b.w * 0.28f).coerceAtMost(34f), s.beat, sig.color.fade(0.85f), 2.2f)
            val best = s.save.endlessBest
            pen.text(c, "$best", b.cx, b.bottom - 12f, 16f, if (best > 0) Palette.TEXT else Palette.FAINT, Align.CENTER, bold = true)
            return
        }
        val x = b.x + 18
        val r = b.right - 18
        pen.text(c, "Endless", x, b.y + 33, 18f, sig.color, bold = true)
        val size = SignalFont.fit(sig.name, 17f, b.w - 36)
        pen.display(c, sig.name, x, b.y + 48 + (17 - size) / 2, size, Palette.TEXT, weight = size * 0.15f)
        Emblem.draw(c, pen, Signals.ENDLESS, b.cx, b.y + 98, 44f, s.beat, sig.color.fade(0.85f), 2.2f)
        val y = b.bottom - 14
        val best = s.save.endlessBest
        pen.text(c, if (best > 0) "Best $best beats" else "No run yet", x, y, 18f, if (best > 0) Palette.TEXT else Palette.FAINT)
        val n = s.save.attempts[Signals.ENDLESS]
        if (b.w > 240) attempts(c, n, r, y) else pen.text(c, "x$n", r, y, 18f, Palette.FAINT, Align.RIGHT)
    }

    /** The level drawn as its own waveform: one bar per beat, taller for harder obstacles, below the line for gaps. */
    private fun print(c: Canvas, level: Level, index: Int, x: Float, y: Float, w: Float, h: Float, done: Float, color: Int) {
        val pts = prints[index] ?: FloatArray(level.phrases.size * World.PHRASE_BEATS * 4).also { a ->
            val n = a.size / 4
            for (i in 0 until n) {
                val j = i % World.PHRASE_BEATS - World.RUNWAY_BEATS
                val up: Float
                val down: Float
                when (if (j < 0) '.' else level.phrases[i / World.PHRASE_BEATS][j]) {
                    's' -> { up = 0.38f; down = 0.2f }
                    'd' -> { up = 0.6f; down = 0.3f }
                    't' -> { up = 0.85f; down = 0.4f }
                    'b' -> { up = 0.7f; down = 0.05f }
                    'h' -> { up = 1f; down = 0.05f }
                    'g' -> { up = 0.02f; down = 1f }
                    else -> { up = 0.06f; down = 0.06f }
                }
                val px = (i + 0.5f) / n
                a[i * 4] = px; a[i * 4 + 1] = -up
                a[i * 4 + 2] = px; a[i * 4 + 3] = down
            }
            prints[index] = a
        }
        val n = pts.size / 4
        val split = (n * done).toInt().coerceIn(0, n)
        c.save()
        c.translate(x, y)
        c.scale(w, h * 0.62f)
        // Strokes are vertical, so their width follows the horizontal scale.
        pen.line.strokeWidth = 1f / n * 0.62f
        pen.line.strokeCap = android.graphics.Paint.Cap.BUTT
        pen.line.color = color
        if (split > 0) c.drawLines(pts, 0, split * 4, pen.line)
        pen.line.color = 0xFFFFFF.fade(0.36f)
        if (split < n) c.drawLines(pts, split * 4, (n - split) * 4, pen.line)
        pen.line.strokeCap = android.graphics.Paint.Cap.ROUND
        c.restore()
    }

    fun result(c: Canvas, s: GameState, w: Float) {
        val l = s.layout
        val color = s.signal.color
        val i = s.selected
        val t = s.screenTime
        backdrop.draw(c, w, i, s.finalX * 0.2 + s.clock * 20, s.beat, s.pulse, 540f, 0.5f, emblem = false)
        val x = l.left + 4
        val endless = s.outcome == Outcome.ENDLESS
        val kicker = when {
            endless -> if (s.newBest) "NEW BEST" else "CHANNEL CLOSED"
            s.outcome == Outcome.REHEARSED -> "PRACTICE COMPLETE"
            s.newFlawless || s.newSecured -> "NEW MEDAL"
            else -> "SIGNAL CLEARED"
        }
        pen.text(c, kicker, x, l.top + 72, 18f, color, bold = true, spacing = 0.18f)
        val textW = (l.right - x - 330f).coerceAtLeast(1f)
        val head = when (s.outcome) {
            Outcome.ENDLESS -> if (s.finalBeats == 1) "1 BEAT" else "${s.finalBeats} BEATS"
            Outcome.REHEARSED -> "SIGNAL REHEARSED"
            Outcome.SECURED -> if (s.flawlessRun) "SIGNAL FLAWLESS" else "SIGNAL SECURED"
        }
        val size = SignalFont.fit(head, if (endless) 72f else 48f, textW)
        pen.display(c, head, x + 3 - (1f - rise(t, 0f)) * 36f, l.top + 98, size, Palette.IVORY)
        val y = l.top + 98 + size + 48
        pen.text(c, s.signal.name, x, y, 26f, color, bold = true)
        val lines = when (s.outcome) {
            Outcome.ENDLESS -> if (s.newBest) arrayOf("The longest you have held the channel.", "It opens differently every time.")
            else arrayOf("Best ${s.save.endlessBest} beats.", "It opens differently every time.")
            Outcome.REHEARSED -> arrayOf(collisions(s.deaths), "Turn practice off to earn the medal.")
            Outcome.SECURED -> if (s.flawlessRun) arrayOf("First attempt, no collisions.", "Nothing left to prove on this one.")
            else arrayOf("${s.attempt} attempts, ${collisions(s.deaths).lowercase()}.", if (s.save.flawless[i]) "Both medals are yours." else "Earn the star on the first attempt.")
        }
        resultLine(c, lines[0], x, y + 38, 21f, Palette.TEXT, textW)
        resultLine(c, lines[1], x, y + 68, 19f, Palette.MUTED, textW)
        val timed = s.jumps > 0
        if (timed) {
            val all = s.onPulse == s.jumps
            val note = if (all) "Every jump on the pulse." else "On the pulse: ${s.onPulse} of ${s.jumps} jumps."
            resultLine(c, note, x, y + 97, 19f, if (all) color else Palette.MUTED, textW)
        }
        if (!endless && s.outcome == Outcome.SECURED) {
            val my = y + if (timed) 148 else 120
            medal(c, x + 18, my, true, true, s.newSecured, t, color)
            pen.text(c, "Secured", x + 46, my + 7, 20f, Palette.TEXT)
            val star = s.save.flawless[i]
            medal(c, x + 170, my, false, star, s.newFlawless, t - 0.25f, color)
            pen.text(c, "Flawless", x + 198, my + 7, 20f, if (star) Palette.TEXT else Palette.FAINT)
        }

        // The vault door, open, with the signal's sign inside.
        val dx = l.right - 160
        val dy = 236f
        pen.glow(c, dx, dy, 250f + 20 * s.pulse, color, 0.22f + 0.12f * s.pulse)
        pen.circle(c, dx, dy, 158f, Palette.NIGHT.mix(color, 0.08f))
        Emblem.dial(c, pen, dx, dy, 158f, Emblem.ratchet(s.beat), color, 2.6f, 60)
        Emblem.draw(c, pen, i, dx, dy, 86f, s.beat, Palette.IVORY.fade(0.92f), 3f)

        for (b in l.spots) {
            val label = when (b.action) {
                Action.NEXT -> "NEXT SIGNAL"
                Action.RETRY -> if (endless) "GO AGAIN" else "REPLAY"
                else -> "SIGNALS"
            }
            pen.button(c, b, label, color, b === l.spots[0], s.pressed === b)
        }
        focusRing(c, s)
    }

    private fun resultLine(c: Canvas, text: String, x: Float, y: Float, size: Float, color: Int, width: Float) {
        val measured = pen.textWidth(text, size)
        val fit = if (measured > width && measured > 0f) size * width / measured else size
        pen.text(c, text, x, y, fit, color)
    }

    private fun focusRing(c: Canvas, s: GameState) {
        if (!s.focusByKey) return
        val b = s.layout.spots.getOrNull(s.focusIndex) ?: return
        val clear = Palette.NIGHT.fade(0f)
        if (b.slider) {
            pen.plate(c, b.x - 6f, b.cy - 21f, b.w + 12f, 42f, 10f, clear, Palette.IVORY, 2.5f)
        } else {
            pen.plate(c, b.x - 5f, b.y - 5f, b.w + 10f, b.h + 10f, 16f, clear, Palette.IVORY, 2.5f)
        }
    }

    /** Entrance progress, 0 to 1 with an ease-out, for something that starts [delay] seconds into a screen. */
    private fun rise(t: Float, delay: Float): Float {
        val q = 1f - ((t - delay) / 0.3f).coerceIn(0f, 1f)
        return 1f - q * q * q
    }

    private fun collisions(n: Int) = when (n) { 0 -> "No collisions"; 1 -> "1 collision"; else -> "$n collisions" }

    private fun medal(c: Canvas, x: Float, y: Float, diamond: Boolean, earned: Boolean, fresh: Boolean, t: Float, color: Int) {
        val k = if (fresh) ((t - 0.15f) * 2.5f).coerceIn(0f, 1f) else 1f
        val pop = 1f + (1 - k) * 1.6f
        val r = 17f * pop
        if (fresh && k > 0) pen.glow(c, x, y, 60f * k, color, 0.5f * (1.2f - k))
        val tone = if (earned) color.fade(k) else 0xFFFFFF.fade(0.3f)
        if (diamond) pen.diamond(c, x, y, r, tone, earned) else pen.star(c, x, y, r * 1.1f, tone, earned)
    }

    fun settings(c: Canvas, s: GameState, w: Float) {
        val l = s.layout
        val color = s.signal.color
        backdrop.draw(c, w, s.selected, s.clock * 24, s.beat, s.pulse, 540f, 0.8f)
        if (s.confirmReset) return confirm(c, s, w, color)
        header(c, s, "SETTINGS")
        val save = s.save
        val music = l.find(Action.MUSIC) ?: return
        val sfx = l.find(Action.SFX) ?: return
        val hap = l.find(Action.HAPTICS) ?: return
        val offset = l.find(Action.OFFSET) ?: return
        val down = l.find(Action.OFFSET_DOWN) ?: return
        val up = l.find(Action.OFFSET_UP) ?: return
        val reset = l.find(Action.RESET) ?: return

        level(c, music, "Music", save.musicVolume, color, s.pressed === music)
        level(c, sfx, "Sound effects", save.sfxVolume, color, s.pressed === sfx)
        pen.text(c, "Vibration", hap.x + 14, hap.cy + 7, 21f, Palette.TEXT, bold = true)
        switch(c, hap.right - 68, hap.cy, save.haptics, color)
        pen.button(c, reset, "RESET PROGRESS", color, false, s.pressed === reset)

        val ms = save.offsetMs
        val msText = if (ms > 0) "+$ms ms" else "$ms ms"
        if (l.right - l.left < Layout.SETTINGS_COMPACT_SPAN) {
            pen.text(c, "Audio sync", down.x, down.cy - 42f, 20f, Palette.TEXT, bold = true)
            pen.text(c, msText, up.right, down.cy - 42f, 20f, color, Align.RIGHT, bold = true)
            step(c, down, "-", s.pressed === down)
            step(c, up, "+", s.pressed === up)
            val k = (ms - SaveData.OFFSET_MIN) / (SaveData.OFFSET_MAX - SaveData.OFFSET_MIN).toFloat()
            val zero = -SaveData.OFFSET_MIN / (SaveData.OFFSET_MAX - SaveData.OFFSET_MIN).toFloat()
            track(c, offset, k, zero, color, s.pressed === offset)
            focusRing(c, s)
            return
        }

        // Audio sync panel.
        val px = down.x - 16
        val pr = up.right + 16
        val py = 104f
        val ph = l.bottom - 16 - 12 - py
        pen.plate(c, px, py, pr - px, ph, 16f, Palette.PANEL.fade(0.92f), 0xFFFFFF.fade(0.13f))
        pen.text(c, "Audio sync", px + 18, py + 38, 21f, Palette.TEXT, bold = true)
        pen.text(c, msText, pr - 18, py + 38, 21f, color, Align.RIGHT, bold = true)
        // A marker sweeps through the centre line exactly on each beat you should hear.
        val sy = py + 92
        val sl = px + 30
        val sr = pr - 30
        val mid = (sl + sr) / 2
        val f = (s.beat - Math.floor(s.beat)).toFloat()
        val sweep = if (f < 0.5f) f + 0.5f else f - 0.5f
        pen.rect(c, sl, sy - 1, sr - sl, 2f, 0xFFFFFF.fade(0.2f))
        pen.glow(c, mid, sy, 58f, color, s.pulse * 0.8f)
        pen.rect(c, mid - 2, sy - 24, 4f, 48f, Palette.IVORY.fade(0.4f + 0.6f * s.pulse))
        pen.diamond(c, sl + (sr - sl) * sweep, sy, 11f, color, true)

        step(c, down, "-", s.pressed === down)
        step(c, up, "+", s.pressed === up)
        val k = (ms - SaveData.OFFSET_MIN) / (SaveData.OFFSET_MAX - SaveData.OFFSET_MIN).toFloat()
        val zero = -SaveData.OFFSET_MIN / (SaveData.OFFSET_MAX - SaveData.OFFSET_MIN).toFloat()
        track(c, offset, k, zero, color, s.pressed === offset)

        val tw = pr - px - 36
        val ty = pen.paragraph(c, SYNC_HOW, px + 18, 348f, tw, 18f, 24f, Palette.TEXT)
        pen.paragraph(c, SYNC_NOTE, px + 18, ty + 8, tw, 18f, 24f, Palette.MUTED)
        focusRing(c, s)
    }

    private fun level(c: Canvas, b: Spot, label: String, v: Float, color: Int, active: Boolean) {
        pen.text(c, label, b.x, b.y - 8, 21f, Palette.TEXT, bold = true)
        pen.text(c, percent[Math.round(v * 100).coerceIn(0, 100)], b.right, b.y - 8, 21f, color, Align.RIGHT, bold = true)
        track(c, b, v, 0f, color, active)
    }

    private fun track(c: Canvas, b: Spot, v: Float, origin: Float, color: Int, active: Boolean) {
        val y = b.cy
        pen.rect(c, b.x, y - 3, b.w, 6f, 0xFFFFFF.fade(0.2f))
        val a = b.x + b.w * minOf(v, origin)
        pen.rect(c, a, y - 3, b.w * Math.abs(v - origin), 6f, color)
        if (origin > 0f) pen.rect(c, b.x + b.w * origin - 1.5f, y - 10, 3f, 20f, Palette.MUTED)
        pen.diamond(c, b.x + b.w * v, y, if (active) 18f else 15f, Palette.IVORY, true)
        pen.diamond(c, b.x + b.w * v, y, 6f, color, true)
    }

    private fun step(c: Canvas, b: Spot, sign: String, pressed: Boolean) {
        iconPlate(c, b, pressed)
        pen.stroke(c, b.cx - 9, b.cy, b.cx + 9, b.cy, 3.4f, Palette.TEXT)
        if (sign == "+") pen.stroke(c, b.cx, b.cy - 9, b.cx, b.cy + 9, 3.4f, Palette.TEXT)
    }

    private fun confirm(c: Canvas, s: GameState, w: Float, color: Int) {
        val l = s.layout
        val first = s.layout.spots.firstOrNull()
        val last = s.layout.spots.lastOrNull()
        val mid = if (first != null && last != null) (first.x + last.right) / 2f else (l.left + l.right) / 2f
        val pw = minOf(580f, (l.right - l.left).coerceAtLeast(0f))
        pen.plate(c, mid - pw / 2f, 128f, pw, 288f, 20f, Palette.PANEL, 0xFFFFFF.fade(0.2f))
        val maxText = (pw - 36f).coerceAtLeast(1f)
        val head = "RESET PROGRESS?"
        val body1 = "This erases every best score, medal and attempt count."
        val body2 = "It cannot be undone. Your settings are kept."
        pen.display(c, head, mid, 166f, SignalFont.fit(head, 30f, maxText), Palette.IVORY, Align.CENTER)
        val s1 = minOf(20f, 20f * maxText / pen.textWidth(body1, 20f))
        val s2 = minOf(19f, 19f * maxText / pen.textWidth(body2, 19f))
        pen.text(c, body1, mid, 240f, s1, Palette.TEXT, Align.CENTER)
        pen.text(c, body2, mid, 270f, s2, Palette.MUTED, Align.CENTER)
        for (b in s.layout.spots) {
            val yes = b.action == Action.RESET_YES
            pen.button(c, b, if (yes) "ERASE" else "KEEP IT", color, !yes, s.pressed === b, Palette.CORAL)
        }
        focusRing(c, s)
    }

    private companion object {
        val DIGITS = arrayOf("0", "1", "2", "3")
        val NUMBERS = arrayOf("01", "02", "03", "04", "05")
        const val SYNC_HOW = "The flash marks every beat. If you hear the beat after the flash, move right. If you hear it before, move left."
        const val SYNC_NOTE = "Phone speakers suit 0 ms. Bluetooth usually needs more."
    }
}
