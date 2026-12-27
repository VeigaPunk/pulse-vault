package com.ds4cc.pulsevault.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The fixed-step simulation, a line-by-line port of the web game's step().
 * It knows nothing about rendering, audio or progress; [step] reports what happened as event bits.
 */
class Sim(val level: Level, val practice: Boolean) {
    var x = 0.0; private set
    var y = REST_Y; private set
    var vy = 0.0; private set
    var rot = 0.0; private set
    var grounded = true; private set
    /** Song time in seconds; always equal to x / SPEED. */
    var time = 0.0; private set
    /** Seconds left of the death freeze; zero while alive. */
    var dead = 0.0; private set
    /** X of the last safe flag. Only moves in practice mode. */
    var flag = 0.0; private set
    var cleared = false; private set
    /** True while the jump input is down. */
    var held = false

    // State before the last step, for render interpolation.
    var prevX = 0.0; private set
    var prevY = REST_Y; private set
    var prevRot = 0.0; private set

    private var buffer = NO_BUFFER
    /** First obstacle that can still matter; everything before it is behind the cell. */
    private var first = 0

    init {
        respawn()
    }

    val respawnX: Double get() = if (practice) flag else 0.0
    val progress: Double get() = (x / level.end).coerceIn(0.0, 1.0)

    /** Registers a tap. Buffered for [World.JUMP_BUFFER] seconds. */
    fun press() {
        if (dead <= 0.0 && !cleared) buffer = time
    }

    fun respawn() {
        x = respawnX
        y = REST_Y
        vy = 0.0
        grounded = true
        rot = 0.0
        dead = 0.0
        time = x / World.SPEED
        buffer = NO_BUFFER
        cleared = false
        first = 0
        syncPrevious()
        level.ensure(x)
    }

    private fun syncPrevious() {
        prevX = x; prevY = y; prevRot = rot
    }

    /** Copies the moving state of [o]; used by the solver to branch. */
    fun copyFrom(o: Sim) {
        x = o.x; y = o.y; vy = o.vy; rot = o.rot; grounded = o.grounded; time = o.time
        dead = o.dead; flag = o.flag; cleared = o.cleared; held = o.held
        buffer = o.buffer; first = o.first
        syncPrevious()
    }

    fun step(): Int {
        val dt = World.DT
        syncPrevious()
        if (cleared) return 0
        if (dead > 0.0) {
            dead -= dt
            if (dead > 0.0) return 0
            respawn()
            return RESPAWNED
        }
        time += dt
        x += World.SPEED * dt
        level.ensure(x)

        val obs = level.obstacles
        while (first < obs.size && obs[first].right < x) first++

        var floor = World.GROUND
        var inGap = false
        val mid = x + World.CELL / 2
        val front = x + World.CELL
        var i = first
        while (i < obs.size) {
            val o = obs[i++]
            if (o.x > front) break
            if (o.kind == Kind.GAP && mid >= o.x && mid <= o.right) inGap = true
            if (o.kind == Kind.BLOCK && front > o.x && x < o.right && y + World.CELL <= World.GROUND - o.h + 4) {
                floor = minOf(floor, World.GROUND - o.h)
            }
        }
        val bottomless = inGap && floor == World.GROUND
        if (bottomless) floor = Double.NEGATIVE_INFINITY

        var events = 0
        val prev = y + World.CELL
        if (bottomless || (grounded && floor > prev + 1)) grounded = false
        if (!grounded) {
            vy += World.GRAVITY * dt
            y += vy * dt
            if (vy >= 0 && prev <= floor + 5 && y + World.CELL >= floor) {
                y = floor - World.CELL
                vy = 0.0
                grounded = true
                rot = (rot / HALF_PI).roundToInt() * HALF_PI
                events = events or LANDED
            }
        }
        if (grounded && time >= buffer && (held || time - buffer <= World.JUMP_BUFFER)) {
            vy = -World.JUMP
            grounded = false
            buffer = NO_BUFFER
            events = events or JUMPED
        }
        if (!grounded) rot += dt * World.SPIN

        if (practice) {
            val f = Math.floor(x / World.PHRASE_LENGTH) * World.PHRASE_LENGTH
            if (f > flag && f < level.end) {
                flag = f
                events = events or FLAG
            }
        }

        i = first
        while (i < obs.size) {
            val o = obs[i++]
            if (o.x > x + World.CELL + 5) break
            if (hits(o)) return events or die()
        }
        if ((bottomless && y + World.CELL > World.GROUND + 8) || y > World.HEIGHT + 100) return events or die()

        if (x >= level.end) {
            cleared = true
            events = events or CLEARED
        }
        return events
    }

    private fun hits(o: Obstacle): Boolean = when (o.kind) {
        Kind.BLOCK -> x + World.CELL > o.x + 1 && x < o.right - 1 &&
            y + World.CELL > World.GROUND - o.h + 3 && y < World.GROUND
        Kind.SPIKE -> {
            val peak = o.x + o.w / 2
            val near = peak.coerceIn(x + 4, x + World.CELL - 4)
            val height = o.h * (1 - abs(near - peak) / (o.w / 2))
            height > 0 && y + World.CELL - 3 > World.GROUND - height
        }
        Kind.GAP -> false
    }

    private fun die(): Int {
        dead = World.DEATH_TIME
        return DIED
    }

    /** After the clear: keep rolling along flat ground so the cell glides through the gate. */
    fun coast(speedScale: Double) {
        val dt = World.DT
        syncPrevious()
        x += World.SPEED * speedScale * dt
        if (!grounded) {
            vy += World.GRAVITY * dt
            y += vy * dt
            rot += dt * World.SPIN
            if (y >= REST_Y && vy > 0) {
                y = REST_Y
                vy = 0.0
                grounded = true
                rot = (rot / HALF_PI).roundToInt() * HALF_PI
            }
        }
    }

    companion object {
        const val JUMPED = 1
        const val LANDED = 2
        const val DIED = 4
        const val RESPAWNED = 8
        const val FLAG = 16
        const val CLEARED = 32

        const val REST_Y = World.GROUND - World.CELL
        private const val NO_BUFFER = -99.0
        private const val HALF_PI = PI / 2
    }
}
