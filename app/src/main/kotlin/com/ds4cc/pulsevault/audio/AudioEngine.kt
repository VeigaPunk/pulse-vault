package com.ds4cc.pulsevault.audio

import android.util.Log
import com.ds4cc.pulsevault.core.Signals
import com.ds4cc.pulsevault.game.AudioPort
import com.ds4cc.pulsevault.synth.Sfx
import com.ds4cc.pulsevault.synth.SignalSong
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/**
 * Ties the synthesizer to the outputs. Music is rendered on one worker thread and kept in memory
 * for the selected signal only; outputs are opened and closed with the activity while rendered
 * music survives.
 */
class AudioEngine : AudioPort {
    /** One request for music. A newer request marks it cancelled. */
    private class Job(val track: Int, val seed: Long) {
        @Volatile var cancelled = false
        @Volatile var progress = 0f
        @Volatile var source: MusicSource? = null
        @Volatile var loadingEndless: EndlessSource? = null
        /** Set when rendering failed; the run then plays without music rather than hanging. */
        @Volatile var failed = false
    }

    private val worker: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "pulse-synth").apply { priority = Thread.NORM_PRIORITY - 1 }
    }
    private val music = MusicPlayer()
    private val sfx = SfxPlayer()
    @Volatile private var job: Job? = null
    /** Read by the UI thread in [resume]. */
    @Volatile private var tuned = 0

    // Lifecycle, called on the UI thread.
    fun resume() {
        music.open()
        sfx.open(tuned)
    }

    fun suspend() {
        music.close()
        sfx.close()
    }

    fun shutdown() {
        suspend()
        job?.cancel()
        worker.shutdown()
    }

    private fun Job.cancel() {
        cancelled = true
        (source as? EndlessSource)?.closed = true
        loadingEndless?.closed = true
    }

    override fun prepare(track: Int, seed: Long) {
        val current = job
        if (current != null && current.track == track && current.seed == seed) return
        current?.cancel()
        music.cut()
        val next = Job(track, seed)
        // Drops the previous signal's PCM before the next one is allocated.
        job = next
        if (tuned != track) {
            tuned = track
            sfx.tune(track)
        }
        try {
            worker.execute { render(next) }
        } catch (_: RejectedExecutionException) {
            next.failed = true
        }
    }

    private fun render(j: Job) {
        if (j.cancelled) return
        try {
            if (j.track == Signals.ENDLESS) {
                val s = EndlessSource(j.seed, worker)
                j.loadingEndless = s
                try {
                    s.renderThrough(0) { j.cancelled }
                    if (j.cancelled) return
                    j.progress = 0.6f
                    if (!s.closed) s.renderThrough(1) { j.cancelled }
                    if (j.cancelled) return
                    if (s.closed) j.failed = true else j.source = s
                    if (j.cancelled) s.closed = true
                } finally {
                    j.loadingEndless = null
                }
            } else {
                val pcm = SignalSong(Signals.all[j.track]).render({ j.progress = it }, { j.cancelled })
                if (pcm != null) j.source = TrackSource(pcm)
            }
        } catch (e: OutOfMemoryError) {
            Log.w("PulseVault", "Not enough memory for music", e)
            j.failed = true
        } catch (e: RuntimeException) {
            Log.w("PulseVault", "Music rendering failed", e)
            j.failed = true
        }
    }

    override fun isReady(track: Int, seed: Long): Boolean {
        val j = job ?: return false
        return j.track == track && j.seed == seed && (j.source != null || j.failed)
    }

    override val progress: Float get() = job?.progress ?: 0f

    override fun start(songSec: Double, atNanos: Long, gain: Float, loopStart: Double, loopEnd: Double) {
        val source = job?.source ?: return
        music.start(source, songSec, atNanos, gain, loopStart, loopEnd)
    }

    override fun cut() = music.cut()
    override val active: Boolean get() = music.active
    override fun songTime(atNanos: Long): Double = music.songTime(atNanos)

    override fun setMix(music: Float, sfx: Float, offsetMs: Int) {
        this.music.volume = music
        this.music.offsetMs = offsetMs
        this.sfx.volume = sfx
    }

    override fun play(sfx: Sfx) = this.sfx.play(sfx)
}
