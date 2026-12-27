package com.ds4cc.pulsevault

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.ds4cc.pulsevault.game.Buzz

class Haptics(context: Context) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
    private val present = vibrator?.hasVibrator() == true

    fun buzz(kind: Buzz) {
        val v = vibrator ?: return
        if (!present) return
        try {
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(effect(kind)) else {
                @Suppress("DEPRECATION")
                v.vibrate(if (kind == Buzz.DEATH) 45L else if (kind == Buzz.CLEAR) 90L else 12L)
            }
        } catch (_: RuntimeException) {
            // Some vendors throw for unsupported effects; feedback is optional.
        }
    }

    @android.annotation.TargetApi(26)
    private fun effect(kind: Buzz): VibrationEffect = when (kind) {
        Buzz.TICK -> if (Build.VERSION.SDK_INT >= 29) VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
        else VibrationEffect.createOneShot(10, 70)
        Buzz.FLAG -> VibrationEffect.createOneShot(18, 110)
        Buzz.DEATH -> VibrationEffect.createWaveform(longArrayOf(0, 38, 30, 22), intArrayOf(0, 230, 0, 90), -1)
        Buzz.CLEAR -> VibrationEffect.createWaveform(longArrayOf(0, 25, 100, 25, 100, 80), intArrayOf(0, 120, 0, 160, 0, 220), -1)
    }
}
