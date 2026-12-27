package com.ds4cc.pulsevault.synth

import com.ds4cc.pulsevault.core.Signals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

class SynthTest {
    private class Stats(val peak: Int, val rms: Double)

    private fun stats(s: ShortArray, from: Int = 0, to: Int = s.size): Stats {
        var p = 0
        var e = 0.0
        for (i in from until to) {
            p = maxOf(p, abs(s[i].toInt()))
            e += s[i].toDouble() * s[i]
        }
        return Stats(p, sqrt(e / (to - from)) / 32768)
    }

    private fun wav(name: String, pcm: ShortArray, channels: Int) {
        val dir = File("build/audio").apply { mkdirs() }
        val b = ByteBuffer.allocate(44 + pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + pcm.size * 2).put("WAVEfmt ".toByteArray()).putInt(16)
        b.putShort(1).putShort(channels.toShort()).putInt(SAMPLE_RATE).putInt(SAMPLE_RATE * channels * 2)
        b.putShort((channels * 2).toShort()).putShort(16).put("data".toByteArray()).putInt(pcm.size * 2)
        for (s in pcm) b.putShort(s)
        DataOutputStream(File(dir, "$name.wav").outputStream().buffered()).use { it.write(b.array()) }
    }

    @Test
    fun everySignalRendersCleanly() {
        for (s in Signals.all) {
            val t0 = System.nanoTime()
            val pcm = SignalSong(s).render()!!
            val ms = (System.nanoTime() - t0) / 1_000_000
            val st = stats(pcm)
            val sections = s.composition.indices.map { stats(pcm, it * SECTION_FRAMES * 2, (it + 1) * SECTION_FRAMES * 2) }
            println("SYNTH ${s.name}: ${pcm.size / 2 / SAMPLE_RATE}s in ${ms}ms peak=${"%.3f".format(st.peak / 32768.0)} rms=${"%.3f".format(st.rms)} " +
                "sections=${sections.joinToString(" ") { "%.2f".format(it.rms) }}")
            wav(s.name.lowercase().replace(' ', '-'), pcm, 2)
            assertEquals((s.lengthSeconds + 4) * SAMPLE_RATE * 2, pcm.size)
            assertTrue("no clipping", st.peak < 32000)
            assertTrue("uses the range", st.peak > 20000)
            assertTrue("sane loudness ${st.rms}", st.rms in 0.10..0.26)
            for ((i, x) in sections.withIndex()) assertTrue("section $i audible", x.rms > 0.03)
            assertTrue("builds", sections.last().rms > sections.first().rms * 1.2)
            assertTrue("coda ends silent", abs(pcm[pcm.size - 2].toInt()) < 40)
        }
    }

    @Test
    fun endlessRendersInOrderAndIsDeterministic() {
        val a = EndlessSong(99)
        val b = EndlessSong(99)
        val n = 18
        val all = ShortArray(SECTION_FRAMES * 2 * n)
        var worst = 0L
        for (i in 0 until n) {
            val t0 = System.nanoTime()
            assertEquals(i, a.renderNext(all, i * SECTION_FRAMES * 2))
            worst = maxOf(worst, (System.nanoTime() - t0) / 1_000_000)
        }
        val again = ShortArray(SECTION_FRAMES * 2)
        repeat(5) { b.renderNext(again, 0) }
        assertArrayEquals(all.copyOfRange(4 * SECTION_FRAMES * 2, 5 * SECTION_FRAMES * 2), again)
        val st = stats(all)
        println("SYNTH endless: worst section ${worst}ms peak=${st.peak / 32768.0} rms=${st.rms}")
        wav("open-channel", all, 2)
        assertTrue(st.peak < 32000 && st.rms in 0.10..0.26)
    }

    @Test
    fun cancelStopsEarly() {
        var calls = 0
        assertEquals(null, SignalSong(Signals.all[0]).render(cancelled = { ++calls > 2 }))
    }

    @Test
    fun sfxAreShortAudibleAndClean() {
        for (s in Signals.all) for (f in Sfx.entries) {
            val pcm = SfxBank.render(f, s)
            val st = stats(pcm)
            assertTrue("$f peak ${st.peak}", st.peak in 5000..32000)
            assertTrue("$f ends quiet", abs(pcm.last().toInt()) < 400)
            if (f == Sfx.JUMP || f == Sfx.LAND || f == Sfx.TAP) assertTrue(pcm.size < SAMPLE_RATE / 10)
            if (s.index == 0) wav("sfx-${f.name.lowercase()}", pcm, 1)
        }
    }
}
