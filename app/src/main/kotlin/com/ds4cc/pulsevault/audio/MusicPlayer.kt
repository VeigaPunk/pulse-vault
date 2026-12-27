package com.ds4cc.pulsevault.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.Process
import android.util.Log
import com.ds4cc.pulsevault.synth.SAMPLE_RATE
import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * One streaming [AudioTrack] that never stops while the app is in front: silence is written when
 * there is no music. That gives a continuous output timeline, so a song can be placed on it to
 * the sample and the audio clock stays valid across restarts, without flush/warm-up glitches.
 *
 * Threads: [start], [cut] and [songTime] are called by the game thread; the track itself is only
 * touched by the player thread. Shared fields are guarded by [lock].
 */
class MusicPlayer {
    private val lock = Object()

    /** Each opened output has its own flag, so a slow old thread can never be revived by a new one. */
    private class Session { @Volatile var running = true }
    private var session: Session? = null
    private var thread: Thread? = null

    // Request from the game thread.
    private var pending = false
    private var pendingSource: MusicSource? = null
    private var pendingSong = 0L
    private var pendingAt = 0L
    private var pendingGain = 0f
    private var pendingLoopStart = -1L
    private var pendingLoopEnd = -1L

    // Placement of the current song on the output timeline: frame [anchorOut] carries [anchorSong].
    private var placed = false
    private var anchorOut = 0L
    private var anchorSong = 0L
    private var loopStart = -1L
    private var loopEnd = -1L

    // Output clock: frame [clockFrame] reached the listener at [clockNanos].
    private var clockValid = false
    private var clockFrame = 0L
    private var clockNanos = 0L

    @Volatile var volume = 1f
    @Volatile var offsetMs = 0

    val active: Boolean get() = synchronized(lock) { pending || placed }

    fun open() {
        if (thread != null) return
        val s = Session()
        session = s
        synchronized(lock) {
            pending = false
            placed = false
            clockValid = false
        }
        thread = Thread({ loop(s) }, "pulse-music").also { it.start() }
    }

    fun close() {
        val t = thread ?: return
        session?.running = false
        session = null
        thread = null
        try {
            t.join(600)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        synchronized(lock) {
            pending = false
            pendingSource = null
            placed = false
            clockValid = false
        }
    }

    /** Song second [songSec] should be heard at [atNanos]. */
    fun start(source: MusicSource, songSec: Double, atNanos: Long, gain: Float, loopStartSec: Double, loopEndSec: Double) {
        synchronized(lock) {
            pending = true
            pendingSource = source
            pendingSong = Math.round(songSec * SAMPLE_RATE)
            pendingAt = atNanos - offsetMs * 1_000_000L
            pendingGain = gain
            pendingLoopStart = if (loopStartSec < 0) -1 else Math.round(loopStartSec * SAMPLE_RATE)
            pendingLoopEnd = if (loopStartSec < 0) -1 else Math.round(loopEndSec * SAMPLE_RATE)
            placed = false
        }
    }

    fun cut() {
        synchronized(lock) {
            pending = true
            pendingSource = null
            placed = false
        }
    }

    fun songTime(atNanos: Long): Double = synchronized(lock) {
        if (!placed || !clockValid) return Double.NaN
        val frame = clockFrame + (atNanos - offsetMs * 1_000_000L - clockNanos) * SAMPLE_RATE / 1e9
        wrap(anchorSong + frame - anchorOut) / SAMPLE_RATE
    }

    private fun wrap(song: Double): Double =
        if (loopEnd > loopStart && song >= loopEnd) loopStart + (song - loopEnd) % (loopEnd - loopStart) else song

    // ---- Player thread -------------------------------------------------------------------

    private fun build(): AudioTrack? = try {
        val min = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
            )
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(SAMPLE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build(),
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(maxOf(min, CHUNK * 4 * 4))
            .build()
        if (track.state == AudioTrack.STATE_INITIALIZED) track else {
            track.release()
            null
        }
    } catch (e: RuntimeException) {
        // UnsupportedOperationException or IllegalArgumentException: play on without music.
        Log.w(TAG, "No music output", e)
        null
    }

    private fun loop(session: Session) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        // The outer loop only repeats when an output dies, for example because its device vanished.
        while (session.running) {
            val track = build()
            if (track != null) {
                try {
                    stream(track, session)
                } catch (e: IllegalStateException) {
                    Log.w(TAG, "Music output stopped", e)
                } finally {
                    try {
                        track.pause()
                        track.flush()
                    } catch (_: IllegalStateException) {
                    }
                    track.release()
                }
            }
            if (!session.running) return
            synchronized(lock) {
                placed = false
                clockValid = false
            }
            Thread.sleep(if (track == null) 1000 else 150)
        }
    }

    private fun stream(track: AudioTrack, session: Session) {
        val chunk = ShortArray(CHUNK * 2)
        // Typed as Buffer because ByteBuffer.clear() only returns ByteBuffer on newer platforms.
        val data = ByteBuffer.allocateDirect(CHUNK * 4).order(ByteOrder.nativeOrder())
        val bytes: Buffer = data
        val view = data.asShortBuffer()
        val shorts: Buffer = view
        val stamp = AudioTimestamp()
        stamped = false
        var written = 0L
        var lastStamp = 0L
        var source: MusicSource? = null
        var gain = 0f
        var level = 0f
        var fadeIn = 1f
        /** Output frame at which the last cut took effect; the track is muted until it has played. */
        var mutedUntil = -1L

        // A short queue keeps restarts tight: the music for a respawn is written after the death.
        // If the device cannot keep up, underruns lengthen it again step by step.
        var queue = track.setBufferSizeInFrames(CHUNK * 4)
        var underruns = track.underrunCount
        track.play()
        while (session.running) {
            val nowNanos = System.nanoTime()
            val head = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
            if (updateClock(track, stamp, head, written, nowNanos, nowNanos - lastStamp > STAMP_INTERVAL)) lastStamp = nowNanos
            val u = track.underrunCount
            if (u != underruns) {
                underruns = u
                if (queue in 1 until track.bufferCapacityInFrames) queue = track.setBufferSizeInFrames(queue + CHUNK)
            }

            synchronized(lock) {
                if (pending) {
                    // Drop what is still buffered by muting the output until it has been played.
                    if (source != null && written > head) {
                        track.setVolume(0f)
                        mutedUntil = written
                    }
                    pending = false
                    source = pendingSource
                    val s = source
                    if (s != null) {
                        var out = clockFrame + (pendingAt - clockNanos) * SAMPLE_RATE / 1_000_000_000L
                        var song = pendingSong
                        if (out < written) {
                            // Too late for the exact start: join the song where it should already be.
                            song += written - out
                            out = written
                        }
                        anchorOut = out
                        anchorSong = song
                        loopStart = pendingLoopStart
                        loopEnd = pendingLoopEnd
                        gain = pendingGain
                        fadeIn = 0f
                        placed = true
                    }
                }
            }
            if (mutedUntil >= 0 && head >= mutedUntil) {
                track.setVolume(1f)
                mutedUntil = -1
            }

            chunk.fill(0)
            val s = source
            if (s != null) {
                if (fill(s, chunk, written)) {
                    val target = gain * volume * volume
                    var l = level
                    var f = fadeIn
                    for (i in 0 until CHUNK) {
                        l += (target - l) * 0.004f
                        if (f < 1f) f = minOf(1f, f + FADE_STEP)
                        val g = l * f
                        chunk[i * 2] = (chunk[i * 2] * g).toInt().toShort()
                        chunk[i * 2 + 1] = (chunk[i * 2 + 1] * g).toInt().toShort()
                    }
                    level = l
                    fadeIn = f
                } else {
                    level = gain * volume * volume
                    if (finished(s, written)) {
                        source = null
                        synchronized(lock) { if (!pending) placed = false }
                    }
                }
            }
            shorts.clear()
            view.put(chunk)
            bytes.clear()
            var done = 0
            while (done < CHUNK * 4 && session.running) {
                val n = track.write(data, CHUNK * 4 - done, AudioTrack.WRITE_BLOCKING)
                if (n < 0) {
                    Log.w(TAG, "write failed: $n")
                    return
                }
                if (n == 0) Thread.sleep(2)
                done += n
            }
            written += CHUNK
        }
    }

    /** Copies song audio for output frames [out until out + CHUNK]; false if none falls in there. */
    private fun fill(s: MusicSource, chunk: ShortArray, out: Long): Boolean {
        var i = 0
        var any = false
        while (i < CHUNK) {
            var song = anchorSong + (out + i - anchorOut)
            if (out + i < anchorOut || song < 0) {
                val skip = maxOf(anchorOut - out - i, -song)
                if (skip >= CHUNK - i) return any
                i += skip.toInt()
                continue
            }
            var n = CHUNK - i
            if (loopEnd > loopStart) {
                if (song >= loopEnd) song = loopStart + (song - loopEnd) % (loopEnd - loopStart)
                n = minOf(n.toLong(), loopEnd - song).toInt()
            }
            if (song >= s.length) return any
            s.read(song, chunk, i, n)
            any = true
            i += n
        }
        return any
    }

    private fun finished(s: MusicSource, out: Long) =
        loopEnd <= loopStart && out >= anchorOut && anchorSong + (out - anchorOut) >= s.length

    /** Refreshes the output clock; returns true when a real timestamp was used. */
    private fun updateClock(track: AudioTrack, stamp: AudioTimestamp, head: Long, written: Long, now: Long, due: Boolean): Boolean {
        if (due && track.getTimestamp(stamp)) {
            val sane = stamp.framePosition in maxOf(0L, head - SAMPLE_RATE)..written &&
                stamp.framePosition > 0 && now - stamp.nanoTime in -200_000_000L..1_000_000_000L
            if (sane) {
                synchronized(lock) {
                    clockFrame = stamp.framePosition
                    clockNanos = stamp.nanoTime
                    clockValid = true
                }
                stamped = true
                return true
            }
        }
        // No timestamp yet (or the device never provides one): estimate from the mixer position.
        if (!stamped || now - clockNanos > STAMP_STALE) synchronized(lock) {
            clockFrame = maxOf(0L, head - FALLBACK_LATENCY)
            clockNanos = now
            clockValid = true
        }
        return false
    }

    /** Player thread only: true once this output has delivered a usable timestamp. */
    private var stamped = false

    private companion object {
        const val TAG = "PulseVault"
        /** Frames per write, about 11.6 ms. */
        const val CHUNK = 512
        const val FADE_STEP = 1f / 220
        const val STAMP_INTERVAL = 100_000_000L
        const val STAMP_STALE = 1_500_000_000L
        /** Typical mixer-to-speaker delay when the device reports no timestamps: 45 ms. */
        const val FALLBACK_LATENCY = SAMPLE_RATE * 45L / 1000
    }
}
