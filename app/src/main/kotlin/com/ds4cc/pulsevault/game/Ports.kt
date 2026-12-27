package com.ds4cc.pulsevault.game

import com.ds4cc.pulsevault.synth.Sfx

/** What the game needs from an audio engine. All calls are made from the game thread. */
interface AudioPort {
    /**
     * Starts producing music for [track] in the background. Repeating the current request is free;
     * a different one silences whatever is playing.
     */
    fun prepare(track: Int, seed: Long)
    fun isReady(track: Int, seed: Long): Boolean
    /** Render progress of the current [prepare], 0..1. */
    val progress: Float

    /**
     * Schedules the prepared music so that [songSec] is *heard* at [atNanos]
     * (System.nanoTime base). A negative [songSec] is silence before the song. Whatever was
     * playing is silenced at once. With a loop range the song wraps from [loopEnd] to [loopStart].
     */
    fun start(songSec: Double, atNanos: Long, gain: Float, loopStart: Double = -1.0, loopEnd: Double = -1.0)
    fun cut()
    /** True while music is scheduled or sounding. */
    val active: Boolean
    /** Song position heard at [atNanos] (System.nanoTime base) including the user's offset; NaN if unknown. */
    fun songTime(atNanos: Long): Double

    fun setMix(music: Float, sfx: Float, offsetMs: Int)
    fun play(sfx: Sfx)
}

enum class Buzz { TICK, FLAG, DEATH, CLEAR }

/** Everything else the platform provides. */
interface HostPort {
    fun buzz(kind: Buzz)
    fun keepScreenOn(on: Boolean)
    fun exit()
    /** Seconds between a frame's timestamp and that frame being visible. */
    val displayLag: Double
}
