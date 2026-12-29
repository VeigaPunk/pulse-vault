import android.content.Context
import android.graphics.Canvas
import android.view.KeyEvent
import com.ds4cc.pulsevault.Haptics
import com.ds4cc.pulsevault.PrefsStore
import com.ds4cc.pulsevault.audio.MusicPort
import com.ds4cc.pulsevault.audio.composeInWorker
import com.ds4cc.pulsevault.core.SaveData
import com.ds4cc.pulsevault.core.World
import com.ds4cc.pulsevault.game.Buzz
import com.ds4cc.pulsevault.game.GameController
import com.ds4cc.pulsevault.game.HostPort
import com.ds4cc.pulsevault.game.Input
import com.ds4cc.pulsevault.render.GameRenderer
import web.WebGame
import web.play

/** The iPhone's GameView.kt and MainActivity.kt. */
private class PulseVault : WebGame, HostPort {
    private val save = SaveData(PrefsStore(Context())).apply { load() }
    private val haptics = Haptics(Context())
    private val game = GameController(save, MusicPort(), this)
    private val renderer = GameRenderer()
    /** Device pixels to stage units. */
    private var k = 1f

    /** About two refresh periods pass between a frame's timestamp and its light. */
    override val displayLag = 2.0 / 60

    override fun resize(width: Int, height: Int, left: Int, top: Int, right: Int, bottom: Int) {
        k = (World.HEIGHT / height).toFloat()
        game.resize(width * k, left * k, top * k, right * k, bottom * k)
    }

    override fun frame(canvas: Canvas, nanos: Long) {
        game.frame(nanos)
        renderer.draw(canvas, game.state)
    }

    private val fingers = HashSet<Int>()

    override fun down(id: Int, x: Float, y: Float) {
        fingers.add(id)
        game.input.push(Input.DOWN, x * k, y * k)
    }
    override fun move(id: Int, x: Float, y: Float) { if (id == fingers.firstOrNull()) game.input.push(Input.MOVE, x * k, y * k) }
    override fun up(id: Int, x: Float, y: Float) {
        fingers.remove(id)
        // The input stays held until the last finger leaves.
        if (fingers.isEmpty()) game.input.push(Input.UP, x * k, y * k)
    }
    override fun cancel() {
        fingers.clear()
        game.input.push(Input.CANCEL)
    }

    override fun key(code: Int, pressed: Boolean, repeat: Boolean): Boolean {
        when (code) {
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_BUTTON_A ->
                if (!repeat) game.input.push(if (pressed) Input.KEY_DOWN else Input.KEY_UP)
            KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_START -> if (pressed && !repeat) game.input.push(Input.BACK)
            else -> return false
        }
        return true
    }

    override fun axes(x: Float, y: Float, hatX: Float, hatY: Float) = Unit
    override fun pause() = game.input.push(Input.AUTO_PAUSE)
    override fun resume() = Unit

    override fun buzz(kind: Buzz) { if (save.haptics) haptics.buzz(kind) }
    override fun keepScreenOn(on: Boolean) = web.keepScreenOn(on)
    /** iOS apps are left with the home gesture. */
    override fun exit() = Unit
}

fun main() {
    if (js("typeof document") == "undefined") composeInWorker() else play { PulseVault() }
}
