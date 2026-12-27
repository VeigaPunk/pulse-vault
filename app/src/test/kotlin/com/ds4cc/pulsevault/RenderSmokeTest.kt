package com.ds4cc.pulsevault

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** Proves real Skia rendering works on the JVM so screens can be captured as PNG without a device. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class RenderSmokeTest {
    @Test
    fun rendersToPng() {
        val bmp = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, 360f, Color.rgb(40, 30, 60), Color.rgb(10, 12, 20), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 640f, 360f, p)
        p.shader = null
        p.color = Color.rgb(233, 173, 102)
        p.textSize = 48f
        c.drawText("PULSE VAULT", 40f, 200f, p)
        c.drawCircle(500f, 120f, 50f, p)
        val out = File("build/screens").apply { mkdirs() }
        FileOutputStream(File(out, "smoke.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(bmp.getPixel(500, 120) == Color.rgb(233, 173, 102))
    }
}
