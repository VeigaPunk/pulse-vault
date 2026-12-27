package com.ds4cc.pulsevault.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    private fun dump(l: Level, from: Double, to: Double) =
        l.obstacles.filter { it.x >= from && it.x < to }
            .joinToString(" ") { "${it.kind.name[0]}${it.x.toInt()}:${it.w.toInt()}x${it.h.toInt()}" }

    /** Values worked out by hand from the web formula: x = (k*16+4)*180 + j*180. */
    @Test
    fun amberSignalGeometry() {
        val l = SignalLevel(Signals.all[0])
        // k=0, A = s...s...d... : base 720
        assertEquals("S720:36x34 S1440:36x34 S2160:36x34 S2196:36x34", dump(l, 0.0, 2880.0))
        // k=2, B = g...s...b... : base (32+4)*180 = 6480
        assertEquals("G6480:160x0 S7200:36x34 B7920:120x64", dump(l, 5760.0, 8640.0))
        // k=4, C = d...b...g... : base (64+4)*180 = 12240
        assertEquals("S12240:36x34 S12276:36x34 B12960:120x64 G13680:160x0", dump(l, 11520.0, 14400.0))
        // k=9, D = b...s...t... : base (144+4)*180 = 26640
        assertEquals("B26640:120x64 S27360:36x34 S28080:36x34 S28116:36x34 S28152:36x34", dump(l, 25920.0, 1e9))
        // A4 + B3... counts: A=4 x4, B=3 x2, C=4 x2, D=5 x2
        assertEquals(4 * 4 + 2 * 3 + 2 * 4 + 2 * 5, l.obstacles.size)
        assertEquals(28800.0, l.end, 0.0)
        assertEquals((0 until 10).map { it * 2880.0 }, l.flags.toList())
    }

    @Test
    fun lastTransmissionGeometry() {
        val l = SignalLevel(Signals.all[4])
        // k=0, G = h...d...g... ; wide 178 gaps on the last two signals
        assertEquals("B720:110x100 S1440:36x34 S1476:36x34 G2160:178x0", dump(l, 0.0, 2880.0))
        // k=2, K = t..b..d..... : base 6480, obstacles every three beats
        assertEquals("S6480:36x34 S6516:36x34 S6552:36x34 B7020:120x64 S7560:36x34 S7596:36x34", dump(l, 5760.0, 8640.0))
        // k=4, L = h...g...t... : base 12240
        assertEquals("B12240:110x100 G12960:178x0 S13680:36x34 S13716:36x34 S13752:36x34", dump(l, 11520.0, 14400.0))
        // k=13, K : base (208+4)*180 = 38160
        assertEquals("S38160:36x34 S38196:36x34 S38232:36x34 B38700:120x64 S39240:36x34 S39276:36x34", dump(l, 37440.0, 1e9))
        assertEquals(40320.0, l.end, 0.0)
        assertEquals(14, l.flags.size)
    }

    @Test
    fun blueHourUsesWideGapsAndVioletDoesNot() {
        assertTrue(SignalLevel(Signals.all[3]).obstacles.filter { it.kind == Kind.GAP }.all { it.w == 178.0 })
        assertTrue(SignalLevel(Signals.all[2]).obstacles.filter { it.kind == Kind.GAP }.all { it.w == 160.0 })
        assertEquals(listOf(80, 88, 96, 104, 112), Signals.all.map { it.lengthSeconds })
    }

    @Test
    fun jumpArcMatchesTheImpulse() {
        val s = Sim(object : Level(160.0) { override val end get() = 1e9 }, false)
        s.press()
        assertEquals(Sim.JUMPED, s.step())
        assertEquals(3.0, s.x, 1e-9)
        var top = s.y
        var ticks = 0
        while (!s.grounded) { s.step(); top = minOf(top, s.y); ticks++ }
        assertEquals("airtime 2*880/2600 s", 81, ticks)
        assertEquals("apex 880^2/(2*2600)", 148.9 - 3.7, Sim.REST_Y - top, 0.3)
        assertEquals(Sim.REST_Y, s.y, 0.0)
        assertEquals("rotation snaps to a quarter turn", 0.0, s.rot % (Math.PI / 2), 1e-9)
    }

    @Test
    fun holdingRepeatsOnLandingAndBufferExpires() {
        val open = object : Level(160.0) { override val end get() = 1e9 }
        val s = Sim(open, false)
        s.held = true
        s.press()
        var jumps = 0
        repeat(82 * 3) { if (s.step() and Sim.JUMPED != 0) jumps++ }
        assertTrue("held input repeats ($jumps)", jumps >= 3)
        // A tap 10 ticks (83 ms) before landing is honoured, 12 ticks (100 ms) before is not.
        for ((early, expected) in listOf(10 to true, 12 to false)) {
            val t = Sim(open, false)
            t.press(); t.step()
            repeat(81 - early) { t.step() }
            t.press()
            var again = false
            repeat(early + 3) { if (t.step() and Sim.JUMPED != 0) again = true }
            assertEquals("tap $early ticks early", expected, again)
        }
    }

    @Test
    fun deathFreezesThenRespawnsAtStartOrFlag() {
        val normal = Sim(SignalLevel(Signals.all[0]), false)
        while (normal.step() and Sim.DIED == 0) Unit
        assertTrue(normal.x in 680.0..720.0)
        var ticks = 1
        while (normal.step() and Sim.RESPAWNED == 0) ticks++
        assertEquals("0.158 s at 120 Hz", 19, ticks)
        assertEquals(0.0, normal.x, 0.0)

        val level = SignalLevel(Signals.all[0])
        val practice = Sim(level, true)
        val bot = CueBot(level)
        while (practice.x < 6000) { if (bot.shouldTap(practice.x)) practice.press(); practice.step() }
        assertEquals(5760.0, practice.flag, 0.0)
        while (practice.step() and Sim.RESPAWNED == 0) Unit
        assertEquals(5760.0, practice.x, 0.0)
        assertEquals(16.0, practice.time, 1e-9)
    }

    @Test
    fun everySignalIsClearableWithFairWindows() {
        for (s in Signals.all) {
            val r = SolverBot(SignalLevel(s)).solve()
            println("SOLVER ${s.name}: clearable=${r.clearable} tightest=${r.tightestTicks} ticks " +
                "(${"%.0f".format(r.tightestTicks / 1.2 * 10)} ms) at x=${r.atX} beat=${"%.2f".format(r.atX / 180)} nodes=${r.nodes}")
            assertTrue(s.name, r.clearable)
            assertTrue(s.name, r.tightestTicks >= 12)
        }
    }

    @Test
    fun windowsPerObstacleType() {
        for ((p, gap) in listOf("s" to 160.0, "d" to 160.0, "t" to 160.0, "g" to 160.0, "g" to 178.0, "b" to 160.0, "h" to 160.0)) {
            val l = object : Level(gap) { init { append("$p...........", gap) } }
            val r = SolverBot(l).solve()
            println("WINDOW $p gap=$gap: ${r.tightestTicks} ticks, opens beat ${"%.2f".format((r.atX - 720) / 180)}")
            assertTrue(r.clearable)
        }
    }

    @Test
    fun tappingOnTheMusicalPickupsClearsEverySignal() {
        for (s in Signals.all) {
            val l = SignalLevel(s)
            val sim = Sim(l, false)
            val bot = CueBot(l)
            while (!sim.cleared) {
                if (bot.shouldTap(sim.x)) sim.press()
                assertEquals("${s.name} at beat ${sim.x / 180}", 0, sim.step() and Sim.DIED)
            }
        }
    }

    @Test
    fun endlessStaysSolvable() {
        // Every phrase starts from a flat four-beat runway, so solving each phrase alone (with both
        // gap sizes) proves every sequence. The cue bot then plays real runs end to end as well.
        for (i in 0 until Phrases.COUNT) for (gap in listOf(160.0, 178.0)) {
            val l = object : Level(gap) { init { append(Phrases.pattern('A' + i), gap) } }
            assertTrue(SolverBot(l).solve().clearable)
        }
        for (seed in 0L until 60L) {
            val l = EndlessLevel(seed * 7919 + 13)
            val sim = Sim(l, false)
            val bot = CueBot(l)
            while (sim.x < 2100 * World.BEAT) {
                if (bot.shouldTap(sim.x)) sim.press()
                assertEquals("seed $seed beat ${sim.x / 180}", 0, sim.step() and Sim.DIED)
            }
        }
    }

    @Test
    fun endlessRampsUpAndIsDeterministic() {
        val tiers = EndlessPlan.TIERS
        var early = 0.0
        var late = 0.0
        for (seed in 0L until 200L) {
            val a = EndlessPlan(seed)
            val b = EndlessPlan(seed)
            b.letterAt(40)
            for (k in 0..40) {
                assertEquals(a.letterAt(k), b.letterAt(k))
                if (k > 1) assertTrue("no repeats", a.letterAt(k) != a.letterAt(k - 1) || k < 2)
                val t = tiers[a.letterAt(k) - 'A']
                if (k < 4) early += t / 4.0
                if (k in 12..15) late += t / 4.0
            }
        }
        println("ENDLESS mean tier early=${early / 200} late=${late / 200}")
        assertTrue(late > early + 200)
    }
}
