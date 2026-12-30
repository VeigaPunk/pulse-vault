package com.ds4cc.pulsevault.game

import com.ds4cc.pulsevault.core.SaveData
import com.ds4cc.pulsevault.core.Signals
import com.ds4cc.pulsevault.core.World
import com.ds4cc.pulsevault.synth.Sfx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class FlowTest {
    private fun enter(r: Rig, track: Int) {
        r.tap(Action.PLAY)
        if (r.s.selected != track) r.tap(Action.SELECT, track)
        r.tap(Action.ENTER)
    }

    @Test
    fun backWalksFromGameplayToExit() {
        val r = Rig()
        enter(r, 1)
        assertEquals(Screen.PLAY, r.s.screen)
        assertTrue(r.host.awake)
        r.run(2.0)
        r.back(); assertEquals(Screen.PAUSE, r.s.screen)
        assertFalse(r.host.awake)
        r.back(); assertEquals(Screen.SELECT, r.s.screen)
        r.back(); assertEquals(Screen.TITLE, r.s.screen)
        assertEquals(0, r.host.exits)
        r.back(); assertEquals(1, r.host.exits)
    }

    @Test
    fun everySignalCanBeClearedThroughTheRealGameAtAnyRefreshRate() {
        for ((i, hz) in listOf(60, 90, 120, 144, 60).withIndex()) {
            val r = Rig(hz = hz)
            enter(r, i)
            r.playUntil { r.s.screen == Screen.RESULT }
            assertEquals(Outcome.SECURED, r.s.outcome)
            assertEquals("$hz Hz", 0, r.s.deaths)
            assertTrue(r.save.secured[i] && r.save.flawless[i] && r.s.newFlawless)
            assertEquals(1000, r.save.best[i])
            assertEquals(1, r.save.attempts[i])
            assertEquals(i < 4, r.s.layout.find(Action.NEXT) != null)
            assertTrue(Sfx.CLEAR in r.audio.played && Buzz.CLEAR in r.host.buzzes)
        }
    }

    @Test
    fun aClearAfterADeathIsSecuredButNotFlawless() {
        val r = Rig()
        enter(r, 0)
        r.run(4.0)
        assertTrue(r.s.attempt >= 2)
        val deaths = r.s.deaths
        // Wait for the start of an attempt so the pickup bot is in step.
        while (r.s.sim.x > 30) r.frame()
        r.playUntil { r.s.screen == Screen.RESULT }
        assertTrue(r.save.secured[0])
        assertFalse(r.save.flawless[0])
        assertTrue(r.s.deaths >= deaths)
    }

    @Test
    fun practiceRestartsAtFlagsAndEarnsNoMedal() {
        val r = Rig()
        r.tap(Action.PLAY)
        r.tap(Action.PRACTICE)
        r.tap(Action.ENTER)
        r.playUntil { r.s.sim.x > World.PHRASE_LENGTH + 400 }
        while (r.s.deaths == 0) r.frame()
        assertEquals("music is cued to the flag", World.PHRASE_LENGTH / World.SPEED, r.audio.lastSong, 0.01)
        while (r.s.sim.dead > 0) r.frame()
        assertEquals(World.PHRASE_LENGTH, r.s.sim.x, 30.0)
        assertEquals(2, r.s.attempt)
        assertTrue(Sfx.FLAG in r.audio.played)
        assertEquals("practice does not count as best", 0, r.save.best[0])
        assertTrue(r.save.practiceBest[0] > 0)
    }

    @Test
    fun musicIsScheduledToLandExactlyOnTheRespawn() {
        for (hz in listOf(60, 90, 144)) {
            val r = Rig(hz = hz)
            enter(r, 0)
            while (r.s.deaths == 0) r.frame()
            while (r.s.sim.x > 100) r.frame()
            while (r.s.sim.x < 400) r.frame()
            // Heard song time and shown position agree at the moment the frame is visible.
            val heard = r.audio.songTime(r.nanos + (r.host.displayLag * 1e9).toLong())
            assertEquals("$hz Hz", r.s.x / World.SPEED, heard, 0.004)
        }
    }

    @Test
    fun driftConvergesByNudgingAndNeverTeleports() {
        val r = Rig()
        enter(r, 0)
        while (r.s.phase != Phase.RUNNING) r.frame()
        r.audio.latency = 0.06
        var maxStep = 0.0
        var x = r.s.x
        val starts = r.audio.starts
        r.playUntil {
            maxStep = maxOf(maxStep, abs(r.s.x - x)); x = r.s.x
            r.s.sim.time > 14
        }
        val error = r.audio.songTime(r.nanos + (r.host.displayLag * 1e9).toLong()) - r.s.x / World.SPEED
        assertTrue("residual ${error * 1000} ms", abs(error) < 0.008)
        assertTrue("largest frame step $maxStep", maxStep < 360.0 / 60 * 1.02)
        assertEquals("no restart needed", starts, r.audio.starts)
    }

    @Test
    fun largeErrorReseatsTheMusicInstead() {
        val r = Rig()
        enter(r, 0)
        while (r.s.phase != Phase.RUNNING) r.frame()
        r.audio.latency = 0.5
        val starts = r.audio.starts
        r.playUntil { r.s.sim.time > 3 }
        assertTrue(r.audio.starts > starts)
        assertEquals(0, r.s.deaths)
    }

    @Test
    fun lostAudioOutputIsPickedUpAgain() {
        val r = Rig()
        enter(r, 0)
        r.playUntil { r.s.sim.time > 2 }
        r.audio.cut()
        r.frame()
        assertTrue(r.audio.active)
        val heard = r.audio.songTime(r.nanos + (r.host.displayLag * 1e9).toLong())
        assertEquals(r.s.x / World.SPEED, heard, 0.02)
    }

    @Test
    fun pauseHoldsPositionAndResumeCountsIn() {
        val r = Rig()
        enter(r, 0)
        r.playUntil { r.s.x > 750 }
        r.game.input.push(Input.AUTO_PAUSE)
        r.frame()
        val x = r.s.x
        assertEquals(Screen.PAUSE, r.s.screen)
        assertFalse(r.audio.active)
        r.run(5.0)
        assertEquals(x, r.s.x, 0.0)
        // A detour through settings must not disturb the run.
        r.tap(Action.SETTINGS)
        r.run(1.0)
        r.back()
        assertEquals(Screen.PAUSE, r.s.screen)
        r.tap(Action.RESUME)
        assertEquals(Phase.COUNT_IN, r.s.phase)
        assertEquals("music resumes from the held phase", x / World.SPEED, r.audio.lastSong, 1e-6)
        r.run(1.3)
        assertEquals(x, r.s.x, 0.0)
        r.run(0.4)
        assertTrue(r.s.x > x)
        assertEquals(1, r.s.attempt)
    }

    @Test
    fun endlessScoresBeatsAndEndsOnTheFirstHit() {
        val r = Rig()
        enter(r, Signals.ENDLESS)
        r.playUntil { r.s.x > 40 * World.BEAT }
        while (r.s.screen == Screen.PLAY) r.frame()
        assertEquals(Outcome.ENDLESS, r.s.outcome)
        assertTrue(r.s.finalBeats >= 40)
        assertEquals(r.s.finalBeats, r.save.endlessBest)
        assertTrue(r.s.newBest)
        assertEquals(null, r.s.layout.find(Action.NEXT))
        r.tap(Action.RETRY)
        assertEquals(Screen.PLAY, r.s.screen)
        assertEquals(0, r.s.beatsSurvived)
    }

    @Test
    fun loadingWaitsForMusicAndCanBeLeft() {
        val r = Rig()
        r.audio.ready = false
        enter(r, 0)
        r.run(2.0)
        assertEquals(Phase.LOADING, r.s.phase)
        assertEquals(0.0, r.s.sim.x, 0.0)
        r.back(); r.tap(Action.RESUME)
        assertEquals(Phase.LOADING, r.s.phase)
        r.audio.ready = true
        r.run(1.0)
        assertEquals(Phase.RUNNING, r.s.phase)
    }

    @Test
    fun holdingRepeatsAndReleasingStops() {
        val r = Rig()
        enter(r, 0)
        while (r.s.phase != Phase.RUNNING) r.frame()
        r.game.input.push(Input.DOWN, 500f, 300f)
        r.run(1.5)
        assertTrue(r.audio.played.count { it == Sfx.JUMP } >= 2)
        r.game.input.push(Input.UP, 500f, 300f)
        r.frame()
        assertFalse(r.s.sim.held)
    }

    @Test
    fun settingsPersistAndResetNeedsConfirmation() {
        val r = Rig(setup = { it.map["best0"] = 440; it.map["secured1"] = 1; it.map["attempts0"] = 9 })
        r.tap(Action.SETTINGS)
        val m = r.s.layout.find(Action.MUSIC)!!
        r.game.input.push(Input.DOWN, m.x + m.w * 0.25f, m.cy)
        r.game.input.push(Input.UP, m.x + m.w * 0.5f, m.cy)
        r.frame()
        assertEquals(0.5f, r.save.musicVolume, 0.001f)
        repeat(3) { r.tap(Action.OFFSET_UP) }
        assertEquals(15, r.save.offsetMs)
        assertEquals(15, r.audio.offsetMs)
        r.tap(Action.HAPTICS)
        assertEquals(0, r.store.map["haptics"])
        r.tap(Action.RESET)
        r.back()
        assertEquals("back only closes the question", 440, r.save.best[0])
        assertEquals(Screen.SETTINGS, r.s.screen)
        r.tap(Action.RESET); r.tap(Action.RESET_NO)
        assertEquals(440, r.save.best[0])
        r.tap(Action.RESET); r.tap(Action.RESET_YES)
        assertEquals(0, r.save.best[0])
        assertFalse(r.save.secured[1])
        assertEquals("settings survive a reset", 15, r.save.offsetMs)
        r.back(); assertEquals(Screen.TITLE, r.s.screen)
    }

    @Test
    fun endlessMenuPreviewStartsInPreRenderedSection() {
        val r = Rig()
        r.tap(Action.PLAY)
        r.tap(Action.SELECT, Signals.ENDLESS)
        r.run(0.5)
        assertEquals(GameController.SECTION_SECONDS, r.audio.lastSong, 0.0)
    }

    @Test
    fun selectedCardIsPersistedImmediately() {
        val r = Rig()
        r.tap(Action.PLAY)
        r.tap(Action.SELECT, 2)
        r.back()
        assertEquals(2, SaveData(r.store).apply { load() }.selected)
    }

    @Test
    fun keyboardFocusMovesAndEnterActivatesFocusedSpot() {
        val r = Rig()
        fun focused() = r.s.layout.spots[r.s.focusIndex]
        fun key(input: Input) {
            r.game.input.push(input)
            r.frame()
        }

        assertEquals(Action.PLAY, focused().action)
        assertFalse(r.s.focusByKey)
        key(Input.DIR_RIGHT)
        assertEquals(Action.SETTINGS, focused().action)
        assertTrue(r.s.focusByKey)
        key(Input.KEY_DOWN)
        assertEquals(Screen.SETTINGS, r.s.screen)
        assertEquals(Action.MUSIC, focused().action)

        val volume = r.save.musicVolume
        key(Input.DIR_LEFT)
        assertEquals(volume - 0.05f, r.save.musicVolume, 0.001f)
        assertEquals(Action.MUSIC, focused().action)
        key(Input.DIR_DOWN)
        assertEquals(Action.SFX, focused().action)
        key(Input.DIR_DOWN)
        assertEquals(Action.HAPTICS, focused().action)
        val haptics = r.save.haptics
        key(Input.KEY_DOWN)
        assertEquals(!haptics, r.save.haptics)

        r.back()
        assertEquals(Screen.TITLE, r.s.screen)
        r.tap(Action.PLAY)
        assertEquals(Screen.SELECT, r.s.screen)
        assertEquals(Action.SELECT, focused().action)
        assertEquals(0, focused().index)
        key(Input.DIR_RIGHT)
        assertEquals(Action.SELECT, focused().action)
        assertEquals(1, focused().index)
        assertEquals("arrows move focus without selecting", 0, r.s.selected)
        key(Input.KEY_DOWN)
        assertEquals(1, r.s.selected)
        assertEquals(Screen.SELECT, r.s.screen)
        key(Input.KEY_DOWN)
        assertEquals(Screen.PLAY, r.s.screen)
        assertEquals(1, r.s.selected)
    }

    @Test
    fun playKeysStillJumpAndPauseAndResultsCanChooseOtherButtons() {
        val r = Rig()
        fun focused() = r.s.layout.spots[r.s.focusIndex]
        fun key(input: Input) {
            r.game.input.push(input)
            r.frame()
        }

        r.tap(Action.PLAY)
        r.tap(Action.ENTER)
        while (r.s.phase != Phase.RUNNING) r.frame()
        key(Input.DIR_UP)
        assertTrue(r.s.sim.held)
        key(Input.KEY_UP)
        assertFalse(r.s.sim.held)
        key(Input.KEY_DOWN)
        assertTrue(r.s.sim.held)
        key(Input.KEY_UP)
        assertFalse(r.s.sim.held)

        r.back()
        assertEquals(Screen.PAUSE, r.s.screen)
        assertEquals(Action.RESUME, focused().action)
        key(Input.DIR_RIGHT)
        assertEquals(Action.RESTART, focused().action)
        key(Input.DIR_RIGHT)
        assertEquals(Action.SETTINGS, focused().action)
        key(Input.KEY_DOWN)
        assertEquals(Screen.SETTINGS, r.s.screen)
        assertEquals(Screen.PAUSE, r.s.settingsFrom)
        r.back()
        assertEquals(Screen.PAUSE, r.s.screen)
        assertEquals(Action.RESUME, focused().action)
        key(Input.KEY_DOWN)
        assertEquals(Screen.PLAY, r.s.screen)

        r.playUntil { r.s.screen == Screen.RESULT }
        assertEquals(Action.NEXT, focused().action)
        key(Input.DIR_RIGHT)
        assertEquals(Action.RETRY, focused().action)
        key(Input.KEY_DOWN)
        assertEquals(Screen.PLAY, r.s.screen)
        assertEquals(0, r.s.selected)
    }

    @Test
    fun multiTouchPointersKeepTheirOwnPressAndHold() {
        val r = Rig()
        r.tap(Action.PLAY)
        assertEquals(Screen.SELECT, r.s.screen)
        val card1 = r.s.layout.find(Action.SELECT, 1)!!
        val card2 = r.s.layout.find(Action.SELECT, 2)!!
        r.game.input.push(Input.DOWN, card1.cx, card1.cy, 11)
        r.game.input.push(Input.DOWN, card2.cx, card2.cy, 12)
        r.frame()
        assertEquals(card2, r.s.pressed)
        r.game.input.push(Input.POINTER_UP, card1.cx, card1.cy, 11)
        r.frame()
        assertEquals(1, r.s.selected)
        assertEquals(card2, r.s.pressed)
        r.game.input.push(Input.UP, card2.cx, card2.cy, 12)
        r.frame()
        assertEquals(2, r.s.selected)
        assertEquals(null, r.s.pressed)

        r.tap(Action.SETTINGS)
        assertEquals(Screen.SETTINGS, r.s.screen)
        val music = r.s.layout.find(Action.MUSIC)!!
        val hap = r.s.layout.find(Action.HAPTICS)!!
        r.game.input.push(Input.DOWN, music.x + music.w * 0.2f, music.cy, 21)
        r.game.input.push(Input.DOWN, hap.cx, hap.cy, 22)
        r.frame()
        assertEquals(0.2f, r.save.musicVolume, 0.001f)
        // The second finger moves elsewhere; only the first finger's MOVE drags the slider.
        r.game.input.push(Input.MOVE, music.right, hap.cy, 22)
        r.game.input.push(Input.MOVE, music.x + music.w * 0.7f, music.cy, 21)
        r.frame()
        assertEquals(0.7f, r.save.musicVolume, 0.001f)
        r.game.input.push(Input.POINTER_UP, hap.cx, hap.cy, 22)
        r.frame()
        assertEquals("button finger's lift toggles its own button", 0, r.store.map["haptics"])
        assertEquals(0.7f, r.save.musicVolume, 0.001f)
        assertEquals("first finger still owns the pressed spot", music, r.s.pressed)
        r.game.input.push(Input.MOVE, music.x + music.w * 0.9f, music.cy, 21)
        r.game.input.push(Input.UP, music.x + music.w * 0.9f, music.cy, 21)
        r.frame()
        assertEquals(0.9f, r.save.musicVolume, 0.001f)
        assertEquals(90, r.store.map["music"])
        assertEquals(null, r.s.pressed)

        r.back()
        r.tap(Action.ENTER)
        while (r.s.phase != Phase.RUNNING) r.frame()
        r.game.input.push(Input.DOWN, 500f, 300f, 31)
        r.game.input.push(Input.DOWN, 600f, 300f, 32)
        r.frame()
        assertTrue(r.s.sim.held)
        r.game.input.push(Input.POINTER_UP, 600f, 300f, 32)
        r.frame()
        assertTrue("non-last finger lift keeps the hold", r.s.sim.held)
        r.game.input.push(Input.UP, 500f, 300f, 31)
        r.frame()
        assertFalse("last finger release clears the hold", r.s.sim.held)
        r.game.input.push(Input.DOWN, 500f, 300f, 33)
        r.frame()
        assertTrue(r.s.sim.held)
        r.game.input.push(Input.CANCEL)
        r.frame()
        assertFalse(r.s.sim.held)
    }

    @Test
    fun menuMusicStaysOffAfterAutoPauseUntilUserReturns() {
        val r = Rig()
        r.tap(Action.PLAY)
        r.run(0.5)
        assertTrue(r.audio.active)
        r.game.input.push(Input.AUTO_PAUSE)
        r.frame()
        assertEquals(Screen.SELECT, r.s.screen)
        assertFalse(r.audio.active)
        r.run(1.0)
        assertFalse(r.audio.active)

        r.game.input.push(Input.DOWN, 600f, 40f)
        r.frame()
        assertTrue(r.audio.active)
        r.game.input.push(Input.UP, 600f, 40f)
        r.frame()

        r.game.input.push(Input.AUTO_PAUSE)
        r.frame()
        assertFalse(r.audio.active)
        r.game.resume()
        r.run(0.2)
        assertTrue(r.audio.active)
    }

    @Test
    fun runSectionSettingsLoopStopsOnAutoPause() {
        val r = Rig()
        enter(r, 0)
        r.run(1.0)
        r.back()
        r.tap(Action.SETTINGS)
        r.run(0.5)
        assertTrue(r.audio.active)
        r.game.input.push(Input.AUTO_PAUSE)
        r.frame()
        assertEquals(Screen.SETTINGS, r.s.screen)
        assertFalse(r.audio.active)
        r.run(1.0)
        assertFalse(r.audio.active)
    }

    @Test
    fun pulseCountsSpanTheRunAndShowOnPracticeResults() {
        val r = Rig()
        enter(r, 0)
        while (r.s.phase != Phase.RUNNING) r.frame()
        r.touch()
        r.frame()
        assertEquals(1, r.s.jumps)
        assertEquals(0, r.s.onPulse)
        while (r.s.attempt < 2) r.frame()
        assertEquals(1, r.s.jumps)
        assertEquals(0, r.s.onPulse)
        while (r.s.sim.x > 30) r.frame()
        r.playUntil { r.s.screen == Screen.RESULT }
        assertEquals(r.s.jumps - 1, r.s.onPulse)

        val p = Rig()
        p.tap(Action.PLAY)
        p.tap(Action.PRACTICE)
        p.tap(Action.ENTER)
        while (p.s.phase != Phase.RUNNING) p.frame()
        p.touch()
        p.frame()
        assertEquals(1, p.s.jumps)
        p.playUntil { p.s.screen == Screen.RESULT }
        assertEquals(Outcome.REHEARSED, p.s.outcome)
        assertEquals(p.s.jumps - 1, p.s.onPulse)
    }

    @Test
    fun damagedSavesAreClamped() {
        val r = Rig(setup = { it.map["best0"] = 99999; it.map["selected"] = 42; it.map["offset"] = -9000; it.map["music"] = -4 })
        assertEquals(1000, r.save.best[0])
        assertEquals(5, r.save.selected)
        assertEquals(-150, r.save.offsetMs)
        assertEquals(0f, r.save.musicVolume, 0f)
    }

    @Test
    fun touchTargetsAreLargeAndInsideTheScreen() {
        for ((w, inset) in listOf(960f to 0f, 1200f to 60f, 720f to 0f)) {
            val r = Rig(w, inset)
            fun check(name: String) {
                val spots = r.s.layout.spots
                for (a in spots) {
                    // 540 units is 360 dp on the smallest common phones: 72 units = 48 dp.
                    assertTrue("$name ${a.action} height", a.h + 2 * a.slop >= 72f)
                    assertTrue("$name ${a.action} width", a.w + 2 * a.slop >= 72f)
                    assertTrue("$name ${a.action} on screen", a.x >= inset && a.right <= w - inset && a.y >= 0 && a.bottom <= 540)
                    for (b in spots) if (a !== b) {
                        val apart = a.right <= b.x || b.right <= a.x || a.bottom <= b.y || b.bottom <= a.y
                        assertTrue("$name ${a.action} over ${b.action} at $w", apart)
                    }
                }
            }
            check("title")
            r.tap(Action.SETTINGS); check("settings")
            r.tap(Action.RESET); check("confirm")
            r.back(); r.back()
            r.tap(Action.PLAY); check("select")
            r.tap(Action.ENTER); check("play")
            r.back(); check("pause")
        }
    }

    @Test
    fun narrowWindowsKeepSpotsInsideAndSeparate() {
        val widths = listOf(280f, 320f, 340f, 396f, 440f, 480f, 500f, 560f, 595f, 596f, 600f, 640f, 720f, 960f)
        val insets = listOf(
            floatArrayOf(0f, 0f, 0f, 0f),
            floatArrayOf(24f, 0f, 24f, 0f),
            floatArrayOf(48f, 0f, 0f, 16f),
            floatArrayOf(0f, 0f, 48f, 16f),
        )
        val r = Rig()
        for (w in widths) for (ins in insets) {
            r.game.resize(w, ins[0], ins[1], ins[2], ins[3])
            val l = r.s.layout
            if (l.right - l.left < 200f) continue
            for (practice in listOf(false, true)) {
                r.s.save.practice = practice
                for (screen in listOf(Screen.TITLE, Screen.SELECT, Screen.SETTINGS, Screen.PAUSE, Screen.RESULT)) {
                    for (confirm in if (screen == Screen.SETTINGS) listOf(false, true) else listOf(false)) {
                        for (outcome in if (screen == Screen.RESULT) listOf(Outcome.SECURED, Outcome.ENDLESS) else listOf(Outcome.SECURED)) {
                            r.s.screen = screen
                            r.s.confirmReset = confirm
                            r.s.outcome = outcome
                            r.s.selected = if (outcome == Outcome.ENDLESS) Signals.ENDLESS else 2
                            l.arrange(r.s)
                            val name = "w=$w l=${l.left} screen=$screen confirm=$confirm practice=$practice outcome=$outcome"
                            val spots = l.spots
                            for (a in spots) {
                                assertTrue("$name ${a.action} positive size", a.w > 0f && a.h > 0f)
                                assertTrue("$name ${a.action} inside content", a.x >= l.left - 0.01f && a.right <= l.right + 0.01f &&
                                    a.y >= l.top - 0.01f && a.bottom <= l.bottom - 0.01f)
                                for (b in spots) if (a !== b) {
                                    val apart = a.right + a.slop <= b.x - b.slop || b.right + b.slop <= a.x - a.slop ||
                                        a.bottom + a.slop <= b.y - b.slop || b.bottom + b.slop <= a.y - a.slop
                                    assertTrue("$name touch areas ${a.action} and ${b.action} overlap", apart)
                                }
                                for (fx in floatArrayOf(0.2f, 0.5f, 0.8f)) for (fy in floatArrayOf(0.25f, 0.5f, 0.75f)) {
                                    val hit = l.hit(a.x + a.w * fx, a.y + a.h * fy)
                                    assertTrue("$name tap on ${a.action} hits $hit", hit != null && hit.action == a.action && hit.index == a.index)
                                }
                                if (a.slider) {
                                    var prev = -1f
                                    for (i in 0..10) {
                                        val f = Layout.fraction(a, a.x + a.w * i / 10f)
                                        assertTrue("$name slider fraction $f", f >= prev && f in 0f..1f)
                                        prev = f
                                    }
                                    assertEquals(0f, Layout.fraction(a, a.x), 0f)
                                    assertEquals(1f, Layout.fraction(a, a.right), 0f)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun narrowWindowsAcceptTapsAndRightwardSliderDrags() {
        for (w in listOf(320f, 340f, 396f, 480f, 560f)) {
            val r = Rig(w)
            r.tap(Action.SETTINGS)
            assertEquals(Screen.SETTINGS, r.s.screen)

            val before = r.save.offsetMs
            r.tap(Action.OFFSET_UP)
            assertEquals(before + 5, r.save.offsetMs)
            r.tap(Action.OFFSET_UP)
            assertEquals(before + 10, r.save.offsetMs)
            r.tap(Action.OFFSET_DOWN)
            assertEquals(before + 5, r.save.offsetMs)

            val offset = r.s.layout.find(Action.OFFSET)!!
            assertTrue("offset track width ${offset.w}", offset.w >= 20f)
            r.save.offsetMs = 0
            val x0 = offset.x + offset.w * 0.2f
            val x1 = offset.x + offset.w * 0.8f
            r.game.input.push(Input.DOWN, x0, offset.cy)
            r.frame()
            r.game.input.push(Input.MOVE, x1, offset.cy)
            r.game.input.push(Input.UP, x1, offset.cy)
            r.frame()
            assertTrue("dragging right raised sync offset at $w", r.save.offsetMs > 40)

            val music = r.s.layout.find(Action.MUSIC)!!
            r.game.input.push(Input.DOWN, music.x, music.cy)
            r.game.input.push(Input.MOVE, music.right, music.cy)
            r.game.input.push(Input.UP, music.right, music.cy)
            r.frame()
            assertEquals(1f, r.save.musicVolume, 0.001f)

            r.tap(Action.RESET)
            assertTrue(r.s.confirmReset)
            r.tap(Action.RESET_NO)
            assertFalse(r.s.confirmReset)
            r.back()
            assertEquals(Screen.TITLE, r.s.screen)

            r.tap(Action.PLAY)
            assertEquals(Screen.SELECT, r.s.screen)
            r.tap(Action.PRACTICE)
            assertTrue(r.save.practice)
            r.tap(Action.SETTINGS)
            assertEquals(Screen.SETTINGS, r.s.screen)
            r.back()
            assertEquals(Screen.SELECT, r.s.screen)
        }
    }

    @Test
    fun jumpsOnThePickupAreCountedAndOffBeatJumpsAreNot() {
        val r = Rig()
        enter(r, 0)
        r.playUntil { r.s.screen == Screen.RESULT }
        assertTrue(r.s.jumps > 20)
        assertEquals("the pickup bot is always on the pulse", r.s.jumps, r.s.onPulse)

        // A tap on the open runway, far from any pad, is a jump but not on the pulse.
        val late = Rig()
        enter(late, 0)
        while (late.s.phase != Phase.RUNNING || late.s.sim.x < 150) late.frame()
        late.touch()
        late.run(0.2)
        assertEquals(1, late.s.jumps)
        assertEquals(0, late.s.onPulse)
        assertEquals(0f, late.s.pulseFlash, 0f)
    }
}
