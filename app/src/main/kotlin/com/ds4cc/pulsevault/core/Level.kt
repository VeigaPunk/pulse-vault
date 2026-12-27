package com.ds4cc.pulsevault.core

/** World and physics constants. Units are logical: the screen is always 540 units tall. */
object World {
    const val HEIGHT = 540.0
    /** Y of the ground line. */
    const val GROUND = 428.0
    /** Side of the player cell. */
    const val CELL = 34.0
    const val DT = 1.0 / 120.0
    const val SPEED = 360.0
    const val GRAVITY = 2600.0
    const val JUMP = 880.0
    /** Horizontal units per beat; at [SPEED] this is exactly 120 BPM. */
    const val BEAT = 180.0
    const val BEAT_SECONDS = BEAT / SPEED
    const val JUMP_BUFFER = 0.09
    const val DEATH_TIME = 0.158
    const val SPIN = 4.2
    const val PHRASE_BEATS = 16
    const val RUNWAY_BEATS = 4
    const val PHRASE_LENGTH = PHRASE_BEATS * BEAT
}

enum class Kind { SPIKE, GAP, BLOCK }

class Obstacle(val kind: Kind, val x: Double, val w: Double, val h: Double) {
    val right: Double get() = x + w
    override fun toString() = "$kind@$x w$w h$h"
}

/**
 * Append-only level geometry. Fixed signals are built once; the endless level keeps
 * appending phrases ahead of the player, so [obstacles] is always sorted by x.
 */
open class Level(val gapWidth: Double) {
    val obstacles = ArrayList<Obstacle>(128)
    val flags = ArrayList<Double>(16)
    /** One entry per phrase, for example "s...s...d...". */
    val phrases = ArrayList<String>(16)
    open val end: Double get() = phrases.size * World.PHRASE_LENGTH

    /** Makes sure geometry exists at least up to [x]. Fixed levels have nothing to do. */
    open fun ensure(x: Double) = Unit

    protected fun append(pattern: String, gap: Double) {
        val k = phrases.size
        val base = (k * World.PHRASE_BEATS + World.RUNWAY_BEATS) * World.BEAT
        flags.add(k * World.PHRASE_LENGTH)
        phrases.add(pattern)
        for (j in pattern.indices) {
            val x = base + j * World.BEAT
            when (pattern[j]) {
                's' -> spikes(x, 1)
                'd' -> spikes(x, 2)
                't' -> spikes(x, 3)
                'g' -> obstacles.add(Obstacle(Kind.GAP, x, gap, 0.0))
                'b' -> obstacles.add(Obstacle(Kind.BLOCK, x, 120.0, 64.0))
                'h' -> obstacles.add(Obstacle(Kind.BLOCK, x, 110.0, 100.0))
            }
        }
    }

    private fun spikes(x: Double, n: Int) {
        for (q in 0 until n) obstacles.add(Obstacle(Kind.SPIKE, x + q * 36, 36.0, 34.0))
    }
}

/** One of the five authored signals. */
class SignalLevel(val signal: Signal) : Level(signal.gapWidth) {
    init {
        for (p in signal.composition) append(Phrases.pattern(p), gapWidth)
    }
}

/** The phrase vocabulary: twelve one-letter phrases of twelve beats each. */
object Phrases {
    private val table = arrayOf(
        "s...s...d...", // A
        "g...s...b...", // B
        "d...b...g...", // C
        "b...s...t...", // D
        "g...d...h...", // E
        "t...g...b...", // F
        "h...d...g...", // G
        "d..s..b.....", // H
        "g...t...h...", // I
        "b..d..g.....", // J
        "t..b..d.....", // K
        "h...g...t...", // L
    )
    const val COUNT = 12
    fun pattern(letter: Char): String = table[letter - 'A']
}

/** Identity of a signal: everything that is authored rather than derived. */
class Signal(
    val index: Int,
    val name: String,
    val color: Int,
    /** MIDI note of the key centre. */
    val root: Int,
    /** Eight-note motif in semitones above the root. */
    val motif: IntArray,
    val composition: String,
) {
    val gapWidth: Double get() = if (index > 2) 178.0 else 160.0
    val lengthSeconds: Int get() = (composition.length * World.PHRASE_LENGTH / World.SPEED).toInt()
}

object Signals {
    const val COUNT = 5
    /** Index used for Open Channel wherever a track index is expected. */
    const val ENDLESS = 5

    val all = arrayOf(
        Signal(0, "Amber Signal", 0xFFE9AD66.toInt(), 45, intArrayOf(0, 7, 12, 7, 3, 7, 10, 7), "AABACBDACD"),
        Signal(1, "Glass Circuit", 0xFF91DFD8.toInt(), 50, intArrayOf(0, 12, 7, 3, 0, 10, 7, 5), "BCDBEDCFEBF"),
        Signal(2, "Violet Current", 0xFFD9A6ED.toInt(), 48, intArrayOf(0, 3, 7, 10, 12, 10, 7, 3), "CEFGDFHEGFHD"),
        Signal(3, "Blue Hour", 0xFF8BBBED.toInt(), 43, intArrayOf(0, 7, 5, 12, 10, 7, 3, 5), "EGIHFJIGHJIFL"),
        Signal(4, "Last Transmission", 0xFFF39C9C.toInt(), 52, intArrayOf(0, 12, 10, 7, 3, 7, 15, 12), "GIKJLHKILJKLIK"),
    )

    /** Open Channel: the endless signal. Its geometry comes from [EndlessLevel]. */
    val endless = Signal(ENDLESS, "Open Channel", 0xFFC9D98A.toInt(), 47, intArrayOf(0, 3, 7, 14, 12, 7, 10, 5), "")

    fun get(i: Int): Signal = if (i == ENDLESS) endless else all[i]
}

/** The moment, relative to an obstacle's beat, at which a jump is musically and physically right. */
object Cues {
    /**
     * Sixteenth notes before the beat on which the music plays the pickup for obstacle [c].
     * Taking off exactly on the pickup clears every phrase (asserted in tests).
     */
    fun pickupSixteenths(c: Char): Int = when (c) {
        'g' -> 1
        'h' -> 3
        's', 'd', 't', 'b' -> 2
        else -> 0
    }
}
