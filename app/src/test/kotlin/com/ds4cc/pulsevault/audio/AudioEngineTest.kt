package com.ds4cc.pulsevault.audio

import com.ds4cc.pulsevault.core.Signals
import com.ds4cc.pulsevault.synth.EndlessSong
import com.ds4cc.pulsevault.synth.SAMPLE_RATE
import com.ds4cc.pulsevault.synth.SECTION_FRAMES
import com.ds4cc.pulsevault.synth.Sfx
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAudioTrack
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger

/** Exercises the real threads against Robolectric's fake AudioTrack. It proves control flow, not sound. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24, 26, 35])
class AudioEngineTest {
    private fun await(what: String, seconds: Double = 20.0, done: () -> Boolean) {
        val end = System.nanoTime() + (seconds * 1e9).toLong()
        while (!done()) {
            if (System.nanoTime() > end) throw AssertionError("timed out: $what; " + Thread.getAllStackTraces().filterKeys { it.name.startsWith("pulse") }
                .map { (t, f) -> t.name + " " + f.take(8).joinToString(" < ") })
            Thread.sleep(3)
        }
    }

    @Test
    fun preparesPlaysCutsAndSurvivesSuspend() {
        val loud = AtomicInteger()
        ShadowAudioTrack.addAudioDataListener { _, data, _ ->
            var peak = 0
            for (i in 1 until data.size step 2) peak = maxOf(peak, kotlin.math.abs(data[i].toInt()))
            if (peak > 20) loud.incrementAndGet()
            // The fake accepts data instantly; pace it like a device so songs do not end at once.
            Thread.sleep(8)
        }
        val e = AudioEngine()
        e.setMix(1f, 1f, 0)
        e.resume()
        assertFalse(e.active)
        e.prepare(0, 1)
        e.prepare(2, 1)
        assertFalse("a superseded request never reports ready", e.isReady(0, 1))
        await("render") { e.isReady(2, 1) }
        e.start(16.0, System.nanoTime() + 50_000_000, 1f)
        assertTrue(e.active)
        await("song clock") { !e.songTime(System.nanoTime()).isNaN() }
        await("sound") { loud.get() > 0 }
        e.cut()
        await("cut") { !e.active }
        assertTrue(e.songTime(System.nanoTime()).isNaN())
        for (s in Sfx.entries) e.play(s)
        e.suspend()
        e.suspend()
        e.resume()
        assertTrue("music survives a trip to the background", e.isReady(2, 1))
        assertFalse(e.active)
        e.start(0.0, System.nanoTime(), 1f)
        await("clock after resume") { !e.songTime(System.nanoTime()).isNaN() }
        e.prepare(Signals.ENDLESS, 77)
        await("endless") { e.isReady(Signals.ENDLESS, 77) }
        e.start(0.0, System.nanoTime(), 1f)
        await("endless clock") { !e.songTime(System.nanoTime()).isNaN() }
        e.shutdown()
        e.shutdown()
    }

    @Test
    fun endlessSourceStaysAheadOfTheReader() {
        val s = EndlessSource(5, Executor { it.run() })
        s.renderThrough(1)
        val song = EndlessSong(5)
        val want = ShortArray(SECTION_FRAMES * 2)
        val step = SAMPLE_RATE
        for (section in 0 until 7) {
            song.renderNext(want, 0)
            val got = ShortArray(SECTION_FRAMES * 2)
            for (i in 0 until SECTION_FRAMES / step) s.read(section * SECTION_FRAMES.toLong() + i * step, got, i * step, step)
            assertArrayEquals("section $section", want, got)
        }
        // A read across a section border is stitched from both.
        val across = ShortArray(200)
        s.read(6L * SECTION_FRAMES - 50, across, 0, 100)
        assertEquals(want[0], across[100])
    }
}
