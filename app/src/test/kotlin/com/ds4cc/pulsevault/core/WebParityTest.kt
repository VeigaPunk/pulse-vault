package com.ds4cc.pulsevault.core

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.floor

/**
 * Compares this port with web-golden.txt, which was recorded by running the web game's own
 * level builder and step() under node with a scripted pseudo-random player.
 */
class WebParityTest {
    private val lines = javaClass.getResource("/web-golden.txt")!!.readText().trim().lines()

    private fun num(d: Double) = if (d == floor(d)) d.toLong().toString() else d.toString()

    @Test
    fun geometryIsIdentical() {
        for (line in lines.filter { it.startsWith("L") }) {
            val f = line.split(' ')
            val l = SignalLevel(Signals.all[f[1].toInt()])
            assertEquals(f[2], num(l.end))
            assertEquals(f[3], l.flags.joinToString(",") { num(it) })
            assertEquals(f[4], l.obstacles.joinToString(",") {
                "${it.kind.name[0].lowercase()}${num(it.x)}:${num(it.w)}:${num(it.h)}"
            })
        }
    }

    @Test
    fun trajectoriesAreIdentical() {
        for (line in lines.filter { it.startsWith("T") }) {
            val f = line.split(' ')
            val i = f[1].toInt()
            val practice = f[2] == "1"
            val level = SignalLevel(Signals.all[i])
            val s = Sim(level, practice)
            var r = i * 77L + if (practice) 5 else 1
            var hash = 0L
            var deaths = 0
            val samples = ArrayList<String>()
            var t = 0
            while (t < 40000 && !s.cleared) {
                r = r * 16807 % 2147483647
                val v = r / 1024 % 1000
                val near = level.obstacles.any { it.x - s.x > 60 && it.x - s.x < 66 }
                if ((near && v < 900) || v < 4) {
                    s.held = v % 5 == 0L
                    s.press()
                } else if (v > 950) s.held = false
                if (s.step() and Sim.DIED != 0) {
                    deaths++
                    hash = (hash * 31 + jsRound(s.x * 8) + jsRound(s.y * 8)) % 1000000007
                }
                if (t % 400 == 0) samples += "${jsRound(s.x * 1000)}:${jsRound(s.y * 1000)}:${if (s.grounded) 1 else 0}"
                t++
            }
            val label = "signal $i practice=$practice"
            assertEquals(label, f[6], samples.joinToString(","))
            assertEquals(label, f[3].toInt(), deaths)
            assertEquals(label, f[4].toLong(), hash)
            assertEquals(label, f[5], if (s.cleared) "clear" else "play")
        }
    }

    private fun jsRound(d: Double) = floor(d + 0.5).toLong()
}
