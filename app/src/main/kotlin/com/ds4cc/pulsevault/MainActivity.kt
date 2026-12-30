package com.ds4cc.pulsevault

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import com.ds4cc.pulsevault.audio.AudioEngine
import com.ds4cc.pulsevault.audio.AudioFocus
import com.ds4cc.pulsevault.core.SaveData
import com.ds4cc.pulsevault.game.Buzz
import com.ds4cc.pulsevault.game.GameController
import com.ds4cc.pulsevault.game.HostPort
import com.ds4cc.pulsevault.game.Input

class MainActivity : Activity(), HostPort {
    private lateinit var audio: AudioEngine
    private lateinit var save: SaveData
    private lateinit var haptics: Haptics
    private lateinit var focus: AudioFocus
    private lateinit var game: GameController
    private lateinit var view: GameView
    private var noisyRegistered = false

    /** About two refresh periods pass between a frame's vsync and its light. Read by the render thread. */
    @Volatile override var displayLag = 2.0 / 60
        private set

    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) game.input.push(Input.AUTO_PAUSE)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        haptics = Haptics(this)
        focus = AudioFocus(this) { game.input.push(Input.AUTO_PAUSE) }
        save = SaveData(PrefsStore(this)).apply { load() }
        audio = AudioEngine()
        game = GameController(save, audio, this)
        view = GameView(this, game)
        setContentView(view)
        prepareWindow()
        view.setOnApplyWindowInsetsListener { _, insets ->
            applyInsets(insets)
            insets
        }
        view.requestFocus()
    }

    private fun prepareWindow() {
        val a = window.attributes
        if (Build.VERSION.SDK_INT >= 28) {
            a.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        // Ask for the fastest refresh rate available at the current resolution.
        @Suppress("DEPRECATION")
        val display = windowManager.defaultDisplay
        if (display != null) {
            val current = display.mode
            val best = display.supportedModes
                .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
                .maxByOrNull { it.refreshRate } ?: current
            a.preferredDisplayModeId = best.modeId
            displayLag = 2.0 / best.refreshRate.coerceIn(30f, 240f)
        }
        window.attributes = a
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        if (Build.VERSION.SDK_INT < 35) {
            @Suppress("DEPRECATION")
            window.statusBarColor = Color.TRANSPARENT
            @Suppress("DEPRECATION")
            window.navigationBarColor = Color.TRANSPARENT
        }
    }

    private fun hideBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let {
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                it.hide(WindowInsets.Type.systemBars())
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }

    private fun applyInsets(insets: WindowInsets) {
        if (Build.VERSION.SDK_INT >= 30) {
            val i = insets.getInsets(WindowInsets.Type.displayCutout())
            view.setSafeInsets(i.left, i.top, i.right, i.bottom)
        } else if (Build.VERSION.SDK_INT >= 28) {
            val c = insets.displayCutout
            view.setSafeInsets(c?.safeInsetLeft ?: 0, c?.safeInsetTop ?: 0, c?.safeInsetRight ?: 0, c?.safeInsetBottom ?: 0)
        }
    }

    override fun onResume() {
        super.onResume()
        hideBars()
        // With the music muted there is no reason to stop what the player is listening to.
        if (save.musicVolume > 0f) focus.gain()
        audio.resume()
        game.resume()
        if (!noisyRegistered) {
            // System broadcast; a plain registration is allowed for these on every API level.
            registerReceiver(noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
            noisyRegistered = true
        }
    }

    override fun onPause() {
        game.input.push(Input.AUTO_PAUSE)
        if (noisyRegistered) {
            unregisterReceiver(noisy)
            noisyRegistered = false
        }
        audio.suspend()
        focus.drop()
        super.onPause()
    }

    override fun onDestroy() {
        view.stopLoop()
        audio.shutdown()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars() else game.input.push(Input.AUTO_PAUSE)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = game.input.push(Input.BACK)

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val dir = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> Input.DIR_UP
            KeyEvent.KEYCODE_DPAD_DOWN -> Input.DIR_DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> Input.DIR_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> Input.DIR_RIGHT
            else -> null
        }
        if (dir != null) {
            if (event.repeatCount == 0) game.input.push(dir)
            return true
        }
        if (isJump(keyCode)) {
            if (event.repeatCount == 0) game.input.push(Input.KEY_DOWN)
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_ESCAPE || keyCode == KeyEvent.KEYCODE_BUTTON_START) {
            if (event.repeatCount == 0) game.input.push(Input.BACK)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (isJump(keyCode)) {
            game.input.push(Input.KEY_UP)
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun isJump(k: Int) = k == KeyEvent.KEYCODE_SPACE || k == KeyEvent.KEYCODE_ENTER ||
        k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_BUTTON_A

    // ---- HostPort: called on the render thread --------------------------------------------

    override fun buzz(kind: Buzz) {
        if (save.haptics) haptics.buzz(kind)
    }

    override fun keepScreenOn(on: Boolean) {
        runOnUiThread { if (on) window.addFlags(KEEP_ON) else window.clearFlags(KEEP_ON) }
    }

    override fun exit() = runOnUiThread { finish() }

    private companion object {
        const val KEEP_ON = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
    }
}
