package com.ds4cc.pulsevault.render

import android.graphics.Canvas
import com.ds4cc.pulsevault.core.World
import com.ds4cc.pulsevault.game.GameState
import com.ds4cc.pulsevault.game.Screen

/** Entry point for drawing one frame of [GameState] onto a canvas of any size. */
class GameRenderer {
    private val pen = Pen()
    private val world = WorldPainter(pen)
    private val screens = ScreenPainter(pen, world)

    fun draw(c: Canvas, s: GameState) {
        val scale = c.height / World.HEIGHT.toFloat()
        val w = c.width / scale
        c.save()
        c.scale(scale, scale)
        when (s.screen) {
            Screen.TITLE -> screens.title(c, s, w)
            Screen.SELECT -> screens.select(c, s, w)
            Screen.SETTINGS -> screens.settings(c, s, w)
            Screen.RESULT -> screens.result(c, s, w)
            Screen.PLAY -> {
                world.draw(c, s, w)
                screens.hud(c, s, w)
            }
            Screen.PAUSE -> {
                world.draw(c, s, w)
                screens.pause(c, s, w)
            }
        }
        // Every screen opens with a short lift from dark.
        val veil = 1f - s.screenTime * 7f
        if (veil > 0 && s.screen != Screen.PAUSE) {
            pen.rect(c, 0f, 0f, w, 540f, Palette.NIGHT.fade(veil * 0.8f))
        }
        c.restore()
    }
}
