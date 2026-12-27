package com.ds4cc.pulsevault.game

enum class Input { DOWN, MOVE, UP, CANCEL, KEY_DOWN, KEY_UP, BACK, AUTO_PAUSE }

/** Hands input from the UI thread to the game thread without allocating. */
class InputQueue {
    private val kinds = arrayOfNulls<Input>(CAPACITY)
    private val xs = FloatArray(CAPACITY)
    private val ys = FloatArray(CAPACITY)
    private var head = 0
    private var size = 0

    var x = 0f; private set
    var y = 0f; private set

    @Synchronized
    fun push(kind: Input, x: Float = 0f, y: Float = 0f) {
        if (size == CAPACITY) {
            // Only moves are expendable; if the game stalled this long, drop the oldest event.
            if (kind == Input.MOVE) return
            head = (head + 1) % CAPACITY
            size--
        }
        val i = (head + size) % CAPACITY
        kinds[i] = kind
        xs[i] = x
        ys[i] = y
        size++
    }

    /** Next event or null; its position is left in [x] and [y]. */
    @Synchronized
    fun poll(): Input? {
        if (size == 0) return null
        val k = kinds[head]
        x = xs[head]
        y = ys[head]
        head = (head + 1) % CAPACITY
        size--
        return k
    }

    private companion object {
        const val CAPACITY = 128
    }
}
