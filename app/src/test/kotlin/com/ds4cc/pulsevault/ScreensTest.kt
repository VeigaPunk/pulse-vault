package com.ds4cc.pulsevault

import android.graphics.Bitmap
import android.graphics.Canvas
import com.ds4cc.pulsevault.core.World
import com.ds4cc.pulsevault.game.Action
import com.ds4cc.pulsevault.game.Phase
import com.ds4cc.pulsevault.game.Rig
import com.ds4cc.pulsevault.game.Screen
import com.ds4cc.pulsevault.render.GameRenderer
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
