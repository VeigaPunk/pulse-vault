package com.ds4cc.pulsevault

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.ds4cc.pulsevault.core.Signals
import com.ds4cc.pulsevault.core.World
import com.ds4cc.pulsevault.game.Action
import com.ds4cc.pulsevault.game.Input
import com.ds4cc.pulsevault.game.Outcome
import com.ds4cc.pulsevault.game.Phase
import com.ds4cc.pulsevault.game.Rig
import com.ds4cc.pulsevault.game.Screen
import com.ds4cc.pulsevault.game.Spot
import com.ds4cc.pulsevault.render.GameRenderer
import com.ds4cc.pulsevault.render.Palette
import com.ds4cc.pulsevault.render.Pen
import com.ds4cc.pulsevault.render.ScreenPainter
import com.ds4cc.pulsevault.render.WorldPainter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** Plays the real game to each interesting moment and writes what a phone would show to build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ScreensTest {
    private class Size(val tag: String, val w: Int, val h: Int, val inset: Float)

    private val sizes = listOf(Size("wide", 2400, 1080, 50f), Size("small", 1280, 720, 0f))
    private val dir = File("build/screens").apply { mkdirs() }
    private val renderer = GameRenderer()

    private fun shoot(size: Size, r: Rig, name: String) {
        val bmp = Bitmap.createBitmap(size.w, size.h, Bitmap.Config.ARGB_8888)
        renderer.draw(Canvas(bmp), r.s)
        // Something other than one flat colour must have been drawn.
        val seen = HashSet<Int>()
        for (y in 0 until size.h step size.h / 24) for (x in 0 until size.w step size.w / 40) seen += bmp.getPixel(x, y)
        assertTrue("$name looks empty", seen.size > 12)
        FileOutputStream(File(dir, "$name-${size.tag}.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
    }

    private fun each(setup: (com.ds4cc.pulsevault.game.MapStore) -> Unit = {}, body: (Size, Rig) -> Unit) {
        for (z in sizes) body(z, Rig(z.w * 540f / z.h, z.inset, setup = setup))
    }

    private val veteran: (com.ds4cc.pulsevault.game.MapStore) -> Unit = {
        it.map.putAll(mapOf("hintSeen" to 1, "best0" to 1000, "secured0" to 1, "flawless0" to 1, "best1" to 1000, "secured1" to 1,
            "best2" to 640, "best3" to 120, "attempts0" to 14, "attempts1" to 61, "attempts2" to 133, "attempts3" to 7, "attempts5" to 22,
            "endlessBest" to 187, "practiceBest3" to 480))
    }

    @Test
    fun launcherIcon() {
        val res = org.robolectric.RuntimeEnvironment.getApplication().resources
        val out = Bitmap.createBitmap(1300, 400, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(0xFFDDE3EA.toInt())
        fun layer(id: Int, x: Int, size: Int) = res.getDrawable(id, null).apply { setBounds(x, 20, x + size, 20 + size) }.draw(c)
        // Adaptive layers as a launcher would mask them: the middle 72 of 108 dp.
        c.save()
        c.clipPath(android.graphics.Path().apply { addCircle(200f, 200f, 120f, android.graphics.Path.Direction.CW) })
        layer(R.drawable.ic_launcher_background, 20, 360); layer(R.drawable.ic_launcher_foreground, 20, 360)
        c.restore()
        c.save(); c.translate(360f, 0f); c.drawColor(0x22000000)
        layer(R.drawable.ic_launcher_monochrome, 0, 360)
        c.restore()
        layer(R.mipmap.ic_launcher_round, 760, 240)
        layer(R.drawable.ic_launcher_background, 1040, 96); layer(R.drawable.ic_launcher_foreground, 1040, 96)
        layer(R.mipmap.ic_launcher_round, 1160, 48)
        FileOutputStream(File(dir, "icon.png")).use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun menus() = each(veteran) { z, r ->
        r.run(1.1); shoot(z, r, "title")
        r.tap(Action.PLAY); r.tap(Action.SELECT, 2); r.run(1.1); shoot(z, r, "select")
        r.tap(Action.PRACTICE); r.tap(Action.SELECT, 3); r.run(1.0); shoot(z, r, "select-practice")
        r.tap(Action.SELECT, 5); r.run(1.0); shoot(z, r, "select-endless")
        r.tap(Action.SETTINGS); r.tap(Action.OFFSET_UP); r.run(1.0); shoot(z, r, "settings")
        r.tap(Action.RESET); r.run(0.5); shoot(z, r, "settings-reset")
    }

    @Test
    fun firstRun() = each { z, r ->
        r.run(0.6); shoot(z, r, "title-first")
        r.tap(Action.PLAY); r.run(0.6); shoot(z, r, "select-first")
        r.audio.ready = false
        r.tap(Action.ENTER); r.run(0.6); shoot(z, r, "loading")
        r.audio.ready = true
        r.playUntil { r.s.x > 330 }; shoot(z, r, "hint")
    }

    @Test
    fun gameplay() {
        val beats = doubleArrayOf(39.0, 20.2, 41.7, 51.6, 68.3)
        for (track in 0 until 5) each(veteran) { z, r ->
            r.tap(Action.PLAY)
            if (track != 0) r.tap(Action.SELECT, track)
            r.tap(Action.ENTER)
            if (track == 0) { r.playUntil { r.s.x > 200 }; shoot(z, r, "intro") }
            r.playUntil { r.s.x > beats[track] * World.BEAT }
            shoot(z, r, "play-${track + 1}")
        }
    }

    @Test
    fun endless() = each(veteran) { z, r ->
        r.tap(Action.PLAY); r.tap(Action.SELECT, 5); r.tap(Action.ENTER)
        r.playUntil { r.s.x > 101.4 * World.BEAT }; shoot(z, r, "play-endless")
        r.playUntil { r.s.x > 196 * World.BEAT }
        while (r.s.screen == Screen.PLAY) r.frame()
        r.run(1.0); shoot(z, r, "result-endless")
    }

    @Test
    fun practiceDeathAndPause() = each(veteran) { z, r ->
        r.tap(Action.PLAY); r.tap(Action.PRACTICE); r.tap(Action.SELECT, 2); r.tap(Action.ENTER)
        r.playUntil { r.s.x > 2 * World.PHRASE_LENGTH + 130 }; shoot(z, r, "practice-flag")
        r.playUntil { r.s.x > 2 * World.PHRASE_LENGTH + 600 }
        while (r.s.sim.dead <= 0) r.frame()
        repeat(4) { r.frame() }
        shoot(z, r, "death")
        r.playUntil { r.s.sim.dead <= 0 }
        r.run(0.3); r.back(); r.run(0.5); shoot(z, r, "pause")
        r.tap(Action.RESUME); r.run(0.6); shoot(z, r, "resume")
    }

    @Test
    fun clearAndResults() = each({ it.map["hintSeen"] = 1; it.map["best0"] = 300 }) { z, r ->
        r.tap(Action.PLAY); r.tap(Action.ENTER)
        r.playUntil { r.s.x > r.s.level.end - 420 }; shoot(z, r, "gate")
        r.playUntil { r.s.phase == Phase.CLEARING && r.s.clearTime > 1.2f }; shoot(z, r, "clearing")
        r.playUntil { r.s.screen == Screen.RESULT }; r.run(1.0); shoot(z, r, "result-flawless")
        r.tap(Action.RETRY)
        while (r.s.deaths == 0) r.frame()
        while (r.s.sim.x > 30 || r.s.sim.dead > 0) r.frame()
        r.playUntil { r.s.screen == Screen.RESULT }; r.run(1.0); shoot(z, r, "result-secured")
    }

    @Test
    fun hudAndResultLabelsTrackModeAndRunTotals() {
        val pen = Pen()
        val painter = ScreenPainter(pen, WorldPainter(pen))
        val bmp = Bitmap.createBitmap(1200, 540, Bitmap.Config.ARGB_8888)
        val c = TextCanvas(bmp)
        val r = Rig()
        r.s.phase = Phase.RUNNING
        r.s.attempt = 1
        painter.hud(c, r.s, r.s.layout.width)
        assertTrue(c.texts.contains("ATTEMPT 1  ·  NORMAL"))

        c.texts.clear()
        r.s.selected = Signals.ENDLESS
        painter.hud(c, r.s, r.s.layout.width)
        assertTrue(c.texts.contains("ATTEMPT 1  ·  ENDLESS"))

        c.texts.clear()
        r.s.selected = 0
        painter.hud(c, r.s, r.s.layout.width)
        assertTrue(c.texts.contains("ATTEMPT 1  ·  NORMAL"))

        c.texts.clear()
        r.s.screen = Screen.RESULT
        r.s.layout.arrange(r.s)
        r.s.outcome = Outcome.REHEARSED
        r.s.jumps = 12
        r.s.onPulse = 7
        painter.result(c, r.s, r.s.layout.width)
        assertTrue(c.texts.contains("On the pulse: 7 of 12 jumps."))
        bmp.recycle()
    }

    private class TextCanvas(bmp: Bitmap) : Canvas(bmp) {
        val texts = ArrayList<String>()
        val boxes = ArrayList<FloatArray>()

        fun clear() {
            texts.clear()
            boxes.clear()
        }

        override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
            texts += text
            val w = paint.measureText(text)
            val left = when (paint.textAlign) {
                Paint.Align.LEFT -> x
                Paint.Align.CENTER -> x - w / 2f
                Paint.Align.RIGHT -> x - w
                else -> x
            }
            boxes += floatArrayOf(left, y + paint.ascent(), left + w, y + paint.descent(), paint.textSize)
        }

        override fun drawText(text: String, start: Int, end: Int, x: Float, y: Float, paint: Paint) {
            drawText(text.substring(start, end), x, y, paint)
        }

        override fun drawPath(path: Path, paint: Paint) = Unit
        override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) = Unit
        override fun drawCircle(cx: Float, cy: Float, radius: Float, paint: Paint) = Unit
        override fun drawArc(left: Float, top: Float, right: Float, bottom: Float, startAngle: Float, sweepAngle: Float, useCenter: Boolean, paint: Paint) = Unit
        override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: Paint) = Unit
        override fun drawLines(pts: FloatArray, offset: Int, count: Int, paint: Paint) = Unit
    }

    @Suppress("DEPRECATION")
    private class RingCanvas(bmp: Bitmap) : Canvas(bmp) {
        val boxes = ArrayList<FloatArray>()
        override fun drawPath(path: Path, paint: Paint) {
            if (paint.style == Paint.Style.STROKE && paint.color == Palette.IVORY && paint.strokeWidth == 2.5f) {
                val r = RectF()
                path.computeBounds(r, false)
                boxes += floatArrayOf(r.left, r.top, r.right, r.bottom)
            }
        }
    }

    @Test
    fun toastSitsAboveHintOrAtItsUsualSpotWithoutHint() {
        val r = Rig(960f)
        r.s.screen = Screen.PLAY
        r.s.phase = Phase.RUNNING
        r.s.toast = "NEW BEST 2%"
        r.s.layout.arrange(r.s)
        fun render(hint: Boolean, toastTime: Float): Bitmap {
            r.s.hint = hint
            r.s.toastTime = toastTime
            val bmp = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888)
            ScreenPainter(Pen(), WorldPainter(Pen())).hud(Canvas(bmp), r.s, 960f)
            return bmp
        }
        fun changedBounds(hint: Boolean): FloatArray {
            val a = render(hint, 0f)
            val b = render(hint, 1.8f)
            var minX = 960
            var minY = 540
            var maxX = -1
            var maxY = -1
            for (y in 0 until 540) for (x in 0 until 960) if (a.getPixel(x, y) != b.getPixel(x, y)) {
                minX = minOf(minX, x); minY = minOf(minY, y)
                maxX = maxOf(maxX, x); maxY = maxOf(maxY, y)
            }
            a.recycle(); b.recycle()
            assertTrue("toast pixels drawn", maxX >= minX && maxY >= minY)
            return floatArrayOf(minX.toFloat(), minY.toFloat(), maxX.toFloat(), maxY.toFloat())
        }

        val withHint = changedBounds(true)
        assertTrue("toast top ${withHint[1]}", withHint[1] >= 72f)
        assertTrue("toast bottom ${withHint[3]} clears the hint plate at 116", withHint[3] <= 113f)
        val withoutHint = changedBounds(false)
        assertTrue("usual toast top ${withoutHint[1]}", withoutHint[1] >= 114f)
        assertTrue("usual toast bottom ${withoutHint[3]}", withoutHint[3] <= 156f)
    }

    @Test
    fun tabletFooterAndResultLinesStayClearOfButtonsAndDoor() {
        val pen = Pen()
        val painter = ScreenPainter(pen, WorldPainter(pen))
        for (w in listOf(720f, 960f)) {
            val bmp = Bitmap.createBitmap(1200, 600, Bitmap.Config.ARGB_8888)
            val c = TextCanvas(bmp)
            for (mode in 0..2) {
                val r = Rig(w, 0f, setup = veteran)
                r.s.screen = Screen.SELECT
                r.s.selected = if (mode == 2) Signals.ENDLESS else 0
                r.s.save.practice = mode == 1
                r.s.layout.arrange(r.s)
                r.s.screenTime = 2f
                c.clear()
                painter.select(c, r.s, w)
                val enter = r.s.layout.find(Action.ENTER)!!
                val first = when (mode) {
                    2 -> "Open Channel never ends; it gets harder."
                    1 -> "Practice flags every phrase and marks take-offs."
                    else -> "Secured: reach the gate"
                }
                val second = when (mode) {
                    2 -> "One life, no flags. Score = beats survived."
                    1 -> "You restart from the last flag; medals need it off."
                    else -> "Flawless: reach it on the first attempt of a run"
                }
                for ((text, size) in listOf(first to 19f, second to (if (mode == 0) 19f else 18f))) {
                    val at = c.texts.indexOf(text)
                    assertTrue("$text drawn at $w", at >= 0)
                    val box = c.boxes[at]
                    assertEquals("$text size at $w", size, box[4], 0.05f)
                    assertTrue("$text right ${box[2]} before ENTER at ${enter.x} at $w", box[2] <= enter.x - 12f)
                }
            }

            for (outcome in listOf(Outcome.SECURED, Outcome.REHEARSED, Outcome.ENDLESS)) {
                val r = Rig(w, 0f, setup = veteran)
                r.s.screen = Screen.RESULT
                r.s.outcome = outcome
                r.s.selected = if (outcome == Outcome.ENDLESS) Signals.ENDLESS else 0
                r.s.save.flawless[0] = false
                r.s.flawlessRun = false
                r.s.newBest = outcome == Outcome.ENDLESS
                r.s.jumps = 12
                r.s.onPulse = 7
                r.s.attempt = 4
                r.s.deaths = 3
                r.s.finalX = 240 * World.BEAT
                r.s.layout.arrange(r.s)
                r.s.screenTime = 2f
                c.clear()
                painter.result(c, r.s, w)
                val doorLeft = r.s.layout.right - 160f - 158f
                val expected = when (outcome) {
                    Outcome.ENDLESS -> listOf("The longest you have held the channel.", "It opens differently every time.")
                    Outcome.REHEARSED -> listOf("3 collisions", "Turn practice off to earn the medal.")
                    Outcome.SECURED -> listOf("4 attempts, 3 collisions.", "Earn the star on the first attempt.")
                } + "On the pulse: 7 of 12 jumps."
                for (text in expected) {
                    val at = c.texts.indexOf(text)
                    assertTrue("$text drawn at $w", at >= 0)
                    val box = c.boxes[at]
                    assertTrue("$text right ${box[2]} before door at $doorLeft ($w)", box[2] <= doorLeft - 4f)
                    assertTrue("$text bottom ${box[3]} above buttons at $w", box[3] < 420f)
                }
            }
            bmp.recycle()
        }
    }

    @Test
    fun focusRingDrawsOnlyAfterKeyFocus() {
        val r = Rig(960f)
        val painter = ScreenPainter(Pen(), WorldPainter(Pen()))
        val bmp = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888)
        val c = RingCanvas(bmp)
        r.s.screen = Screen.SELECT
        r.s.layout.arrange(r.s)
        r.s.screenTime = 2f
        val card = r.s.layout.find(Action.SELECT, 1)!!
        r.s.focusIndex = r.s.layout.spots.indexOf(card)
        r.s.focusByKey = false
        painter.select(c, r.s, 960f)
        assertFalse(hasRing(c, card, 5f))
        r.s.focusByKey = true
        c.boxes.clear()
        painter.select(c, r.s, 960f)
        assertTrue(hasRing(c, card, 5f))

        r.s.screen = Screen.SETTINGS
        r.s.layout.arrange(r.s)
        val music = r.s.layout.find(Action.MUSIC)!!
        r.s.focusIndex = r.s.layout.spots.indexOf(music)
        c.boxes.clear()
        painter.settings(c, r.s, 960f)
        assertTrue(hasRing(c, music, 6f))
        bmp.recycle()
    }

    private fun hasRing(c: RingCanvas, b: Spot, pad: Float): Boolean {
        val top = if (b.slider) b.cy - 21f else b.y - pad
        val bottom = if (b.slider) b.cy + 21f else b.bottom + pad
        return c.boxes.any {
            kotlin.math.abs(it[0] - (b.x - pad)) < 0.5f && kotlin.math.abs(it[1] - top) < 0.5f &&
                kotlin.math.abs(it[2] - (b.right + pad)) < 0.5f && kotlin.math.abs(it[3] - bottom) < 0.5f
        }
    }

    @Test
    fun narrowMultiWindowSizesDrawAndAcceptTouches() {
        val px = 1080
        for (w in listOf(320f, 340f, 396f, 480f, 560f, 640f)) {
            val pw = Math.round(w * px / 540f)
            val bmp = Bitmap.createBitmap(pw, px, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val r = Rig(w, 0f, setup = veteran)
            fun draw(name: String) {
                renderer.draw(c, r.s)
                val seen = HashSet<Int>()
                for (y in 0 until px step px / 24) for (x in 0 until pw step maxOf(1, pw / 40)) seen += bmp.getPixel(x, y)
                assertTrue("$name at $w looks empty", seen.size > 12)
            }
            r.run(0.6); draw("title")
            r.tap(Action.PLAY); r.run(0.6); draw("select")
            r.tap(Action.PRACTICE); draw("select-practice")
            r.tap(Action.SETTINGS); r.run(0.6); draw("settings")
            val offset = r.s.layout.find(Action.OFFSET)!!
            val before = r.save.offsetMs
            r.game.input.push(Input.DOWN, offset.x + offset.w * 0.25f, offset.cy)
            r.game.input.push(Input.UP, offset.x + offset.w * 0.75f, offset.cy)
            r.frame()
            assertTrue("offset drag at $w", r.save.offsetMs > before)
            r.tap(Action.RESET); r.run(0.3); draw("settings-reset")
            r.back(); r.back()
            assertEquals(Screen.SELECT, r.s.screen)
            r.s.outcome = Outcome.SECURED
            r.s.screen = Screen.RESULT
            r.s.layout.arrange(r.s)
            draw("result")
            bmp.recycle()
        }
    }

    @Test
    fun tabletShapeStillFits() {
        val z = Size("tablet", 1024, 768, 0f)
        val r = Rig(720f, 0f, setup = veteran)
        r.run(1.0); shoot(z, r, "title")
        r.tap(Action.PLAY); r.run(1.0); shoot(z, r, "select")
        r.tap(Action.SETTINGS); r.run(1.0); shoot(z, r, "settings")
        r.back(); r.tap(Action.ENTER); r.playUntil { r.s.x > 7000 }; shoot(z, r, "play")
        r.back(); r.run(0.5); shoot(z, r, "pause")
    }
}
