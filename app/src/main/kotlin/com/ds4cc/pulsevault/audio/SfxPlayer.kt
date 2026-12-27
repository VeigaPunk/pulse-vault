package com.ds4cc.pulsevault.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.Process
import android.util.Log
import com.ds4cc.pulsevault.core.Signals
import com.ds4cc.pulsevault.synth.SAMPLE_RATE
import com.ds4cc.pulsevault.synth.Sfx
import com.ds4cc.pulsevault.synth.SfxBank
import java.util.concurrent.ArrayBlockingQueue

/**
 * One-shot sounds on preloaded static tracks. All track work happens on a dedicated thread, so a
 * slow audio service can never stall a frame. Commands are small integers, which are not boxed anew.
 */
class SfxPlayer {
    private var thread: Thread? = null
    @Volatile private var queue = ArrayBlockingQueue<Int>(32)
    @Volatile var volume = 0.7f

    fun open(track: Int) {
        if (thread != null) return
        val q = ArrayBlockingQueue<Int>(32)
        queue = q
        thread = Thread({ loop(q, track) }, "pulse-sfx").also { it.start() }
    }

    fun close() {
        val t = thread ?: return
        thread = null
        queue.clear()
        queue.offer(QUIT)
        try {
            t.join(400)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    fun play(sfx: Sfx) {
        if (volume > 0f) queue.offer(sfx.ordinal)
    }

    /** Retunes every sound to the key of [track]. */
    fun tune(track: Int) {
        queue.offer(TUNE + track)
    }

    private fun loop(q: ArrayBlockingQueue<Int>, first: Int) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val sounds = arrayOfNulls<AudioTrack>(Sfx.entries.size)
        var tuned = first
        load(sounds, tuned)
        try {
            while (true) {
                val c = q.take()
                when {
                    c == QUIT -> return
                    c >= TUNE -> if (c - TUNE != tuned) {
                        tuned = c - TUNE
                        load(sounds, tuned)
                    }
                    else -> sounds[c]?.let { fire(it) }
                }
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            for (t in sounds) t?.release()
        }
    }

    private fun fire(t: AudioTrack) {
        try {
            if (t.playState != AudioTrack.PLAYSTATE_STOPPED) t.stop()
            t.reloadStaticData()
            t.setVolume(volume * volume)
            t.play()
        } catch (e: IllegalStateException) {
            Log.w("PulseVault", "Sound skipped", e)
        }
    }

    private fun load(sounds: Array<AudioTrack?>, track: Int) {
        val signal = Signals.get(track)
        for (s in Sfx.entries) {
            sounds[s.ordinal]?.release()
            sounds[s.ordinal] = build(SfxBank.render(s, signal))
        }
    }

    private fun build(pcm: ShortArray): AudioTrack? = try {
        val b = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(SAMPLE_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
        if (Build.VERSION.SDK_INT >= 26) b.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        val t = b.build()
        // A static track only reports INITIALIZED once its data is in place.
        t.write(pcm, 0, pcm.size)
        if (t.state == AudioTrack.STATE_INITIALIZED) t else {
            t.release()
            null
        }
    } catch (e: RuntimeException) {
        Log.w("PulseVault", "Sound unavailable", e)
        null
    }

    private companion object {
        const val QUIT = 99
        const val TUNE = 100
    }
}
