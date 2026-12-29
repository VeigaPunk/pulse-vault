package com.ds4cc.pulsevault.audio

import com.ds4cc.pulsevault.core.Signals
import com.ds4cc.pulsevault.game.AudioPort
import com.ds4cc.pulsevault.synth.EndlessSong
import com.ds4cc.pulsevault.synth.SAMPLE_RATE
import com.ds4cc.pulsevault.synth.SECTION_FRAMES
import com.ds4cc.pulsevault.synth.Sfx
import com.ds4cc.pulsevault.synth.SfxBank
import com.ds4cc.pulsevault.synth.SignalSong
import kotlin.math.max
import web.Sound
import web.window

private const val SECTION = SECTION_FRAMES.toDouble() / SAMPLE_RATE

/**
 * The page's AudioEngine.kt and MusicPlayer.kt. Music is synthesised in a worker, which runs this same script, and
 * placed on the audio clock to the sample.
 */
class MusicPort : AudioPort {
    /** One request for music. A newer request ends its worker. */
    private class Job(val track: Int, val seed: Long) {
        val worker: dynamic = window.GameWorker()
        var progress = 0f
        /** A signal's whole song. */
        var song: dynamic = null
        /** Open Channel's sections by number; the ones long past are dropped. */
        val sections = HashMap<Int, Any>()
        var asked = 1
        /** Set when rendering failed; the run then plays without music rather than hanging. */
        var failed = false
        val endless get() = track == Signals.ENDLESS
        val ready get() = failed || song != null || (endless && 1 in sections)
    }

    /** Where the current music lies: song second [song] sounds at context time [at]. */
    private class Placed(val song: Double, val at: Double, val gain: dynamic, val loopStart: Double, val loopEnd: Double) {
        val sources = ArrayList<dynamic>()
        val queued = HashSet<Int>()
        val loops get() = loopEnd > loopStart

        fun songAt(time: Double): Double {
            val s = song + time - at
            return if (loops && s >= loopEnd) loopStart + (s - loopEnd) % (loopEnd - loopStart) else s
        }
    }

    private var job: Job? = null
    private var placed: Placed? = null
    private var level = 1f
    private var offset = 0.0
    private var volume = 0.7f
    private var tuned = -1
    private var sounds: Array<dynamic> = emptyArray()
    /** The audio clock minus the page's, smoothed: single readings jitter by a few milliseconds. */
    private var lead = Double.NaN
    private var master = Sound.gain(0.64f)

    init {
        tune(0)
        window.setInterval({ queueSections() }, 200)
    }

    private fun tune(track: Int) {
        if (track == tuned) return
        tuned = track
        sounds = Sfx.entries.map { Sound.mono(SfxBank.render(it, Signals.get(track))) }.toTypedArray()
    }

    override fun prepare(track: Int, seed: Long) {
        job?.let {
            if (it.track == track && it.seed == seed) return
            it.worker.terminate()
        }
        cut()
        val next = Job(track, seed)
        job = next
        next.worker.onmessage = { e: dynamic -> receive(next, e.data) }
        next.worker.onerror = { e: dynamic -> window.console.error("music", e.message); next.failed = true }
        next.worker.postMessage(arrayOf<Any>(track, seed.toString()))
        window.setTimeout({ tune(track) }, 0)
    }

    private fun receive(from: Job, message: dynamic) {
        if (from !== job) return
        if (message.progress != undefined) from.progress = message.progress.unsafeCast<Float>()
        if (message.pcm == undefined) return
        val data = message.pcm
        val pcm = js("new Int16Array(data)").unsafeCast<ShortArray>()
        val buffer = Sound.stereo(pcm)
        if (!from.endless) {
            from.song = buffer
            from.worker.terminate()
        } else {
            from.sections[message.section.unsafeCast<Int>()] = buffer.unsafeCast<Any>()
            queueSections()
        }
    }

    override fun isReady(track: Int, seed: Long): Boolean {
        val j = job ?: return false
        return j.track == track && j.seed == seed && j.ready
    }

    override val progress: Float get() = job?.progress ?: 0f

    /** Context time heard at [nanos] of the game's clock, which is the page's. */
    private fun clock(nanos: Long): Double {
        val ms = nanos.toDouble() / 1e6
        val reading = Sound.heardAt(ms) - ms / 1000
        lead = if (lead.isNaN() || kotlin.math.abs(reading - lead) > 0.05) reading else lead + (reading - lead) * 0.05
        return ms / 1000 + lead
    }

    override fun start(songSec: Double, atNanos: Long, gain: Float, loopStart: Double, loopEnd: Double) {
        val j = job ?: return
        if (Sound.context.state != "running" || (j.song == null && !j.endless)) return
        cut()
        var at = clock(atNanos) - offset
        var song = songSec
        // Silence before the song is a later start; too late for the exact start joins the song where it should be.
        if (song < 0) { at -= song; song = 0.0 }
        val soonest = Sound.now + 0.01
        if (at < soonest) { song += soonest - at; at = soonest }
        val fade = Sound.gain(0f, master)
        fade.gain.setValueAtTime(0, at)
        fade.gain.linearRampToValueAtTime(gain, at + 0.005)
        val p = Placed(song, at, fade, loopStart, loopEnd)
        placed = p
        if (!j.endless) {
            val length = j.song.duration.unsafeCast<Double>()
            play(p, j.song, at, song, if (p.loops) loopStart else 0.0, if (p.loops) minOf(loopEnd, length) else 0.0)
        } else queueSections()
    }

    private fun play(p: Placed, buffer: dynamic, at: Double, from: Double, loopStart: Double, loopEnd: Double) {
        val source = Sound.context.createBufferSource()
        source.buffer = buffer
        if (loopEnd > loopStart) {
            source.loop = true
            source.loopStart = loopStart
            source.loopEnd = loopEnd
        }
        source.connect(p.gain)
        source.start(at, from)
        p.sources.add(source)
    }

    /** Keeps Open Channel's next section on the clock and the one after it in the making. */
    private fun queueSections() {
        val j = job ?: return
        val p = placed ?: return
        if (!j.endless || j.failed) return
        val here = (p.songAt(max(Sound.now, p.at)) / SECTION).toInt()
        if (p.loops) {
            val k = (p.loopStart / SECTION + 0.5).toInt()
            ask(j, k)
            if (k in p.queued) return
            val buffer = j.sections[k] ?: return
            p.queued.add(k)
            val at = max(Sound.now + 0.01, p.at)
            play(p, buffer, at, p.songAt(at) - p.loopStart, 0.0, SECTION)
            return
        }
        ask(j, here + 2)
        for (k in here..here + 1) {
            val buffer = j.sections[k] ?: continue
            if (!p.queued.add(k)) continue
            val at = p.at + k * SECTION - p.song
            val late = max(0.0, max(Sound.now + 0.01, p.at) - at)
            play(p, buffer, at + late, late, 0.0, 0.0)
        }
        for (old in j.sections.keys.filter { it < here - 2 }) j.sections.remove(old)
    }

    private fun ask(j: Job, section: Int) {
        while (j.asked < section) j.worker.postMessage(++j.asked)
    }

    override fun cut() {
        val p = placed ?: return
        placed = null
        val now = Sound.now
        p.gain.gain.cancelScheduledValues(now)
        p.gain.gain.setTargetAtTime(0, now, 0.004)
        for (source in p.sources) source.stop(now + 0.03)
    }

    override val active: Boolean get() {
        val p = placed ?: return false
        val length = job?.song?.duration.unsafeCast<Double?>() ?: return true
        if (!p.loops && p.songAt(Sound.now) >= length) placed = null
        return placed != null
    }

    override fun songTime(atNanos: Long): Double {
        val p = placed
        if (p == null || Sound.context.state != "running") return Double.NaN
        return p.songAt(clock(atNanos) - offset)
    }

    override fun setMix(music: Float, sfx: Float, offsetMs: Int) {
        level = music
        master.gain.setTargetAtTime(music * music, Sound.now, 0.005)
        volume = sfx
        offset = offsetMs / 1000.0
    }

    override fun play(sfx: Sfx) {
        if (volume > 0f) Sound.play(sounds[sfx.ordinal], volume * volume)
    }
}

/** The worker's side: a first message [track, seed], then for Open Channel the number of each further section. */
fun composeInWorker() {
    val self: dynamic = js("globalThis")
    var song: EndlessSong? = null

    fun post(pcm: ShortArray, section: Int, progress: Float) {
        val buffer = pcm.asDynamic().buffer
        val message = js("({})")
        message.pcm = buffer
        message.section = section
        message.progress = progress
        self.postMessage(message, arrayOf(buffer))
    }

    fun next(progress: Float) {
        val pcm = ShortArray(SECTION_FRAMES * 2)
        val section = song!!.renderNext(pcm, 0)
        post(pcm, section, progress)
    }

    self.onmessage = { e: dynamic ->
        if (song != null) next(1f) else {
            val track = e.data[0].unsafeCast<Int>()
            if (track == Signals.ENDLESS) {
                song = EndlessSong(e.data[1].unsafeCast<String>().toLong())
                next(0.6f)
                next(1f)
            } else {
                val pcm = SignalSong(Signals.all[track]).render({ at ->
                    val message = js("({})")
                    message.progress = at
                    self.postMessage(message)
                })
                post(pcm!!, 0, 1f)
            }
        }
    }
}
