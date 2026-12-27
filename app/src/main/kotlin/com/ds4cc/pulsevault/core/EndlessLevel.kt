package com.ds4cc.pulsevault.core

/** Small deterministic generator (SplitMix64) so a seed gives the same run on every device. */
class Rng(seed: Long) {
    private var s = seed
    fun nextLong(): Long {
        s += -0x61c8864680b583ebL
        var z = s
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }
    fun nextInt(bound: Int): Int = ((nextLong() ushr 33) % bound).toInt()
    fun nextFloat(): Float = (nextLong() ushr 40).toFloat() / (1L shl 24)
}

/**
 * Chooses the phrase sequence for Open Channel. Level and music each build their own plan
 * from the same seed, so they agree without sharing state between threads.
 */
class EndlessPlan(val seed: Long) {
    private val rng = Rng(seed)
    private var last = -1
    private var beforeLast = -1
    private val chosen = StringBuilder()

    fun letterAt(index: Int): Char {
        while (chosen.length <= index) chosen.append(pick(chosen.length))
        return chosen[index]
    }

    private fun pick(k: Int): Char {
        // The band of allowed difficulty slides up one tier every other phrase, with a breather
        // every eighth phrase once the run is well under way.
        val breather = k >= 8 && k % 8 == 0
        val top = if (breather) 3 else minOf(MAX_TIER, 1 + (k + 1) / 2)
        val bottom = if (breather) 1 else minOf(3, maxOf(1, top - 2))
        var total = 0
        for (i in TIERS.indices) total += weight(i, bottom, top)
        var r = rng.nextInt(total)
        for (i in TIERS.indices) {
            r -= weight(i, bottom, top)
            if (r < 0) {
                beforeLast = last
                last = i
                return 'A' + i
            }
        }
        error("unreachable")
    }

    private fun weight(i: Int, bottom: Int, top: Int): Int {
        val t = TIERS[i]
        if (t < bottom || t > top) return 0
        if (i == last) return if (top == 1) 1 else 0
        return (if (i == beforeLast) 1 else 3) * (1 + t - bottom)
    }

    companion object {
        const val MAX_TIER = 6
        /** Difficulty tier of phrases A to L. */
        val TIERS = intArrayOf(1, 2, 3, 3, 4, 4, 5, 3, 5, 5, 6, 6)
        /** From this phrase on, gaps use the wide size of the last two signals. */
        const val WIDE_GAPS_FROM = 12
    }
}

/** Endless geometry: phrases are appended ahead of the player as they are needed. */
class EndlessLevel(seed: Long) : Level(160.0) {
    val plan = EndlessPlan(seed)
    override val end: Double get() = Double.POSITIVE_INFINITY

    init {
        ensure(0.0)
    }

    override fun ensure(x: Double) {
        while (phrases.size * World.PHRASE_LENGTH < x + LOOKAHEAD) {
            val k = phrases.size
            append(Phrases.pattern(plan.letterAt(k)), if (k >= EndlessPlan.WIDE_GAPS_FROM) 178.0 else 160.0)
        }
    }

    private companion object {
        const val LOOKAHEAD = 3 * World.PHRASE_LENGTH
    }
}
