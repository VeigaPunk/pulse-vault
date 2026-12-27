package com.ds4cc.pulsevault

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Walks the real activity through its lifecycle on the oldest, middle and newest supported APIs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24, 26, 28, 30, 31, 35])
class LifecycleTest {
    @Test
    fun startsPausesResumesAndStops() {
        val c = Robolectric.buildActivity(MainActivity::class.java).setup()
        val a = c.get()
        assertNotNull(a.window.decorView)
        a.onWindowFocusChanged(true)
        a.onKeyDown(KeyEvent.KEYCODE_SPACE, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SPACE))
        a.onKeyUp(KeyEvent.KEYCODE_SPACE, KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SPACE))
        c.pause().stop()
        c.restart().start().resume()
        c.pause().stop().destroy()
        assertEquals(true, a.isDestroyed)
    }
}
