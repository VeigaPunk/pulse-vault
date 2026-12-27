package com.ds4cc.pulsevault.game

import com.ds4cc.pulsevault.core.CueBot
import com.ds4cc.pulsevault.core.KeyValueStore
import com.ds4cc.pulsevault.core.SaveData
import com.ds4cc.pulsevault.synth.Sfx

class MapStore : KeyValueStore {
    val map = HashMap<String, Int>()
    override fun getInt(key: String, default: Int) = map[key] ?: default
    override fun putInt(key: String, value: Int) { map[key] = value }
    override fun flush() = Unit
}

/** An audio device that runs on the rig's clock, optionally late, fast or not ready yet. */
class FakeAudio : AudioPort {
    var ready = true
    var latency = 0.0
    var rate = 1.0
    var offsetMs = 0
    var prepared = -1 to 0L
    var starts = 0
    var lastSong = 0.0
    var lastAt = 0L
    var lastGain = 0f
    val played = ArrayList<Sfx>()
    private var playing = false
    override fun prepare(track: Int, seed: Long) {
        if (prepared == track to seed) return
        prepared = track to seed
        playing = false
    }
    override fun isReady(track: Int, seed: Long) = ready && prepared == track to seed
    override val progress get() = 0.4f
    override fun start(songSec: Double, atNanos: Long, gain: Float, loopStart: Double, loopEnd: Double) {
        starts++; lastSong = songSec; lastAt = atNanos; lastGain = gain; playing = true
    }
    override fun cut() { playing = false }
    override val active get() = playing
    override fun songTime(atNanos: Long) =
        if (!playing) Double.NaN else lastSong + (atNanos - lastAt) / 1e9 * rate - latency
    override fun setMix(music: Float, sfx: Float, offsetMs: Int) { this.offsetMs = offsetMs }
    override fun play(sfx: Sfx) { played += sfx }
}

class FakeHost : HostPort {
    var exits = 0
    var awake = false
    val buzzes = ArrayList<Buzz>()
    override fun buzz(kind: Buzz) { buzzes += kind }
    override fun keepScreenOn(on: Boolean) { awake = on }
    override fun exit() { exits++ }
    override val displayLag = 2.0 / 60
}

/** Runs the real controller with simulated touches and frames. */
class Rig(width: Float = 1200f, inset: Float = 0f, val hz: Int = 60, setup: (MapStore) -> Unit = {}) {
    val store = MapStore().also(setup)
    val save = SaveData(store).apply { load() }
    val audio = FakeAudio()
    val host = FakeHost()
    val game = GameController(save, audio, host) { 4242L }
    val s get() = game.state
    var nanos = 1_000_000_000L
    private var bot: CueBot? = null
    private var botRun: Any? = null

    init {
        game.resize(width, inset, 0f, inset, 0f)
        frame()
    }

    fun frame() {
        nanos += 1_000_000_000L / hz
        game.frame(nanos)
    }

    fun run(seconds: Double) = repeat((seconds * hz).toInt()) { frame() }

    fun tap(a: Action, index: Int = 0) {
        val b = s.layout.find(a, index) ?: error("$a not on ${s.screen}")
        game.input.push(Input.DOWN, b.cx, b.cy)
        frame()
        game.input.push(Input.UP, b.cx, b.cy)
        frame()
    }

    fun touch() {
        game.input.push(Input.DOWN, 500f, 300f)
        game.input.push(Input.UP, 500f, 300f)
    }

    /** Plays by the pickups until [stop] is true. */
    fun playUntil(limit: Double = 200.0, stop: () -> Boolean) {
        var left = (limit * hz).toInt()
        while (!stop()) {
            check(left-- > 0) { "timed out on ${s.screen}/${s.phase} at beat ${s.x / 180}" }
            if (botRun !== s.sim) { botRun = s.sim; bot = CueBot(s.level) }
            if (s.phase == Phase.RUNNING && s.screen == Screen.PLAY && bot!!.shouldTap(s.sim.x + 3)) touch()
            frame()
        }
    }

    fun back() { game.input.push(Input.BACK); frame() }
}
