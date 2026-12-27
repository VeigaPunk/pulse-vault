package com.ds4cc.pulsevault.synth

/** Drum samples of one style, rendered once per song. */
class Kit(
    val kick: FloatArray,
    val snare: FloatArray,
    val hat: FloatArray,
    val open: FloatArray,
    val perc: FloatArray,
    val tomLow: FloatArray,
    val tomHigh: FloatArray,
)

/**
 * Everything that gives a signal its sound. Patterns are 16 steps per bar:
 * drums use x (accent) and o (soft); bass digits are scale steps above the chord root;
 * arp and lead digits are indices into the signal's motif; '-' holds, '.' rests.
 */
class Style(
    val scale: IntArray,
    /** Chord root per bar, as a scale degree. Eight bars, repeating. */
    val chords: IntArray,
    val chordTones: IntArray,
    val kickA: String, val kickB: String,
    val snare: String, val snareB: String,
    val hatA: String, val hatB: String,
    val open: String,
    val perc: String,
    val bassA: String, val bassB: String,
    val arpA: String, val arpB: String,
    /** Two-bar call and answer. */
    val leadCall: String, val leadAnswer: String,
    val bass: Patch, val arp: Patch, val lead: Patch, val pad: Patch, val cue: Patch,
    val bassOctave: Int, val arpOctave: Int, val leadOctave: Int,
    val bassGain: Float, val arpGain: Float, val leadGain: Float, val padGain: Float, val cueGain: Float,
    val drumGain: Float,
    val duck: Float, val feedback: Float, val reverb: Float, val master: Float,
    /** Swing: delay of every second sixteenth, as a fraction of a sixteenth. */
    val swing: Float,
    val kit: () -> Kit,
    /**
     * One entry per phrase of the level. Letters switch layers on:
     * k/K kick (plain/busy), s/S snare, h/H hats, o open hat, x percussion, b/B bass, a/A arp,
     * l lead, L lead with octave, p pad, c crash on the first beat, f fill and r riser in the
     * last bar. A leading digit 1..9 sets how open the bed filter is.
     */
    val arrangement: Array<String>,
)

object Styles {
    private val MINOR = intArrayOf(0, 2, 3, 5, 7, 8, 10)
    private val DORIAN = intArrayOf(0, 2, 3, 5, 7, 9, 10)

    /** Warm four-on-the-floor in A minor: rounded bass, plucked arp, glowing reed lead. */
    private val amber = Style(
        scale = MINOR, chords = intArrayOf(0, 5, 3, 4, 0, 5, 2, 4), chordTones = intArrayOf(0, 2, 4, 6),
        kickA = "x...x...x...x...", kickB = "x...x...x...x.o.",
        snare = "....x.......x...", snareB = "....x.......x..o",
        hatA = "..x...x...x...x.", hatB = "o.x.o.xoo.x.o.xo",
        open = "..............x.", perc = "...o..o....o..o.",
        bassA = "0-..0-..0-..0-7.", bassB = "0-.0..0-0-.0..74",
        arpA = "0.1.2.1.4.5.6.7.", arpB = "0.12.1.24.56.752",
        leadCall = "0-----1-2---1---4---5---6-----1-", leadAnswer = "2-----1-4---5---6---1---0-------",
        bass = Patch(Wave.SAW, sub = 0.35f, decay = 0.5f, sustain = 0.45f, release = 0.05f, cutoff = 420f, cutoffPeak = 1500f, cutoffDecay = 0.25f),
        arp = Patch(Wave.TRIANGLE, voices = 2, spread = 9f, decay = 0.28f, release = 0.12f, cutoff = 2400f, cutoffPeak = 4000f, cutoffDecay = 0.12f),
        lead = Patch(Wave.REED, voices = 2, spread = 12f, attack = 0.02f, decay = 1.2f, sustain = 0.6f, release = 0.18f, cutoff = 2600f, cutoffPeak = 1500f, vibrato = 0.004f),
        pad = Patch(Wave.SAW, voices = 3, spread = 22f, attack = 0.28f, decay = 2f, sustain = 0.85f, release = 0.5f, cutoff = 1500f),
        cue = Patch(Wave.SINE, decay = 0.35f, release = 0.15f, fm = 1.6f, fmRatio = 3f, fmDecay = 0.1f),
        bassOctave = -1, arpOctave = 1, leadOctave = 2,
        bassGain = 0.34f, arpGain = 0.204f, leadGain = 0.204f, padGain = 0.075f, cueGain = 0.19f, drumGain = 0.62f,
        duck = 0.6f, feedback = 0.34f, reverb = 0.3f, master = 1.25f, swing = 0.08f,
        kit = {
            Kit(Drums.kick(), Drums.clap(), Drums.hat(0.045f), Drums.hat(0.22f, 0.4f), Drums.rim(1250f), Drums.tom(105f), Drums.tom(165f))
        },
        arrangement = arrayOf("2pka", "4pkhab", "5pkhbsar", "7cpKhbsl", "8cpKHBsal", "3pal", "6kpbshAr", "8cKHBSolp", "7cKHBSAof", "9cKHBSoLpA"),
    )

    /** Brittle electro in D dorian: broken kick, FM glass arps, a stuttering square bass. */
    private val glass = Style(
        scale = DORIAN, chords = intArrayOf(0, 0, 3, 6, 0, 2, 3, 4), chordTones = intArrayOf(0, 2, 4, 8),
        kickA = "x.....x...x.....", kickB = "x..x..x...x..x..",
        snare = "....x.......x...", snareB = "....x..o....x.o.",
        hatA = "x.o.x.o.x.o.x.o.", hatB = "xoooxoooxoooxoxo",
        open = "......x.........", perc = "..o..o....o..o.o",
        bassA = "0.0...0.7.0...4.", bassB = "0.00..0.7.00.747",
        arpA = "0.3.1.2.5.6.1.7.", arpB = "0312561703125627",
        leadCall = "1---2-3-0-------5---6-7-6-------", leadAnswer = "1---5---6---7---3-----2-0-------",
        bass = Patch(Wave.SQUARE, sub = 0.3f, decay = 0.16f, sustain = 0.15f, release = 0.04f, cutoff = 500f, cutoffPeak = 2600f, cutoffDecay = 0.1f),
        arp = Patch(Wave.SINE, decay = 0.4f, release = 0.2f, fm = 2.4f, fmRatio = 3.5f, fmDecay = 0.16f),
        lead = Patch(Wave.SINE, attack = 0.006f, decay = 1.1f, sustain = 0.25f, release = 0.3f, fm = 1.5f, fmRatio = 2f, fmDecay = 0.6f, vibrato = 0f),
        pad = Patch(Wave.TRIANGLE, voices = 3, spread = 16f, attack = 0.35f, decay = 2f, sustain = 0.9f, release = 0.55f, cutoff = 4200f),
        cue = Patch(Wave.SQUARE, decay = 0.16f, release = 0.08f, cutoff = 3000f, cutoffPeak = 5000f, cutoffDecay = 0.06f),
        bassOctave = -1, arpOctave = 1, leadOctave = 1,
        bassGain = 0.36f, arpGain = 0.156f, leadGain = 0.264f, padGain = 0.15f, cueGain = 0.12f, drumGain = 0.64f,
        duck = 0.4f, feedback = 0.42f, reverb = 0.34f, master = 1.25f, swing = 0f,
        kit = {
            Kit(Drums.kick(210f, 52f, 0.03f, 0.3f, 0.5f), Drums.snare(230f, 0.4f, 0.85f, 0.17f, 2200f), Drums.hat(0.03f, 0.75f, 8200f), Drums.hat(0.18f, 0.7f, 7800f), Drums.rim(2400f), Drums.tom(130f), Drums.tom(210f))
        },
        arrangement = arrayOf("3pa", "4khap", "5khbaxr", "7cKhbsl", "8cKHbslxA", "3pAl", "6kHbsAr", "8cKHBSlxp", "8cKHBSAof", "5bHalr", "9cKHBSoLAp"),
    )

    /** Half-time drift in C minor: a long sub, shuffled hats and a singing saw. */
    private val violet = Style(
        scale = MINOR, chords = intArrayOf(0, 5, 6, 4, 0, 5, 3, 4), chordTones = intArrayOf(0, 2, 4, 6),
        kickA = "x.........x.....", kickB = "x..x......x..o..",
        snare = "........x.......", snareB = "........x.....o.",
        hatA = "x...o...x...o...", hatB = "x.oox.o.x.oox.oo",
        open = "............x...", perc = "....o.......o...",
        bassA = "0-------0---4---", bassB = "0-----7-0---4-7-",
        arpA = "0.2.4.2.5.3.1.2.", arpB = "0.24.3.15.34.2.1",
        leadCall = "0-------1---2---4-----------3---", leadAnswer = "2-------4---3---1---2---0-------",
        bass = Patch(Wave.TRIANGLE, voices = 2, spread = 6f, sub = 0.5f, attack = 0.012f, decay = 1.4f, sustain = 0.6f, release = 0.09f, cutoff = 900f, cutoffPeak = 900f),
        arp = Patch(Wave.REED, decay = 0.36f, release = 0.2f, cutoff = 1500f, cutoffPeak = 3200f, cutoffDecay = 0.14f),
        lead = Patch(Wave.SAW, voices = 3, spread = 16f, attack = 0.045f, decay = 1.5f, sustain = 0.7f, release = 0.28f, cutoff = 2100f, cutoffPeak = 1200f, cutoffDecay = 0.5f, vibrato = 0.006f),
        pad = Patch(Wave.SAW, voices = 3, spread = 30f, attack = 0.45f, decay = 2f, sustain = 0.9f, release = 0.7f, cutoff = 1200f),
        cue = Patch(Wave.TRIANGLE, voices = 2, spread = 14f, decay = 0.4f, release = 0.2f),
        bassOctave = -1, arpOctave = 1, leadOctave = 1,
        bassGain = 0.42f, arpGain = 0.180f, leadGain = 0.240f, padGain = 0.095f, cueGain = 0.22f, drumGain = 0.66f,
        duck = 0.5f, feedback = 0.46f, reverb = 0.42f, master = 1.25f, swing = 0.3f,
        kit = {
            Kit(Drums.kick(150f, 42f, 0.06f, 0.6f, 0.25f), Drums.snare(170f, 0.7f, 0.7f, 0.32f, 1100f), Drums.hat(0.04f, 0.3f, 6500f), Drums.hat(0.3f, 0.3f, 6000f), Drums.rim(900f), Drums.tom(85f), Drums.tom(130f))
        },
        arrangement = arrayOf("2pa", "4kpahb", "5kpahbs", "7cKpbhsl", "7cKpbHslx", "3pAl", "6kpbHsAr", "8cKpBHSl", "8cKpBHSlxA", "4pbahlr", "8cKBHSoxAp", "9cKpBHSoLA"),
    )

    /** Late-night broken beat in G minor: ninth chords, electric keys, a walking bass. */
    private val blue = Style(
        scale = MINOR, chords = intArrayOf(0, 3, 5, 4, 0, 6, 5, 4), chordTones = intArrayOf(0, 2, 6, 8),
        kickA = "x..o......x.....", kickB = "x..x..x...x..o..",
        snare = "....x..o....x...", snareB = "....x..o.o..x..o",
        hatA = "x.x.x.x.x.x.x.x.", hatB = "x.xox.xoo.xox.xo",
        open = "..........x.....", perc = "..o...o..o....o.",
        bassA = "0---..0-7.-.4-6-", bassB = "0--.7.0-4.6-7.64",
        arpA = "0..1..2..3..6.5.", arpB = "0.41..23.4.16.53",
        leadCall = "3-----4-5---1---7---2---1-------", leadAnswer = "3---4---5-----6-1---2---0-------",
        bass = Patch(Wave.REED, sub = 0.25f, attack = 0.008f, decay = 0.7f, sustain = 0.4f, release = 0.06f, cutoff = 650f, cutoffPeak = 700f, cutoffDecay = 0.2f),
        arp = Patch(Wave.SINE, decay = 0.8f, release = 0.25f, fm = 1.3f, fmRatio = 1f, fmDecay = 0.35f),
        lead = Patch(Wave.TRIANGLE, voices = 2, spread = 8f, attack = 0.03f, decay = 1.4f, sustain = 0.65f, release = 0.25f, vibrato = 0.007f),
        pad = Patch(Wave.SINE, attack = 0.12f, decay = 1.8f, sustain = 0.5f, release = 0.6f, fm = 0.8f, fmRatio = 1f, fmDecay = 0.9f),
        cue = Patch(Wave.SINE, decay = 0.5f, release = 0.2f, fm = 2.2f, fmRatio = 4f, fmDecay = 0.07f),
        bassOctave = 0, arpOctave = 1, leadOctave = 2,
        bassGain = 0.36f, arpGain = 0.204f, leadGain = 0.300f, padGain = 0.105f, cueGain = 0.17f, drumGain = 0.6f,
        duck = 0.35f, feedback = 0.38f, reverb = 0.4f, master = 1.25f, swing = 0.22f,
        kit = {
            Kit(Drums.kick(140f, 50f, 0.04f, 0.34f, 0.2f), Drums.snare(205f, 0.5f, 0.65f, 0.2f, 1600f), Drums.hat(0.06f, 0.6f, 7200f), Drums.hat(0.35f, 0.65f, 6500f), Drums.rim(1750f), Drums.tom(95f), Drums.tom(150f))
        },
        arrangement = arrayOf("3pa", "4pahx", "5kpahxb", "6cKpbhsa", "7cKpbHsl", "8cKpBHslx", "4pAbhr", "7cKBHSxlp", "8cKBHSoAp", "3pal", "6kpbHsxAr", "8cKBHSolpx", "9cKBHSoLpA"),
    )

    /** Urgent E minor sprint: rolling sixteenth bass, hard square lead, sirens of octave arps. */
    private val last = Style(
        scale = MINOR, chords = intArrayOf(0, 0, 5, 6, 0, 3, 5, 4), chordTones = intArrayOf(0, 2, 4),
        kickA = "x...x...x...x...", kickB = "x...x..ox...x.x.",
        snare = "....x.......x...", snareB = "....x..x....x.oo",
        hatA = "o.x.o.x.o.x.o.x.", hatB = "xoxoxoxoxoxoxoxo",
        open = "..x...x...x...x.", perc = "o..o..o...o.o...",
        bassA = "0.000.000.007.0.", bassB = "0070007000700476",
        arpA = "0.7.1.2.6.2.1.3.", arpB = "0172016206720123",
        leadCall = "0---1---2-3-4---5-----6-7-------", leadAnswer = "6---7---2-3-5---3-----4-0-------",
        bass = Patch(Wave.SAW, voices = 2, spread = 10f, sub = 0.3f, decay = 0.14f, sustain = 0.3f, release = 0.03f, cutoff = 600f, cutoffPeak = 2400f, cutoffDecay = 0.1f),
        arp = Patch(Wave.SQUARE, decay = 0.18f, release = 0.1f, cutoff = 1800f, cutoffPeak = 5000f, cutoffDecay = 0.1f),
        lead = Patch(Wave.SQUARE, voices = 2, spread = 15f, attack = 0.008f, decay = 1f, sustain = 0.6f, release = 0.14f, cutoff = 3000f, cutoffPeak = 3000f, cutoffDecay = 0.3f, vibrato = 0.005f),
        pad = Patch(Wave.SAW, voices = 3, spread = 26f, attack = 0.2f, decay = 2f, sustain = 0.9f, release = 0.4f, cutoff = 2000f),
        cue = Patch(Wave.SAW, voices = 2, spread = 12f, decay = 0.22f, release = 0.1f, cutoff = 2500f, cutoffPeak = 5000f, cutoffDecay = 0.08f),
        bassOctave = -1, arpOctave = 1, leadOctave = 1,
        bassGain = 0.36f, arpGain = 0.120f, leadGain = 0.168f, padGain = 0.075f, cueGain = 0.15f, drumGain = 0.66f,
        duck = 0.6f, feedback = 0.32f, reverb = 0.26f, master = 1.25f, swing = 0f,
        kit = {
            Kit(Drums.kick(190f, 50f, 0.035f, 0.36f, 0.55f), Drums.snare(215f, 0.55f, 0.9f, 0.23f, 1500f), Drums.hat(0.03f, 0.5f, 7600f), Drums.hat(0.13f, 0.5f, 7000f), Drums.rim(2000f), Drums.tom(110f), Drums.tom(185f))
        },
        arrangement = arrayOf("3kpb", "4kpbh", "5kpbhsar", "7cKpbHsl", "7cKbHSAx", "8cKpBHSl", "3plA", "5kbHsAr", "8cKpBHSlo", "7cKBHSAxf", "8cKpBHSLo", "4pblhr", "8cKBHSoAxf", "9cKpBHSoLA"),
    )

    /** Open Channel: a B-minor engine room whose layers and motifs are recombined as it runs. */
    private val open = Style(
        scale = DORIAN, chords = intArrayOf(0, 6, 3, 4, 0, 2, 3, 6), chordTones = intArrayOf(0, 2, 4, 6),
        kickA = "x...x...x...x...", kickB = "x...x...x..xx...",
        snare = "....x.......x...", snareB = "....x.....o.x..o",
        hatA = "..x...x...x...x.", hatB = "oox.oox.oox.ooxo",
        open = "......x.......x.", perc = "x..o..x...o.x...",
        bassA = "0..0..0-..0.7.4.", bassB = "0.70.07-0.70.476",
        arpA = "0.1.2.4.3.5.6.7.", arpB = "01243.5612.40756",
        leadCall = "0---1-2-4-------3---4---5---1---", leadAnswer = "2-----4-3---5---7-----1-0-------",
        bass = Patch(Wave.SAW, voices = 2, spread = 8f, sub = 0.35f, decay = 0.24f, sustain = 0.3f, release = 0.04f, cutoff = 480f, cutoffPeak = 2200f, cutoffDecay = 0.16f),
        arp = Patch(Wave.REED, voices = 2, spread = 10f, decay = 0.24f, release = 0.12f, cutoff = 2200f, cutoffPeak = 4200f, cutoffDecay = 0.12f),
        lead = Patch(Wave.SINE, attack = 0.012f, decay = 1.2f, sustain = 0.45f, release = 0.25f, fm = 1.8f, fmRatio = 1f, fmDecay = 0.8f, vibrato = 0.004f),
        pad = Patch(Wave.SAW, voices = 3, spread = 24f, attack = 0.35f, decay = 2f, sustain = 0.9f, release = 0.55f, cutoff = 1500f),
        cue = Patch(Wave.SINE, decay = 0.3f, release = 0.12f, fm = 2f, fmRatio = 2f, fmDecay = 0.12f),
        bassOctave = -1, arpOctave = 1, leadOctave = 1,
        bassGain = 0.35f, arpGain = 0.180f, leadGain = 0.240f, padGain = 0.08f, cueGain = 0.18f, drumGain = 0.62f,
        duck = 0.55f, feedback = 0.4f, reverb = 0.32f, master = 1.25f, swing = 0.05f,
        kit = {
            Kit(Drums.kick(175f, 48f, 0.04f, 0.38f, 0.4f), Drums.snare(200f, 0.45f, 0.8f, 0.2f, 1800f), Drums.hat(0.04f, 0.55f, 7400f), Drums.hat(0.2f, 0.5f, 7000f), Drums.rim(1450f), Drums.tom(100f), Drums.tom(160f))
        },
        arrangement = arrayOf(),
    )

    private val all = arrayOf(amber, glass, violet, blue, last, open)
    fun of(track: Int): Style = all[track]
}
