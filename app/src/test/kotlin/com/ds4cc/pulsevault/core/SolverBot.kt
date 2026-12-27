package com.ds4cc.pulsevault.core

import java.util.TreeMap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Exhaustive solver over the real [Sim]. Airborne motion is deterministic, so every reachable
 * situation is described by the grounded states (tick, surface height); from each one the bot
 * may keep running or jump. A state is winning when some choice sequence reaches the end.
 */
class SolverBot(private val level: Level, private val startX: Double = 0.0, private val goalX: Double = level.end) {
    private class Node(val sim: Sim) {
        var walk = LOSS
        var jump = LOSS
        var walkTo = 0L
        var jumpTo = 0L
        var jumpWins = false
        var window = 0
        /** Widest achievable tightest-window from here; LOSS when unwinnable. */
        var best = LOSS
    }

    class Report(val clearable: Boolean, val tightestTicks: Int, val atX: Double, val nodes: Int)

    private val nodes = TreeMap<Long, Node>()

    private fun key(s: Sim) = (s.x / 3).roundToInt() * 1000L + s.y.roundToInt()

    fun solve(): Report {
        val root = Sim(level, false)
        while (root.x < startX) error("start offsets are handled by phrase levels")
        nodes[key(root)] = Node(root)
        var k: Long? = nodes.firstKey()
        val scratch = Sim(level, false)
        while (k != null) {
            val n = nodes[k]!!
            n.walkTo = advance(n.sim, false, scratch)
            n.jumpTo = advance(n.sim, true, scratch)
            k = nodes.higherKey(k)
        }
        // Backward pass: which jumps win, then how many consecutive ticks each one stays open.
        for ((_, n) in nodes.descendingMap()) {
            val walkWins = wins(n.walkTo)
            n.jumpWins = wins(n.jumpTo)
            n.best = if (walkWins || n.jumpWins) 1 else LOSS
        }
        val byHeight = nodes.entries.groupBy { it.key % 1000 }
        for ((_, list) in byHeight) {
            var i = 0
            while (i < list.size) {
                if (!list[i].value.jumpWins) { i++; continue }
                var j = i
                while (j + 1 < list.size && list[j + 1].value.jumpWins &&
                    list[j + 1].key / 1000 == list[j].key / 1000 + 1) j++
                for (q in i..j) list[q].value.window = j - i + 1
                i = j + 1
            }
        }
        for ((_, n) in nodes.descendingMap()) {
            val w = value(n.walkTo)
            val j = if (n.jumpWins) min(n.window, value(n.jumpTo)) else LOSS
            n.best = max(w, j)
        }
        val start = nodes.firstEntry().value
        if (start.best == LOSS) return Report(false, 0, nodes.lastEntry().value.sim.x, nodes.size)
        // Walk the widest path to find where its bottleneck sits.
        var n = start
        var at = 0.0
        while (true) {
            val jumpBest = if (n.jumpWins) min(n.window, value(n.jumpTo)) else LOSS
            val to = if (value(n.walkTo) >= jumpBest) n.walkTo else {
                if (n.window == start.best) { at = n.sim.x; break }
                n.jumpTo
            }
            if (to == GOAL) break
            n = nodes[to]!!
        }
        return Report(true, start.best, at, nodes.size)
    }

    private fun wins(to: Long) = to == GOAL || (to != DEAD && nodes[to]!!.best != LOSS)
    private fun value(to: Long) = if (to == GOAL) Int.MAX_VALUE else if (to == DEAD) LOSS else nodes[to]!!.best

    private fun advance(from: Sim, jump: Boolean, s: Sim): Long {
        s.copyFrom(from)
        if (jump) s.press()
        while (true) {
            val e = s.step()
            if (e and Sim.DIED != 0) return DEAD
            if (s.cleared || (s.x >= goalX && s.grounded)) return GOAL
            if (s.grounded) {
                val k = key(s)
                if (!nodes.containsKey(k)) nodes[k] = Node(Sim(level, false).also { it.copyFrom(s) })
                return k
            }
        }
    }

    private companion object {
        const val LOSS = -1
        const val DEAD = -1L
        const val GOAL = -2L
    }
}

/** Plays by the music alone: taps exactly on the pickup sixteenth of every obstacle. */
class CueBot(private val level: Level) {
    private var phrase = 0
    private var step = 0

    /** Call before every sim step; returns true when the bot taps. */
    fun shouldTap(x: Double): Boolean {
        while (true) {
            level.ensure(phrase * World.PHRASE_LENGTH)
            if (phrase >= level.phrases.size) return false
            val p = level.phrases[phrase]
            while (step < p.length && p[step] == '.') step++
            if (step >= p.length) { phrase++; step = 0; continue }
            val beat = phrase * World.PHRASE_BEATS + World.RUNWAY_BEATS + step
            val at = beat * World.BEAT - Cues.pickupSixteenths(p[step]) * World.BEAT / 4
            if (x + 1e-6 < at) return false
            step++
            return true
        }
    }
}
