package com.ds4cc.pulsevault

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log
import android.view.Choreographer
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.ds4cc.pulsevault.core.World
import com.ds4cc.pulsevault.game.GameController
import com.ds4cc.pulsevault.game.Input
import com.ds4cc.pulsevault.render.GameRenderer

/**
 * Owns the drawing surface and the render thread. The thread lives exactly as long as the
 * surface; game state and renderer are only ever touched from it, and thread start/join order
 * their hand-over from one surface to the next.
 */
@SuppressLint("ViewConstructor")
class GameView(context: Context, private val game: GameController) : SurfaceView(context), SurfaceHolder.Callback {
    private val renderer = GameRenderer()
    private var loop: RenderLoop? = null

    // Surface geometry in pixels, written by the UI thread.
    private val geometry = Object()
    private var pixelW = 0
    private var pixelH = 0
    private var insetL = 0
    private var insetT = 0
    private var insetR = 0
    private var insetB = 0
    private var geometryChanged = false

    init {
        holder.addCallback(this)
        isFocusable = true
        isFocusableInTouchMode = true
        contentDescription = context.getString(R.string.app_name)
    }

    fun setSafeInsets(l: Int, t: Int, r: Int, b: Int) = synchronized(geometry) {
        insetL = l; insetT = t; insetR = r; insetB = b
        geometryChanged = true
    }

    override fun surfaceCreated(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        synchronized(geometry) {
            pixelW = width
            pixelH = height
            geometryChanged = true
        }
        if (loop == null && width > 0 && height > 0) loop = RenderLoop(holder).also { it.launch() }
    }

    /** Must not return while anything can still draw to the surface. */
    override fun surfaceDestroyed(holder: SurfaceHolder) = stopLoop()

    fun stopLoop() {
        loop?.finish()
        loop = null
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val h = height
        if (h == 0) return true
        val k = (World.HEIGHT / h).toFloat()
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN ->
                game.input.push(Input.DOWN, e.getX(i) * k, e.getY(i) * k, e.getPointerId(i))
            MotionEvent.ACTION_MOVE -> for (p in 0 until e.pointerCount) {
                game.input.push(Input.MOVE, e.getX(p) * k, e.getY(p) * k, e.getPointerId(p))
            }
            MotionEvent.ACTION_POINTER_UP ->
                game.input.push(Input.POINTER_UP, e.getX(i) * k, e.getY(i) * k, e.getPointerId(i))
            // ACTION_UP is only sent for the last finger still down.
            MotionEvent.ACTION_UP -> game.input.push(Input.UP, e.getX(i) * k, e.getY(i) * k, e.getPointerId(i))
            MotionEvent.ACTION_CANCEL -> game.input.push(Input.CANCEL)
        }
        return true
    }

    private inner class RenderLoop(private val holder: SurfaceHolder) : Choreographer.FrameCallback {
        private val thread = HandlerThread("pulse-render", Process.THREAD_PRIORITY_DISPLAY)
        @Volatile private var alive = true
        private lateinit var choreographer: Choreographer
        private var hardware = Build.VERSION.SDK_INT >= 26

        fun launch() {
            thread.start()
            Handler(thread.looper).post {
                choreographer = Choreographer.getInstance()
                choreographer.postFrameCallback(this)
            }
        }

        fun finish() {
            alive = false
            thread.quitSafely()
            try {
                thread.join()
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }

        override fun doFrame(frameTimeNanos: Long) {
            if (!alive) return
            choreographer.postFrameCallback(this)
            applyGeometry()
            game.frame(frameTimeNanos)
            draw()
        }

        private fun applyGeometry() {
            synchronized(geometry) {
                if (!geometryChanged) return
                geometryChanged = false
                val k = (World.HEIGHT / pixelH).toFloat()
                game.resize(pixelW * k, insetL * k, insetT * k, insetR * k, insetB * k)
            }
        }

        private fun draw() {
            val surface: Surface = holder.surface
            if (!surface.isValid) return
            val canvas: Canvas = lock() ?: return
            try {
                renderer.draw(canvas, game.state)
            } finally {
                try {
                    holder.unlockCanvasAndPost(canvas)
                } catch (e: IllegalStateException) {
                    Log.w("PulseVault", "Frame dropped", e)
                } catch (e: IllegalArgumentException) {
                    Log.w("PulseVault", "Frame dropped", e)
                }
            }
        }

        private fun lock(): Canvas? {
            if (hardware && Build.VERSION.SDK_INT >= 26) {
                try {
                    return holder.lockHardwareCanvas()
                } catch (e: RuntimeException) {
                    Log.w("PulseVault", "Hardware canvas unavailable, using software", e)
                    hardware = false
                }
            }
            return try {
                holder.lockCanvas()
            } catch (e: RuntimeException) {
                null
            }
        }
    }
}
