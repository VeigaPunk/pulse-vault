package com.ds4cc.pulsevault.synth

import com.ds4cc.pulsevault.core.Cues
import com.ds4cc.pulsevault.core.EndlessPlan
import com.ds4cc.pulsevault.core.Phrases
import com.ds4cc.pulsevault.core.Rng
import com.ds4cc.pulsevault.core.Signal
import com.ds4cc.pulsevault.core.Signals
import com.ds4cc.pulsevault.core.World
import kotlin.math.abs

/**
 * Turns a signal's style and its level phrases into audio, one 4-bar section per phrase.
 * Besides the arrangement it plays the level itself: every obstacle gets a pickup note at the
 * ideal take-off sixteenth and an accent on the obstacle's own beat.
 */
abstract class Composer(protected val signal: Signal) {
    protected val style = Styles.of(signal.index)
    private val mixer = Mixer().apply {
        duckDepth = style.duck
        feedback = style.feedback
        master = style.master
    }
    private val kit by lazy(LazyThreadSafetyMode.NONE) { style.kit() }
    private val crash by lazy(LazyThreadSafetyMode.NONE) { Drums.crash() }
    private val riser by lazy(LazyThreadSafetyMode.NONE) { Drums.riser() }
    /** Repeated notes are rendered once; a song uses only a few hundred distinct ones. */
    private val notes = HashMap<Long, FloatArray>()
    private var cachedFrames = 0
    private var lastCut = 1500f
    private val voicing = IntArray(8)

    protected abstract fun phrase(section: Int): String
    protected abstract fun layers(section: Int): String
    protected open fun chord(section: Int, bar: Int): Int = style.chords[(section * 4 + bar) % style.chords.size]
    protected open fun motif(section: Int): IntArray = signal.motif

    /** Renders one section (16 beats) into [out] at sample [offset]. */
    fun renderSection(section: Int, out: ShortArray, offset: Int) {
        if (cachedFrames > MAX_CACHED_FRAMES) {
            notes.clear()
            cachedFrames = 0
        }
        val on = layers(section)
        val level = on[0].digitToInt()
        val cut = 350f + 170f * level * level
        for (bar in 0 until 4) {
            drums(on, bar)
            harmony(on, section, bar)
            obstacles(section, bar)
            val from = if (bar == 0) lastCut else cut
            val target = if (bar == 3 && 'r' in on) cut * 2.4f else cut
            mixer.finishBar(out, offset + bar * BAR_FRAMES * 2, from, target, style.reverb)
            lastCut = target
        }
    }

    /** The two-bar last chord that rings out behind the finish gate. */
    protected fun renderCoda(out: ShortArray, offset: Int) {
        mixer.add(Mixer.Bus.DRUMS, kit.kick, 0, style.drumGain)
        mixer.add(Mixer.Bus.DRUMS, crash, 0, 0.3f, 0.2f, 0.4f)
        val long = Patch(style.pad.wave, style.pad.voices, style.pad.spread, attack = 0.02f, decay = 3f, sustain = 0.25f,
            release = 0.9f, cutoff = style.pad.cutoff * 1.6f, fm = style.pad.fm, fmRatio = style.pad.fmRatio, fmDecay = 1.5f)
        for (t in style.chordTones) {
            val m = signal.root + 12 + degree(t)
            mixer.addPair(Mixer.Bus.BED, Instruments.note(long, m, 2.6f, 0f), Instruments.note(long, m, 2.6f, 1f), 0, style.padGain * 1.8f, 0.3f)
        }
        mixer.add(Mixer.Bus.BED, note(style.bass, signal.root + 12 * style.bassOctave, 1.5f), 0, style.bassGain)
        // The motif's first four notes climb away as an echo.
        for (i in 0 until 4) {
            mixer.add(Mixer.Bus.LEAD, note(style.cue, signal.root + 24 + signal.motif[i], 0.4f), i * BEAT_FRAMES / 2,
                style.cueGain * (1f - i * 0.12f), if (i % 2 == 0) -0.4f else 0.4f, 0.8f)
        }
        mixer.finishBar(out, offset, 6000f, 4000f, style.reverb)
        mixer.finishBar(out, offset + BAR_FRAMES * 2, 4000f, 900f, style.reverb)
        val fade = BAR_FRAMES
        val end = offset + BAR_FRAMES * 4
        for (i in 0 until fade) {
            val g = i / fade.toFloat()
            out[end - 1 - i * 2] = (out[end - 1 - i * 2] * g).toInt().toShort()
            out[end - 2 - i * 2] = (out[end - 2 - i * 2] * g).toInt().toShort()
        }
    }

    private fun stepFrame(step: Int): Int {
        val base = step * BAR_FRAMES / 16
        return if (step and 1 == 1) base + (style.swing * BAR_FRAMES / 16).toInt() else base
    }

    private fun velocity(c: Char): Float = when (c) { 'x' -> 1f; 'o' -> 0.5f; else -> 0f }

    private fun drums(on: String, bar: Int) {
        val fill = 'f' in on && bar == 3
        val riseBar = 'r' in on && bar == 3
        val g = style.drumGain
        val kick = if ('K' in on) (if (bar % 2 == 1) style.kickB else style.kickA) else if ('k' in on) style.kickA else null
        val snare = if ('S' in on && bar % 2 == 1) style.snareB else if ('s' in on || 'S' in on) style.snare else null
        val hat = if ('H' in on) style.hatB else if ('h' in on) style.hatA else null
        for (s in 0 until 16) {
            val at = stepFrame(s)
            // The beat drops out for the last half bar of a riser so the next downbeat lands harder.
            val gap = riseBar && s >= 8
            if (kick != null && !gap) velocity(kick[s]).let {
                if (it > 0f) {
                    mixer.add(Mixer.Bus.DRUMS, kit.kick, at, g * it)
                    if (it > 0.6f) mixer.kick(at)
                }
            }
            if (snare != null && !fill && !gap) velocity(snare[s]).let {
                if (it > 0f) mixer.add(Mixer.Bus.DRUMS, kit.snare, at, g * 0.5f * it, 0.05f, 0.16f)
            }
            if (hat != null) velocity(hat[s]).let {
                if (it > 0f) mixer.add(Mixer.Bus.DRUMS, kit.hat, at, g * 0.27f * it, if (s % 4 == 0) 0.12f else 0.28f)
            }
            if ('o' in on) velocity(style.open[s]).let {
                if (it > 0f) mixer.add(Mixer.Bus.DRUMS, kit.open, at, g * 0.2f * it, -0.25f)
            }
            if ('x' in on) velocity(style.perc[s]).let {
                if (it > 0f) mixer.add(Mixer.Bus.DRUMS, kit.perc, at, g * 0.2f * it, -0.45f, 0.35f)
            }
            if (fill && s >= 8) {
                val v = 0.35f + 0.05f * (s - 8)
                mixer.add(Mixer.Bus.DRUMS, if (s % 3 == 0) kit.tomLow else if (s % 2 == 0) kit.tomHigh else kit.snare, at, g * v, (s - 12) * 0.12f, 0.2f)
            }
            if (riseBar && s >= 12) mixer.add(Mixer.Bus.DRUMS, kit.snare, at, g * (0.16f + 0.07f * (s - 12)), 0f, 0.2f)
        }
        if ('c' in on && bar == 0) mixer.add(Mixer.Bus.DRUMS, crash, 0, 0.24f, 0.3f, 0.2f)
        if (riseBar) mixer.add(Mixer.Bus.DRUMS, riser, 0, 0.42f, 0f, 0.2f)
    }

    private fun harmony(on: String, section: Int, bar: Int) {
        val chord = chord(section, bar)
        val root = signal.root
        val motif = motif(section)
        if ('p' in on) {
            for ((i, t) in style.chordTones.withIndex()) {
                // Fold every voice into one octave and a half so chords move by small steps, but
                // never let two voices sit a bare semitone apart.
                var semis = degree(chord + t)
                while (semis >= 17) semis -= 12
                for (q in 0 until i) if (abs(voicing[q] - semis) == 1) semis += 12
                voicing[i] = semis
                val m = root + 12 + semis
                val len = BAR_FRAMES.toFloat() / SAMPLE_RATE - 0.02f
                mixer.addPair(Mixer.Bus.BED, note(style.pad, m, len, 0), note(style.pad, m, len, 1), 0,
                    style.padGain * if (i == 0) 0.85f else 1f, 0.12f)
            }
        }
        val bass = if ('B' in on) style.bassB else if ('b' in on) style.bassA else null
        if (bass != null) forEachNote(bass, 0, 16) { step, len, c ->
            var semis = degree(chord)
            if (semis >= 7) semis -= 12
            semis += degree(c.digitToInt())
            // Passing notes use the chord's own scale position so they stay in key.
            val snapped = if (c == '0' || c == '7') semis else degree(chord + c.digitToInt()) - if (degree(chord) >= 7) 12 else 0
            mixer.add(Mixer.Bus.BED, note(style.bass, root + 12 * style.bassOctave + snapped, len), stepFrame(step), style.bassGain)
        }
        val arp = if ('A' in on) style.arpB else if ('a' in on) style.arpA else null
        if (arp != null) forEachNote(arp, 0, 16) { step, len, c ->
            val m = root + 12 * style.arpOctave + degree(chord + toDegree(motif[c.digitToInt()]))
            val pan = if (step % 4 < 2) -0.42f else 0.42f
            mixer.add(Mixer.Bus.LEAD, note(style.arp, m, len), stepFrame(step), style.arpGain * if (step % 4 == 0) 1f else 0.75f, pan, 0.4f)
        }
        if ('l' in on || 'L' in on) {
            val line = if (bar < 2) style.leadCall else style.leadAnswer
            forEachNote(line, (bar % 2) * 16, 16) { step, len, c ->
                var semis = motif[c.digitToInt()]
                // The motif is quoted literally, except that a held note never rubs a semitone
                // above a chord tone; it settles onto that tone instead.
                if (len > 0.3f && style.chordTones.any { Math.floorMod(semis - degree(chord + it), 12) == 1 }) semis--
                val m = root + 12 * style.leadOctave + semis
                val at = stepFrame(step)
                mixer.addPair(Mixer.Bus.LEAD, note(style.lead, m, len, 0), note(style.lead, m, len, 1), at, style.leadGain, 0.45f)
                if ('L' in on) mixer.add(Mixer.Bus.LEAD, note(style.lead, m + 12, len, 0), at, style.leadGain * 0.4f, 0.3f, 0.5f)
            }
        }
    }

    /** Plays the obstacles of this bar: pickup before, accent on the beat, colour by shape. */
    private fun obstacles(section: Int, bar: Int) {
        val pattern = phrase(section)
        for (j in pattern.indices) {
            val c = pattern[j]
            if (c == '.') continue
            val beat = (World.RUNWAY_BEATS + j) * 4
            val chord = chord(section, bar)
            val base = signal.root + 24
            fun cue(step: Int, deg: Int, gain: Float, pan: Float) {
                if (step / 16 != bar) return
                mixer.add(Mixer.Bus.LEAD, note(style.cue, base + degree(deg) + if (degree(chord) >= 7) degree(chord) - 12 else degree(chord), 0.12f),
                    (step % 16) * BAR_FRAMES / 16, style.cueGain * gain, pan, 0.35f)
            }
            fun hit(buf: FloatArray, gain: Float) {
                if (beat / 16 == bar) mixer.add(Mixer.Bus.DRUMS, buf, (beat % 16) * BAR_FRAMES / 16, style.drumGain * gain, 0f, 0.15f)
            }
            cue(beat - Cues.pickupSixteenths(c), 4, 1f, -0.15f)
            cue(beat, 7, 0.95f, 0.15f)
            when (c) {
                'd' -> cue(beat + 1, 7, 0.6f, 0.3f)
                't' -> { cue(beat + 1, 9, 0.65f, 0.3f); cue(beat + 2, 11, 0.6f, 0.4f) }
                'b' -> hit(kit.tomLow, 0.5f)
                'h' -> { hit(kit.tomHigh, 0.5f); cue(beat + 2, 9, 0.5f, 0.3f) }
                'g' -> hit(kit.open, 0.3f)
            }
        }
    }

    private inline fun forEachNote(pattern: String, from: Int, count: Int, play: (step: Int, seconds: Float, c: Char) -> Unit) {
        for (s in 0 until count) {
            val c = pattern[from + s]
            if (c == '.' || c == '-') continue
            var len = 1
            while (s + len < count && pattern[from + s + len] == '-') len++
            play(s, len * BAR_FRAMES / 16f / SAMPLE_RATE * 0.96f, c)
        }
    }

    private fun degree(d: Int): Int = style.scale[Math.floorMod(d, 7)] + 12 * Math.floorDiv(d, 7)

    private fun toDegree(semis: Int): Int {
        val o = Math.floorDiv(semis, 12)
        val s = Math.floorMod(semis, 12)
        var best = 0
        for (i in style.scale.indices) if (style.scale[i] <= s) best = i
        return best + 7 * o
    }

    private fun note(p: Patch, midi: Int, seconds: Float, side: Int = 0): FloatArray {
        val key = (System.identityHashCode(p).toLong() shl 32) xor (midi.toLong() shl 20) xor
            ((seconds * 1000).toLong() shl 1) xor side.toLong()
        return notes[key] ?: Instruments.note(p, midi, seconds, side.toFloat()).also {
            notes[key] = it
            cachedFrames += it.size
        }
    }

    private companion object {
        const val MAX_CACHED_FRAMES = 5_000_000
    }
}

/** A fixed signal, rendered start to finish. */
class SignalSong(signal: Signal) : Composer(signal) {
    override fun phrase(section: Int) = Phrases.pattern(signal.composition[section])
    override fun layers(section: Int) = style.arrangement[section]

    /** Interleaved stereo for the whole signal plus a two-bar coda, or null when cancelled. */
    fun render(progress: (Float) -> Unit = {}, cancelled: () -> Boolean = { false }): ShortArray? {
        val n = signal.composition.length
        val out = ShortArray((n * SECTION_FRAMES + BAR_FRAMES * 2) * 2)
        for (s in 0 until n) {
            if (cancelled()) return null
            renderSection(s, out, s * SECTION_FRAMES * 2)
            progress((s + 1f) / n)
        }
        renderCoda(out, n * SECTION_FRAMES * 2)
        return out
    }
}

/**
 * Open Channel's music. Sections must be rendered in order; harmony, motif shape and layers are
 * drawn from the same seed as the level, so the pickups always match the geometry.
 */
class EndlessSong(seed: Long) : Composer(Signals.endless) {
    private val plan = EndlessPlan(seed)
    private val rng = Rng(seed xor 0x5EED)
    private val progressions = arrayOf(
        intArrayOf(0, 6, 3, 4), intArrayOf(0, 2, 3, 6), intArrayOf(0, 4, 3, 2), intArrayOf(3, 4, 0, 6), intArrayOf(0, 3, 6, 4),
    )
    private var section = -1
    private var bars = progressions[0]
    private var shape = signal.motif
    private var on = "3pa"

    fun renderNext(out: ShortArray, offset: Int): Int {
        section++
        if (section > 0 && section % 2 == 0) bars = progressions[rng.nextInt(progressions.size)]
        if (section >= 4 && section % 4 == 0) shape = vary()
        on = choose()
        renderSection(section, out, offset)
        return section
    }

    private fun choose(): String {
        if (section < INTRO.size) return INTRO[section]
        if (section % 8 == 0) return "4palh"
        val sb = StringBuilder()
        sb.append(minOf(9, 6 + rng.nextInt(4)))
        if (section % 2 == 1 || rng.nextInt(3) == 0) sb.append('c')
        sb.append(if (rng.nextInt(4) == 0) "kHBS" else "KHBS")
        // Always at least one melodic layer, at most three.
        when (rng.nextInt(5)) {
            0 -> sb.append("lp")
            1 -> sb.append("Ap")
            2 -> sb.append("LA")
            3 -> sb.append("lap")
            else -> sb.append("Lpo")
        }
        if (rng.nextInt(2) == 0) sb.append('x')
        if (section % 8 == 7) sb.append('r') else if (section % 4 == 3) sb.append('f')
        return sb.toString()
    }

    /** Rotates the home motif and sometimes flips its direction. */
    private fun vary(): IntArray {
        val m = signal.motif
        val r = rng.nextInt(8)
        val flip = rng.nextInt(2) == 1
        return IntArray(8) { m[Math.floorMod(if (flip) r - it else r + it, 8)] }
    }

    override fun phrase(section: Int) = Phrases.pattern(plan.letterAt(section))
    override fun layers(section: Int) = on
    override fun chord(section: Int, bar: Int) = bars[bar]
    override fun motif(section: Int) = shape

    private companion object {
        val INTRO = arrayOf("3kpa", "5kpahb", "6kphbsar", "7cKphbsl", "8cKpHBSA", "8cKpHBSlo", "7KpHBSAf")
    }
}
