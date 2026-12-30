package com.ds4cc.pulsevault.game

import com.ds4cc.pulsevault.core.Cues
import com.ds4cc.pulsevault.core.EndlessLevel
import com.ds4cc.pulsevault.core.Level
import com.ds4cc.pulsevault.core.SaveData
import com.ds4cc.pulsevault.core.Signals
import com.ds4cc.pulsevault.core.Sim
import com.ds4cc.pulsevault.core.World
import com.ds4cc.pulsevault.synth.Sfx
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/**
 * The whole game apart from drawing and platform services: screens, runs, scoring and the
 * audio/visual sync loop. Runs on the render thread; the UI thread only touches [input].
 */
class GameController(
    private val save: SaveData,
    private val audio: AudioPort,
    private val host: HostPort,
    /** Source of seeds for endless runs. */
    private val seeds: () -> Long = System::nanoTime,
) {
    val state = GameState(save)
    val input = InputQueue()

    private var last = 0L
    private var now = 0L
    private var acc = 0.0
    private var seed = PREVIEW_SEED
    /** The run [seed] belongs to; menus use the fixed preview seed instead. */
    private var runSeed = 0L
    private var drift = 0.0
    private var driftTime = 0f
    private var previewDelay = 0f
    private var musicSuppressed = false
    private var bestBefore = 0
    private var fingerDown = false
    private var keyDown = false
    /** Touch pointers still down and the spot each pressed, if any. */
    private val touches = HashMap<Int, Spot?>()

    init {
        state.selected = save.selected
        applyMix()
        open(Screen.TITLE)
    }

    fun resize(width: Float, insetL: Float, insetT: Float, insetR: Float, insetB: Float) {
        state.layout.resize(width, insetL, insetT, insetR, insetB)
        state.layout.arrange(state)
        resetFocus(state.focusByKey)
    }

    /** Clears menu-music suppression after returning to the app, without unpausing a run. */
    fun resume() = input.push(Input.APP_RESUME)

    /** Advances to [nanos] (the frame clock) and leaves [state] ready to draw. */
    fun frame(nanos: Long) {
        val dt = if (last == 0L) 0.0 else ((nanos - last) / 1e9).coerceIn(0.0, MAX_FRAME)
        last = nanos
        now = nanos
        state.clock += dt
        state.screenTime += dt.toFloat()
        drainInput()
        when (state.screen) {
            Screen.PLAY -> play(dt)
            Screen.PAUSE -> Unit
            else -> menu(dt)
        }
        val f = dt.toFloat()
        if (state.screen != Screen.PAUSE && !(state.screen == Screen.SETTINGS && state.settingsFrom == Screen.PAUSE)) {
            state.fx.update(f)
            state.shake = maxOf(0f, state.shake - f * 4.5f)
            state.squash = maxOf(0f, state.squash - f * 7f)
            state.flagPulse = maxOf(0f, state.flagPulse - f * 1.6f)
            state.pulseFlash = maxOf(0f, state.pulseFlash - f * 2.6f)
            state.toastTime = maxOf(0f, state.toastTime - f)
        }
    }

    // ---- Input ---------------------------------------------------------------------------

    private fun drainInput() {
        while (true) {
            val kind = input.poll() ?: return
            val x = input.x
            val y = input.y
            val pointer = input.pointerId
            when (kind) {
                Input.DOWN -> down(x, y, pointer)
                Input.MOVE -> move(x, pointer)
                Input.UP -> up(x, y, pointer)
                Input.POINTER_UP -> pointerUp(x, y, pointer)
                Input.CANCEL -> {
                    clearTouches()
                    syncHeld()
                }
                Input.DIR_UP -> direction(0, -1)
                Input.DIR_DOWN -> direction(0, 1)
                Input.DIR_LEFT -> direction(-1, 0)
                Input.DIR_RIGHT -> direction(1, 0)
                Input.KEY_DOWN -> {
                    musicSuppressed = false
                    if (state.screen == Screen.PLAY) {
                        keyDown = true
                        jump()
                    } else activateFocused()
                }
                Input.KEY_UP -> {
                    keyDown = false
                    syncHeld()
                }
                Input.BACK -> back()
                Input.AUTO_PAUSE -> {
                    musicSuppressed = true
                    if (state.screen == Screen.PLAY) pause()
                    audio.cut()
                }
                Input.APP_RESUME -> musicSuppressed = false
            }
        }
    }

    private fun down(x: Float, y: Float, pointer: Int) {
        musicSuppressed = false
        state.focusByKey = false
        val spot = state.layout.hit(x, y)
        if (state.screen == Screen.PLAY) {
            if (spot != null) pause() else {
                touches[pointer] = null
                fingerDown = true
                jump()
            }
            return
        }
        if (spot == null && state.screen == Screen.TITLE) {
            act(Action.PLAY, 0)
            return
        }
        touches[pointer] = spot
        if (spot != null) {
            state.pressed = spot
            val i = state.layout.spots.indexOf(spot)
            if (i >= 0) state.focusIndex = i
        }
        if (spot != null && spot.slider) slide(spot, x, false)
    }

    private fun move(x: Float, pointer: Int) {
        val spot = touches[pointer] ?: return
        if (spot.slider) slide(spot, x, false)
    }

    /** [Input.UP] is the last finger leaving; [Input.POINTER_UP] releases one finger while others stay down. */
    private fun up(x: Float, y: Float, pointer: Int) {
        val spot = touches[pointer]
        clearTouches()
        syncHeld()
        if (spot != null) {
            if (spot.slider) slide(spot, x, true) else if (spot.contains(x, y)) act(spot.action, spot.index)
        }
    }

    private fun pointerUp(x: Float, y: Float, pointer: Int) {
        val spot = touches.remove(pointer)
        if (state.pressed == null || touches.values.none { it === state.pressed }) {
            state.pressed = touches.values.firstOrNull { it != null }
        }
        if (touches.isEmpty()) fingerDown = false
        syncHeld()
        if (spot != null) {
            if (spot.slider) slide(spot, x, true) else if (spot.contains(x, y)) act(spot.action, spot.index)
        }
    }

    private fun clearTouches() {
        touches.clear()
        state.pressed = null
        fingerDown = false
    }

    private fun jump() {
        if (state.phase == Phase.RUNNING) state.sim.press()
        syncHeld()
    }

    private fun syncHeld() {
        state.sim.held = fingerDown || keyDown
    }

    private fun releaseAll() {
        clearTouches()
        keyDown = false
        state.sim.held = false
    }

    private fun focusedSpot(): Spot? {
        val spots = state.layout.spots
        if (spots.isEmpty()) return null
        return spots[state.focusIndex.coerceIn(0, spots.size - 1)]
    }

    private fun activateFocused() {
        val spot = focusedSpot() ?: return
        state.focusIndex = state.layout.spots.indexOf(spot).coerceAtLeast(0)
        state.focusByKey = true
        if (!spot.slider) act(spot.action, spot.index)
    }

    private fun direction(dx: Int, dy: Int) {
        if (state.screen == Screen.PLAY) {
            if (dx == 0 && dy < 0) {
                keyDown = true
                jump()
            }
            return
        }
        musicSuppressed = false
        state.focusByKey = true
        val spots = state.layout.spots
        val current = focusedSpot() ?: return
        state.focusIndex = spots.indexOf(current)
        if (dx != 0 && current.slider) {
            nudgeSlider(current, dx)
            return
        }
        var best = -1
        var bestScore = Float.MAX_VALUE
        var fallback = -1
        var fallbackScore = Float.MAX_VALUE
        for (i in spots.indices) {
            if (i == state.focusIndex) continue
            val s = spots[i]
            val along = dx * (s.cx - current.cx) + dy * (s.cy - current.cy)
            if (along <= 1f) continue
            val across = abs(if (dx != 0) s.cy - current.cy else s.cx - current.cx)
            val score = along + across * 2f
            if (score < fallbackScore) {
                fallbackScore = score
                fallback = i
            }
            if (across <= along && score < bestScore) {
                bestScore = score
                best = i
            }
        }
        state.focusIndex = if (best >= 0) best else if (fallback >= 0) fallback else state.focusIndex
    }

    private fun nudgeSlider(s: Spot, by: Int) {
        when (s.action) {
            Action.MUSIC -> save.musicVolume = (Math.round(save.musicVolume * 20) + by).coerceIn(0, 20) / 20f
            Action.SFX -> save.sfxVolume = (Math.round(save.sfxVolume * 20) + by).coerceIn(0, 20) / 20f
            Action.OFFSET -> {
                nudgeOffset(by * 5)
                return
            }
            else -> return
        }
        applyMix()
        save.save()
    }

    private fun back() {
        when (state.screen) {
            Screen.TITLE -> host.exit()
            Screen.SELECT -> { audio.play(Sfx.TAP); open(Screen.TITLE) }
            Screen.SETTINGS -> {
                audio.play(Sfx.TAP)
                if (state.confirmReset) {
                    state.confirmReset = false
                    state.layout.arrange(state)
                    resetFocus(state.focusByKey)
                } else leaveSettings()
            }
            Screen.PLAY -> if (state.phase == Phase.CLEARING) finish() else pause()
            Screen.PAUSE -> { audio.play(Sfx.TAP); quit() }
            Screen.RESULT -> { audio.play(Sfx.TAP); open(Screen.SELECT) }
        }
    }

    private fun act(a: Action, index: Int) {
        audio.play(Sfx.TAP)
        if (a != Action.SELECT) host.buzz(Buzz.TICK)
        when (a) {
            Action.PLAY -> open(Screen.SELECT)
            Action.SETTINGS -> {
                state.settingsFrom = state.screen
                open(Screen.SETTINGS)
            }
            Action.BACK -> if (state.screen == Screen.SETTINGS) leaveSettings() else open(Screen.TITLE)
            Action.SELECT -> if (state.selected != index) {
                state.selected = index
                save.selected = index
                save.save()
                audio.cut()
                previewDelay = PREVIEW_DEBOUNCE
            } else startRun()
            Action.PRACTICE -> {
                save.practice = !save.practice
                save.save()
            }
            Action.ENTER, Action.RESTART, Action.RETRY -> startRun()
            Action.NEXT -> {
                state.selected++
                save.selected = state.selected
                startRun()
            }
            Action.SIGNALS -> open(Screen.SELECT)
            Action.QUIT -> quit()
            Action.RESUME -> resumeRun()
            Action.OFFSET_DOWN -> nudgeOffset(-5)
            Action.OFFSET_UP -> nudgeOffset(5)
            Action.HAPTICS -> {
                save.haptics = !save.haptics
                save.save()
                host.buzz(Buzz.FLAG)
            }
            Action.RESET -> {
                state.confirmReset = true
                state.layout.arrange(state)
                resetFocus(state.focusByKey)
            }
            Action.RESET_NO, Action.RESET_YES -> {
                if (a == Action.RESET_YES) save.resetProgress()
                state.confirmReset = false
                state.layout.arrange(state)
                resetFocus(state.focusByKey)
            }
            Action.PAUSE, Action.MUSIC, Action.SFX, Action.OFFSET -> Unit
        }
    }

    private fun slide(s: Spot, x: Float, done: Boolean) {
        val f = Layout.fraction(s, x)
        when (s.action) {
            Action.MUSIC -> save.musicVolume = Math.round(f * 20) / 20f
            Action.SFX -> save.sfxVolume = Math.round(f * 20) / 20f
            else -> save.offsetMs = SaveData.OFFSET_MIN + Math.round(f * (SaveData.OFFSET_MAX - SaveData.OFFSET_MIN) / 5) * 5
        }
        applyMix()
        if (done) {
            save.save()
            if (s.action == Action.SFX) audio.play(Sfx.FLAG)
        }
    }

    private fun nudgeOffset(by: Int) {
        save.offsetMs = (save.offsetMs + by).coerceIn(SaveData.OFFSET_MIN, SaveData.OFFSET_MAX)
        applyMix()
        save.save()
    }

    private fun applyMix() = audio.setMix(save.musicVolume, save.sfxVolume, save.offsetMs)

    // ---- Screens -------------------------------------------------------------------------

    private fun open(s: Screen) {
        state.screen = s
        state.screenTime = 0f
        state.confirmReset = false
        clearTouches()
        syncHeld()
        state.layout.arrange(state)
        resetFocus(state.focusByKey)
        host.keepScreenOn(s == Screen.PLAY)
    }

    private fun resetFocus(byKey: Boolean = false) {
        val l = state.layout
        val spot = when (state.screen) {
            Screen.TITLE -> l.find(Action.PLAY)
            Screen.SELECT -> l.find(Action.SELECT, state.selected) ?: l.find(Action.ENTER)
            Screen.SETTINGS -> if (state.confirmReset) l.find(Action.RESET_NO) else l.find(Action.MUSIC)
            Screen.PLAY -> l.find(Action.PAUSE)
            Screen.PAUSE -> l.find(Action.RESUME)
            Screen.RESULT -> l.find(if (state.hasNext) Action.NEXT else Action.RETRY)
        } ?: l.spots.firstOrNull()
        state.focusIndex = if (spot == null) 0 else l.spots.indexOf(spot).coerceAtLeast(0)
        state.focusByKey = byKey
    }

    private fun leaveSettings() {
        save.save()
        if (state.settingsFrom == Screen.PAUSE) audio.cut()
        open(state.settingsFrom)
    }

    /** Menus play the selected signal softly; Settings opened from a run loops the section you are in. */
    private fun menu(dt: Double) {
        val fromRun = state.screen == Screen.SETTINGS && state.settingsFrom == Screen.PAUSE
        val after = state.screen == Screen.RESULT || (state.screen == Screen.SETTINGS && state.settingsFrom == Screen.RESULT)
        val wanted = if (fromRun || after) runSeed else PREVIEW_SEED
        previewDelay -= dt.toFloat()
        // The coda of a cleared run rings out before the menu music returns.
        if (previewDelay <= 0f && !(after && state.screenTime < 2.5f)) {
            seed = wanted
            audio.prepare(state.selected, seed)
            if (!musicSuppressed && !audio.active && audio.isReady(state.selected, seed)) {
                if (fromRun || (after && state.endless)) {
                    val at = if (after) state.finalX else state.sim.x
                    val from = floor(at / World.PHRASE_LENGTH) * SECTION_SECONDS
                    audio.start(from, after(0.15), PREVIEW_GAIN, from, from + SECTION_SECONDS)
                } else if (state.endless) audio.start(SECTION_SECONDS, after(0.15), PREVIEW_GAIN)
                else audio.start(SECTION_SECONDS * 3, after(0.15), PREVIEW_GAIN, SECTION_SECONDS * 3, state.signal.lengthSeconds.toDouble())
            }
        }
        val t = audio.songTime(now + lagNanos())
        if (!t.isNaN() && t >= 0) state.beat = t / World.BEAT_SECONDS else state.beat += dt / World.BEAT_SECONDS
    }

    // ---- Runs ----------------------------------------------------------------------------

    private fun startRun() {
        audio.cut()
        val endless = state.endless
        runSeed = if (endless) seeds() else PREVIEW_SEED
        if (endless && runSeed == PREVIEW_SEED) runSeed++
        seed = runSeed
        state.practiceRun = save.practice && !endless
        val level: Level = if (endless) EndlessLevel(runSeed) else state.levels[state.selected]
        state.sim = Sim(level, state.practiceRun)
        state.attempt = 0
        state.deaths = 0
        state.jumps = 0
        state.onPulse = 0
        state.hint = !save.hintSeen
        state.newBest = false
        state.newSecured = false
        state.newFlawless = false
        state.flawlessRun = false
        state.toastTime = 0f
        state.clearTime = 0f
        acc = 0.0
        state.shake = 0f
        state.fx.clear()
        bestBefore = if (endless) save.endlessBest else save.best[state.selected]
        releaseAll()
        beginAttempt()
        audio.prepare(state.selected, seed)
        state.loading = 0f
        state.phase = Phase.LOADING
        open(Screen.PLAY)
        place()
    }

    private fun beginAttempt() {
        state.attempt++
        save.attempts[state.selected]++
        save.save()
        drift = 0.0
        driftTime = 0f
        state.pulseFlash = 0f
        state.fx.clearTrail()
    }

    private fun play(dt: Double) {
        when (state.phase) {
            Phase.LOADING -> {
                state.loading = audio.progress
                state.beat += dt / World.BEAT_SECONDS
                if (audio.isReady(state.selected, seed)) countIn(START_COUNT)
            }
            Phase.COUNT_IN -> {
                state.countIn -= dt
                state.beat = (state.sim.time + acc - state.countIn) / World.BEAT_SECONDS
                if (state.countIn <= 0) {
                    // Spend the overshoot now so the first moving frame is a normal one.
                    state.phase = Phase.RUNNING
                    val late = -state.countIn
                    state.countIn = 0.0
                    run(late)
                }
            }
            Phase.RUNNING -> run(dt)
            Phase.CLEARING -> clearing(dt)
        }
        place()
    }

    /** Holds the cell still for [seconds] while music is queued to land exactly when it moves. */
    private fun countIn(seconds: Double) {
        state.phase = Phase.COUNT_IN
        state.countIn = seconds
        state.countInTotal = seconds
        audio.start(shownTime(), after(seconds + host.displayLag), 1f)
    }

    private fun run(dt: Double) {
        acc += dt * syncRate(dt)
        while (acc >= World.DT && state.phase == Phase.RUNNING && state.screen == Screen.PLAY) {
            acc -= World.DT
            step()
        }
    }

    /**
     * Compares what is heard with what is shown and returns a playback rate for the simulation
     * within 1.5% of real time. If the two are ever far apart (a stall, a route change) the music
     * is re-seated instead; the player is never moved.
     */
    private fun syncRate(dt: Double): Double {
        if (state.sim.dead > 0) return 1.0
        val heard = audio.songTime(now + lagNanos())
        if (heard.isNaN()) {
            // The output was lost mid-run (its device vanished): bring the music back in place.
            if (!audio.active && audio.isReady(state.selected, seed)) audio.start(shownTime() + dt + 0.25, after(0.25 + host.displayLag), 1f)
            return 1.0
        }
        val shown = shownTime() + dt
        val error = heard - shown
        // Smooth over about a quarter second: timestamps jitter, real drift does not.
        drift += (error - drift) * minOf(1.0, dt * 6)
        if (abs(drift) > RESEAT_ERROR) {
            driftTime += dt.toFloat()
            if (driftTime > 0.6f) {
                audio.start(shown + 0.12, after(0.12 + host.displayLag), 1f)
                drift = 0.0
                driftTime = 0f
            }
        } else driftTime = 0f
        if (abs(drift) < 0.002) return 1.0
        return 1.0 + (drift * 0.5).coerceIn(-MAX_NUDGE, MAX_NUDGE)
    }

    private fun step() {
        val sim = state.sim
        val e = sim.step()
        val fx = state.fx
        if (e and Sim.RESPAWNED != 0) {
            if (state.endless) return finish()
            beginAttempt()
            bestBefore = save.best[state.selected]
            return
        }
        if (sim.dead <= 0) fx.pushTrail(sim.x, sim.y)
        if (e and Sim.LANDED != 0) {
            state.squash = 1f
            audio.play(Sfx.LAND)
            val foot = (sim.y + World.CELL).toFloat()
            for (i in 0 until 5) fx.emit(sim.x.toFloat() + 4 + i * 6, foot - 1, 120 - fx.random() * 260, -40 - fx.random() * 90, 0.32f, 3.5f, 2)
        }
        if (e and Sim.JUMPED != 0) {
            audio.play(Sfx.JUMP)
            state.jumps++
            if (onPickup(sim.x)) {
                state.onPulse++
                state.pulseFlash = 1f
            }
            for (i in 0 until 3) fx.emit(sim.x.toFloat() + 6, (sim.y + World.CELL).toFloat() - 1, -40 - fx.random() * 160, -20 - fx.random() * 50, 0.28f, 3f, 2)
        }
        if (e and Sim.FLAG != 0) {
            state.flagPulse = 1f
            audio.play(Sfx.FLAG)
            host.buzz(Buzz.FLAG)
        }
        if (state.hint && sim.x > World.PHRASE_LENGTH) {
            state.hint = false
            save.hintSeen = true
        }
        if (e and Sim.DIED != 0) died()
        if (e and Sim.CLEARED != 0) cleared()
    }

    /** True when a take-off at [x] is within [PULSE_WINDOW] of a pickup the music plays. */
    private fun onPickup(x: Double): Boolean {
        val phrases = state.level.phrases
        val k = Math.floor((x + World.BEAT) / World.PHRASE_LENGTH).toInt()
        for (p in maxOf(0, k - 1)..minOf(phrases.size - 1, k)) {
            val pattern = phrases[p]
            for (j in pattern.indices) {
                val ch = pattern[j]
                if (ch == '.') continue
                val at = (p * World.PHRASE_BEATS + World.RUNWAY_BEATS + j) * World.BEAT - Cues.pickupSixteenths(ch) * World.BEAT / 4
                if (Math.abs(x - at) <= PULSE_WINDOW) return true
            }
        }
        return false
    }

    private fun died() {
        val sim = state.sim
        state.deaths++
        state.finalX = sim.x
        state.shake = 1f
        val fx = state.fx
        val cx = (sim.x + World.CELL / 2).toFloat()
        val cy = minOf((sim.y + World.CELL / 2).toFloat(), 424f)
        for (i in 0 until 40) {
            fx.emit(cx, cy, (fx.random() - 0.42f) * 620, -80 - fx.random() * 420, 0.35f + fx.random() * 0.45f, 3f + fx.random() * 6f, if (i % 3 == 0) 1 else 0)
        }
        audio.play(Sfx.DEATH)
        host.buzz(Buzz.DEATH)
        recordBest()
        if (state.endless) {
            audio.cut()
        } else {
            // The freeze doubles as pre-roll: silence now, first note exactly on the respawn.
            audio.start(sim.respawnX / World.SPEED - World.DT, after(ceil(sim.dead / World.DT) * World.DT - acc + host.displayLag), 1f)
        }
    }

    /** Keeps the best result so far; returns nothing but may raise the "new best" toast. */
    private fun recordBest() {
        val sim = state.sim
        if (state.endless) {
            val beats = (sim.x / World.BEAT).toInt()
            state.newBest = beats > bestBefore
            save.endlessBest = maxOf(save.endlessBest, beats)
        } else {
            val p = (sim.progress * 1000).toInt()
            val i = state.selected
            if (state.practiceRun) save.practiceBest[i] = maxOf(save.practiceBest[i], p)
            else if (p > save.best[i]) {
                if (bestBefore > 0 && p / 10 > bestBefore / 10) {
                    state.toast = "NEW BEST ${p / 10}%"
                    state.toastTime = 1.8f
                }
                save.best[i] = p
            }
        }
        save.save()
    }

    private fun cleared() {
        val i = state.selected
        state.newBest = false
        state.newSecured = false
        state.newFlawless = false
        state.flawlessRun = false
        if (state.practiceRun) {
            state.outcome = Outcome.REHEARSED
            save.practiceBest[i] = 1000
        } else {
            state.outcome = Outcome.SECURED
            state.flawlessRun = state.attempt == 1
            state.newSecured = !save.secured[i]
            state.newFlawless = state.flawlessRun && !save.flawless[i]
            save.secured[i] = true
            if (state.flawlessRun) save.flawless[i] = true
            save.best[i] = 1000
        }
        save.hintSeen = true
        save.save()
        state.phase = Phase.CLEARING
        state.clearTime = 0f
        acc = 0.0
        audio.play(Sfx.CLEAR)
        host.buzz(Buzz.CLEAR)
        val fx = state.fx
        val gx = state.level.end.toFloat() + 60
        for (q in 0 until 60) {
            fx.emit(gx + (fx.random() - 0.5f) * 120, 400 - fx.random() * 180, (fx.random() - 0.3f) * 300, -120 - fx.random() * 380, 0.9f + fx.random() * 1.2f, 3f + fx.random() * 5f, q % 3)
        }
    }

    private fun clearing(dt: Double) {
        state.clearTime += dt.toFloat()
        acc += dt
        while (acc >= World.DT) {
            acc -= World.DT
            // Ease to a stop at the focus of the vault arch.
            val ease = (1.0 - state.clearTime / GLIDE_SECONDS).coerceIn(0.0, 1.0)
            state.sim.coast(ease)
            if (ease > 0.02) state.fx.pushTrail(state.sim.x, state.sim.y)
        }
        if (state.clearTime >= CLEAR_SECONDS) finish()
    }

    private fun finish() {
        if (state.endless) state.outcome = Outcome.ENDLESS
        releaseAll()
        open(Screen.RESULT)
        if (state.newSecured || state.newFlawless || (state.endless && state.newBest)) audio.play(Sfx.MEDAL)
    }

    private fun pause() {
        if (state.phase == Phase.CLEARING) return
        releaseAll()
        audio.cut()
        open(Screen.PAUSE)
    }

    private fun resumeRun() {
        releaseAll()
        open(Screen.PLAY)
        if (state.phase == Phase.LOADING) return
        audio.prepare(state.selected, seed)
        if (state.sim.dead > 0) {
            // Paused during the death freeze: finish it quietly and start the next attempt.
            while (state.sim.dead > 0) step()
            if (state.screen != Screen.PLAY) return
        }
        if (audio.isReady(state.selected, seed)) countIn(RESUME_COUNT) else state.phase = Phase.LOADING
    }

    private fun quit() {
        recordBest()
        audio.cut()
        open(Screen.SELECT)
    }

    /** Fills the interpolated transform for drawing. */
    private fun place() {
        val s = state.sim
        val a = (acc / World.DT).coerceIn(0.0, 1.0)
        state.x = s.prevX + (s.x - s.prevX) * a
        state.y = s.prevY + (s.y - s.prevY) * a
        state.rot = s.prevRot + (s.rot - s.prevRot) * a
        if (state.phase == Phase.RUNNING || state.phase == Phase.CLEARING) {
            state.beat = if (state.phase == Phase.CLEARING) (s.level.end / World.BEAT) + state.clearTime * 2 else state.x / World.BEAT
        }
    }

    /** Song time of the interpolated position on screen, which trails the simulation by one step. */
    private fun shownTime() = state.sim.time + acc - World.DT

    /** Absolute time [seconds] after the frame being built. */
    private fun after(seconds: Double) = now + (seconds * 1e9).toLong()

    private fun lagNanos() = (host.displayLag * 1e9).toLong()

    companion object {
        const val PREVIEW_SEED = 0x5EED5L
        const val SECTION_SECONDS = World.PHRASE_BEATS * World.BEAT_SECONDS
        const val START_COUNT = 0.75
        /** Three beats: 3, 2, 1. */
        const val RESUME_COUNT = 1.5
        const val CLEAR_SECONDS = 2.6f
        private const val GLIDE_SECONDS = 1.1
        /** How far past the finish the cell comes to rest; the arch is centred there. */
        const val GLIDE_DISTANCE = World.SPEED * GLIDE_SECONDS / 2
        private const val PREVIEW_GAIN = 0.5f
        private const val PREVIEW_DEBOUNCE = 0.3f
        private const val MAX_FRAME = 0.075
        /** How far from the pickup, in world units, a take-off still counts as on the pulse (50 ms). */
        private const val PULSE_WINDOW = 18.0
        private const val MAX_NUDGE = 0.015
        private const val RESEAT_ERROR = 0.12
    }
}
