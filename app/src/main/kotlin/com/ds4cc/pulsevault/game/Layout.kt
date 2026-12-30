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

    private fun title(): List<Spot> {
        val span = (right - left).coerceAtLeast(0f)
        val x = left + minOf(4f, span / 10f)
        val avail = minOf(454f, (right - x).coerceAtLeast(0f))
        val gap = minOf(18f, avail * 0.1f)
        val w1 = if (avail >= 454f) 268f else (avail - gap).coerceAtLeast(0f) * (268f / 436f)
        val w2 = (avail - gap - w1).coerceAtLeast(0f)
        return listOf(
            Spot(Action.PLAY, 0, x, 394f, w1, 66f),
            Spot(Action.SETTINGS, 0, x + w1 + gap, 394f, w2, 66f),
        )
    }

    private fun select(): List<Spot> {
        val out = ArrayList<Spot>()
        val span = (right - left).coerceAtLeast(0f)
        val icon = minOf(60f, span / 2f)
        out += Spot(Action.BACK, 0, left, top + 18, icon, 60f, 8f)
        out += Spot(Action.SETTINGS, 0, right - icon, top + 18, icon, 60f, 6f)
        if (span >= 360f) {
            out += Spot(Action.PRACTICE, 0, right - icon - 14 - 206, top + 18, 206f, 60f, 6f)
        } else {
            val middle = (span - 2f * icon).coerceAtLeast(0f)
            val gap = minOf(16f, middle / 4f)
            val w = minOf(206f, (middle - 2f * gap).coerceAtLeast(0f))
            out += Spot(Action.PRACTICE, 0, left + icon + (middle - w) / 2f, top + 18, w, 60f, 6f)
        }
        val gap = minOf(14f, span / 8f)
        val y0 = top + 94
        val footer = 78f
        val h = (bottom - 16 - footer - gap - y0 - gap) / 2
        val w = ((span - 2 * gap) / 3).coerceAtLeast(0f)
        for (i in 0..Signals.ENDLESS) {
            out += Spot(Action.SELECT, i, left + (i % 3) * (w + gap), y0 + (i / 3) * (h + gap), w, h, 3f)
        }
        val enterW = minOf(230f, span)
        out += Spot(Action.ENTER, 0, right - enterW, bottom - 16 - 68, enterW, 64f, 6f)
        return out
    }

    private fun settings(): List<Spot> {
        val out = ArrayList<Spot>()
        out += Spot(Action.BACK, 0, left, top + 18, 60f, 60f, 8f)
        val span = right - left
        val gap = 36f
        val col = (span - gap) / 2
        if (span < SETTINGS_COMPACT_SPAN) {
            val pad = minOf(12f, (span / 8f).coerceAtLeast(0f))
            val x = left + pad
            val w = (span - 2f * pad).coerceAtLeast(0f)
            val musicCenter = top + 136f
            val room = (bottom - 16f - 72f - 46f - (musicCenter + 238f)).coerceAtLeast(0f)
            val sfxCenter = musicCenter + 74f + room * 0.35f
            val hapCenter = sfxCenter + 76f + room * 0.35f
            val offsetCenter = hapCenter + 88f + room * 0.3f
            out += Spot(Action.MUSIC, 0, x, musicCenter - 22f, w, 44f, 14f)
            out += Spot(Action.SFX, 0, x, sfxCenter - 22f, w, 44f, 14f)
            out += Spot(Action.HAPTICS, 0, left, hapCenter - 30f, span.coerceAtLeast(0f), 60f, 2f)
            val trackRoom = (w - 128f).coerceAtLeast(0f)
            val stepGap = minOf(24f, (trackRoom / 4f).coerceAtLeast(22f))
            val sliderW = (trackRoom - 2f * stepGap).coerceAtLeast(0f)
            val downY = offsetCenter - 30f
            out += Spot(Action.OFFSET_DOWN, 0, x, downY, 64f, 60f, 6f)
            out += Spot(Action.OFFSET_UP, 0, x + w - 64f, downY, 64f, 60f, 6f)
            out += Spot(Action.OFFSET, 0, x + 64f + stepGap, offsetCenter - 22f, sliderW, 44f, 14f)
            out += Spot(Action.RESET, 0, left, bottom - 16f - 72f, minOf(span, 360f).coerceAtLeast(0f), 60f, 6f)
            return out
        }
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
        val span = minOf(500f, (right - left).coerceAtLeast(0f))
        val gap = minOf(20f, span * 0.1f)
        val w = (span - gap).coerceAtLeast(0f) / 2f
        val x = (width / 2f - span / 2f).coerceIn(left, maxOf(left, right - span))
        return listOf(
            Spot(Action.RESET_NO, 0, x, 318f, w, 66f),
            Spot(Action.RESET_YES, 0, x + w + gap, 318f, w, 66f),
        )
    }

    /** A row of buttons; the first is the primary one and is [lead] times as wide. */
    private fun row(actions: List<Action>, y: Float, lead: Float, x0: Float = left, x1: Float = right): List<Spot> {
        val gap = 14f
        val total = minOf(x1 - x0, 820f).coerceAtLeast(0f)
        val start = (if (x0 == left && x1 == right) (width - total) / 2f else x0).coerceIn(x0, maxOf(x0, x1 - total))
        val need = 60f * (actions.size - 1 + lead) + gap * (actions.size - 1)
        if (total >= need || actions.size <= 1) {
            val unit = (total - gap * (actions.size - 1)) / (actions.size - 1 + lead)
            var x = start
            return actions.mapIndexed { i, a ->
                val w = if (i == 0) unit * lead else unit
                Spot(a, 0, x, y, w, 66f).also { x += w + gap }
            }
        }
        // Narrow windows wrap into two columns rather than shrinking buttons below a touch target.
        val rows = (actions.size + 1) / 2
        val h = 66f
        val blockH = rows * h + (rows - 1) * gap
        val firstY = (y + (h - blockH) / 2f).coerceIn(top + 12f, maxOf(top + 12f, bottom - 12f - blockH))
        val unit = ((total - gap) / 2f).coerceAtLeast(0f)
        return actions.mapIndexed { i, a ->
            Spot(a, 0, start + (i % 2) * (unit + gap), firstY + (i / 2) * (h + gap), unit, h)
        }
    }

    companion object {
        const val MARGIN = 28f
        /** Below this span settings() stacks all rows across the full width. */
        const val SETTINGS_COMPACT_SPAN = 596f
        /** Maps a touch x to 0..1 on a slider. */
        fun fraction(s: Spot, px: Float) = if (s.w <= 0f) 0f else ((px - s.x) / s.w).coerceIn(0f, 1f)
    }
}
