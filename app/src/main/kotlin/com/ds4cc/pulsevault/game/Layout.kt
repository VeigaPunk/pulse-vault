package com.ds4cc.pulsevault.game

import com.ds4cc.pulsevault.core.Signals

enum class Action {
    PLAY, SETTINGS, BACK, SELECT, PRACTICE, ENTER, PAUSE, RESUME, RESTART, QUIT,
    NEXT, RETRY, SIGNALS, MUSIC, SFX, OFFSET, OFFSET_DOWN, OFFSET_UP, HAPTICS, RESET, RESET_YES, RESET_NO
}

/** A touchable rectangle in logical units. [slop] grows the hit area beyond what is drawn. */
class Spot(val action: Action, val index: Int, val x: Float, val y: Float, val w: Float, val h: Float, val slop: Float = 6f) {
    val cx: Float get() = x + w / 2
    val cy: Float get() = y + h / 2
    val right: Float get() = x + w
    val bottom: Float get() = y + h
    val slider: Boolean get() = action == Action.MUSIC || action == Action.SFX || action == Action.OFFSET
    fun contains(px: Float, py: Float) = px >= x - slop && px <= right + slop && py >= y - slop && py <= bottom + slop
}

/**
 * Positions of everything interactive, shared by hit testing and drawing so they cannot drift
 * apart. Height is always 540 units, which on phones is about 360 to 410 dp, so 72 units is the
 * 48 dp minimum touch height (visible size plus slop).
 */
class Layout {
    var width = 960f; private set
    /** Content edges after safe insets and margin. */
    var left = 28f; private set
    var right = 932f; private set
    var top = 0f; private set
    var bottom = 540f; private set
    var spots: List<Spot> = emptyList(); private set

    private var insetL = 0f
    private var insetT = 0f
    private var insetR = 0f
    private var insetB = 0f

    fun resize(w: Float, l: Float, t: Float, r: Float, b: Float) {
        width = w
        insetL = l; insetT = t; insetR = r; insetB = b
        left = l + MARGIN
        right = w - r - MARGIN
        top = t
        bottom = 540f - b
    }

    fun find(a: Action, index: Int = 0): Spot? {
        for (i in spots.indices) if (spots[i].action == a && spots[i].index == index) return spots[i]
        return null
    }

    fun hit(x: Float, y: Float): Spot? {
        for (i in spots.indices) if (spots[i].contains(x, y)) return spots[i]
        return null
    }

    fun arrange(s: GameState) {
        spots = when (s.screen) {
            Screen.TITLE -> title()
            Screen.SELECT -> select()
            Screen.SETTINGS -> if (s.confirmReset) confirm() else settings()
            Screen.PLAY -> listOf(Spot(Action.PAUSE, 0, right - 56, top + 14, 56f, 56f, 22f))
            Screen.PAUSE -> row(listOf(Action.RESUME, Action.RESTART, Action.SETTINGS, Action.QUIT), 372f, 1.35f)
            Screen.RESULT -> row(
                if (s.hasNext) listOf(Action.NEXT, Action.RETRY, Action.SIGNALS) else listOf(Action.RETRY, Action.SIGNALS),
                430f, 1.3f, left, minOf(right, left + 640f),
            )
        }
    }

    private fun title() = listOf(
        Spot(Action.PLAY, 0, left + 4, 394f, 268f, 66f),
        Spot(Action.SETTINGS, 0, left + 290, 394f, 168f, 66f),
    )

    private fun select(): List<Spot> {
        val out = ArrayList<Spot>()
        out += Spot(Action.BACK, 0, left, top + 18, 60f, 60f, 8f)
        out += Spot(Action.SETTINGS, 0, right - 60, top + 18, 60f, 60f, 6f)
        out += Spot(Action.PRACTICE, 0, right - 60 - 14 - 206, top + 18, 206f, 60f, 6f)
        val gap = 14f
        val y0 = top + 94
        val footer = 78f
        val h = (bottom - 16 - footer - gap - y0 - gap) / 2
        val w = (right - left - 2 * gap) / 3
        for (i in 0..Signals.ENDLESS) {
            out += Spot(Action.SELECT, i, left + (i % 3) * (w + gap), y0 + (i / 3) * (h + gap), w, h, 3f)
        }
        out += Spot(Action.ENTER, 0, right - 230, bottom - 16 - 68, 230f, 64f, 6f)
        return out
    }

    private fun settings(): List<Spot> {
        val out = ArrayList<Spot>()
        out += Spot(Action.BACK, 0, left, top + 18, 60f, 60f, 8f)
        val gap = 36f
        val col = (right - left - gap) / 2
        out += Spot(Action.MUSIC, 0, left + 14, 150f, col - 28, 44f, 14f)
        out += Spot(Action.SFX, 0, left + 14, 248f, col - 28, 44f, 14f)
        out += Spot(Action.HAPTICS, 0, left, 316f, col, 72f, 2f)
        out += Spot(Action.RESET, 0, left, bottom - 16 - 72, minOf(col, 270f), 60f, 6f)
        val x2 = left + col + gap
        out += Spot(Action.OFFSET_DOWN, 0, x2 + 16, 252f, 64f, 60f, 6f)
        out += Spot(Action.OFFSET_UP, 0, right - 16 - 64, 252f, 64f, 60f, 6f)
        out += Spot(Action.OFFSET, 0, x2 + 100, 260f, col - 200, 44f, 14f)
        return out
    }

    private fun confirm(): List<Spot> {
        val c = width / 2
        return listOf(
            Spot(Action.RESET_NO, 0, c - 250, 318f, 240f, 66f),
            Spot(Action.RESET_YES, 0, c + 10, 318f, 240f, 66f),
        )
    }

    /** A row of buttons; the first is the primary one and is [lead] times as wide. */
    private fun row(actions: List<Action>, y: Float, lead: Float, x0: Float = left, x1: Float = right): List<Spot> {
        val gap = 14f
        val total = minOf(x1 - x0, 820f)
        val start = if (x0 == left && x1 == right) (width - total) / 2 else x0
        val unit = (total - gap * (actions.size - 1)) / (actions.size - 1 + lead)
        var x = start
        return actions.mapIndexed { i, a ->
            val w = if (i == 0) unit * lead else unit
            Spot(a, 0, x, y, w, 66f).also { x += w + gap }
        }
    }

    companion object {
        const val MARGIN = 28f
        /** Maps a touch x to 0..1 on a slider. */
        fun fraction(s: Spot, px: Float) = ((px - s.x) / s.w).coerceIn(0f, 1f)
    }
}
