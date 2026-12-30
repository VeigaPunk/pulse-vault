package com.ds4cc.pulsevault.audio

import com.ds4cc.pulsevault.synth.EndlessSong
import com.ds4cc.pulsevault.synth.SECTION_FRAMES
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicIntegerArray

/** Stereo PCM addressed by song frame. [read] runs on the audio thread and must not block. */
interface MusicSource {
    /** Song length in frames, or [Long.MAX_VALUE]. */
    val length: Long
    /** Copies [frames] frames starting at [from]; anything unavailable is left silent. */
    fun read(from: Long, out: ShortArray, outFrame: Int, frames: Int)
}

class TrackSource(private val pcm: ShortArray) : MusicSource {
    override val length = (pcm.size / 2).toLong()
    override fun read(from: Long, out: ShortArray, outFrame: Int, frames: Int) {
        val n = minOf(frames.toLong(), length - from).toInt()
        if (n > 0) System.arraycopy(pcm, (from * 2).toInt(), out, outFrame * 2, n * 2)
    }
}

/**
 * Open Channel's music: sections are rendered in order into a ring of four, always at least one
 * whole section (8 s) ahead of the reader. A slot is only rewritten once the reader is two
 * sections past it, so reader and writer never share one.
 */
class EndlessSource(seed: Long, private val worker: Executor) : MusicSource {
    override val length = Long.MAX_VALUE
    private val song = EndlessSong(seed)
    private val slots = Array(SLOTS) { ShortArray(SECTION_FRAMES * 2) }
    private val tags = AtomicIntegerArray(IntArray(SLOTS) { -1 })
    @Volatile private var wanted = -1
    private var rendered = 0
    @Volatile var closed = false

    /** Renders up to and including [section]; called on the worker only. */
    fun renderThrough(section: Int, cancelled: () -> Boolean = { false }) {
        try {
            while (!closed && rendered <= section && !cancelled()) {
                val slot = rendered % SLOTS
                tags.set(slot, -1)
                song.renderNext(slots[slot], 0)
                tags.set(slot, rendered)
                rendered++
            }
        } catch (_: OutOfMemoryError) {
            closed = true
        } catch (_: RuntimeException) {
            closed = true
        }
    }

    override fun read(from: Long, out: ShortArray, outFrame: Int, frames: Int) {
        var pos = from
        var at = outFrame
        var left = frames
        while (left > 0) {
            val section = (pos / SECTION_FRAMES).toInt()
            val inside = (pos % SECTION_FRAMES).toInt()
            val n = minOf(left, SECTION_FRAMES - inside)
            val slot = section % SLOTS
            if (tags.get(slot) == section) System.arraycopy(slots[slot], inside * 2, out, at * 2, n * 2)
            request(section + 1)
            pos += n
            at += n
            left -= n
        }
    }

    private fun request(section: Int) {
        if (section <= wanted || closed) return
        wanted = section
        try {
            worker.execute { renderThrough(section) }
        } catch (_: RejectedExecutionException) {
            closed = true
        }
    }

    private companion object {
        const val SLOTS = 4
    }
}
