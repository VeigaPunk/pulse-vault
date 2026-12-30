package com.ds4cc.pulsevault.game

import com.ds4cc.pulsevault.core.Level
import com.ds4cc.pulsevault.core.SaveData
import com.ds4cc.pulsevault.core.Signal
import com.ds4cc.pulsevault.core.Signals
import com.ds4cc.pulsevault.core.Sim
import com.ds4cc.pulsevault.core.SignalLevel

enum class Screen { TITLE, SELECT, SETTINGS, PLAY, PAUSE, RESULT }
enum class Phase { LOADING, COUNT_IN, RUNNING, CLEARING }
enum class Outcome { SECURED, REHEARSED, ENDLESS }

/** Everything the renderer needs. Written by [GameController], read by the renderer on the same thread. */
class GameState(val save: SaveData) {
    var screen = Screen.TITLE
    /** Seconds since the current screen opened, for entrance motion. */
    var screenTime = 0f
    /** Seconds since launch. */
    var clock = 0.0
    val layout = Layout()
    var pressed: Spot? = null
    var focusIndex = 0
    /** True once keys or a D-pad move focus, until a touch takes over. */
    var focusByKey = false
    var confirmReset = false
    /** Where Settings returns to. */
    var settingsFrom = Screen.TITLE

    var selected = 0
    val signal: Signal get() = Signals.get(selected)
    val endless: Boolean get() = selected == Signals.ENDLESS
    val levels: Array<Level> = Array(Signals.COUNT) { SignalLevel(Signals.all[it]) }

    // Current run
    var phase = Phase.LOADING
    var loading = 0f
    var sim: Sim = Sim(levels[0], false)
    val level: Level get() = sim.level
    var practiceRun = false
    var attempt = 1
    var deaths = 0
    var countIn = 0.0
    var countInTotal = 1.0
    var clearTime = 0f
    /** Interpolated cell transform. */
    var x = 0.0
    var y = 0.0
    var rot = 0.0
    /** Song position in beats for beat-reactive drawing. */
    var beat = 0.0
    var shake = 0f
    /** Squash after landing, 1 decaying to 0. */
    var squash = 0f
    var flagPulse = 0f
    /** 1 at a take-off that landed on the music's pickup, fading out. */
    var pulseFlash = 0f
    /** Jumps this run, and how many of them left the ground on the pickup. */
    var jumps = 0
    var onPulse = 0
    var hint = false
    var toast = ""
    var toastTime = 0f
    val fx = Fx()

    // Result
    var outcome = Outcome.SECURED
    /** Where the run ended; the simulation itself has already respawned by the time a result shows. */
    var finalX = 0.0
    val finalBeats: Int get() = (finalX / com.ds4cc.pulsevault.core.World.BEAT).toInt()
    var newSecured = false
    var newFlawless = false
    var newBest = false
    var flawlessRun = false
    val hasNext: Boolean get() = outcome != Outcome.ENDLESS && selected < Signals.COUNT - 1

    val beatsSurvived: Int get() = (x / com.ds4cc.pulsevault.core.World.BEAT).toInt()
    /** 1 on the beat, falling to 0 just before the next. */
    val pulse: Float get() {
        val f = (beat - Math.floor(beat)).toFloat()
        val p = 1f - f
        return p * p
    }
}

/** Fixed-size particle and trail storage: nothing is allocated while playing. */
class Fx {
    val px = FloatArray(MAX)
    val py = FloatArray(MAX)
    val vx = FloatArray(MAX)
    val vy = FloatArray(MAX)
    val life = FloatArray(MAX)
    val span = FloatArray(MAX)
    val size = FloatArray(MAX)
    val spin = FloatArray(MAX)
    /** 0 accent, 1 ivory, 2 dust. */
    val tone = IntArray(MAX)
    private var next = 0
    private var seed = 0x2545F491

    val trailX = FloatArray(TRAIL)
    val trailY = FloatArray(TRAIL)
    var trailCount = 0; private set
    private var trailHead = 0

    fun random(): Float {
        seed = seed xor (seed shl 13)
        seed = seed xor (seed ushr 17)
        seed = seed xor (seed shl 5)
        return (seed ushr 8) / 16777216f
    }

    fun emit(x: Float, y: Float, dx: Float, dy: Float, seconds: Float, sz: Float, t: Int) {
        val i = next
        next = (next + 1) % MAX
        px[i] = x; py[i] = y; vx[i] = dx; vy[i] = dy
        life[i] = seconds; span[i] = seconds; size[i] = sz; tone[i] = t
        spin[i] = (random() - 0.5f) * 14f
    }

    fun update(dt: Float) {
        for (i in 0 until MAX) {
            if (life[i] <= 0f) continue
            life[i] -= dt
            px[i] += vx[i] * dt
            py[i] += vy[i] * dt
            vy[i] += (if (tone[i] == 2) 260f else 900f) * dt
            if (py[i] > FLOOR) { py[i] = FLOOR; vy[i] *= -0.35f; vx[i] *= 0.6f }
        }
    }

    fun pushTrail(x: Double, y: Double) {
        trailHead = (trailHead + 1) % TRAIL
        trailX[trailHead] = x.toFloat()
        trailY[trailHead] = y.toFloat()
        if (trailCount < TRAIL) trailCount++
    }

    /** Index of the trail sample [age] steps old. */
    fun trailIndex(age: Int) = (trailHead - age + TRAIL) % TRAIL

    fun clearTrail() { trailCount = 0 }
    fun clear() { clearTrail(); life.fill(0f) }

    companion object {
        const val MAX = 160
        const val TRAIL = 40
        private const val FLOOR = 426f
    }
}
