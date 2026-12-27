package com.ds4cc.pulsevault.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build

/** Asks other players to pause while the game is in front, and reports when focus is taken away. */
class AudioFocus(context: Context, private val onLost: () -> Unit) {
    private val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val listener = AudioManager.OnAudioFocusChangeListener { change ->
        // The system ducks us by itself where that is enough; anything stronger pauses the run.
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) onLost()
    }
    private var request: AudioFocusRequest? = null

    fun gain() {
        if (Build.VERSION.SDK_INT >= 26) {
            val r = request ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setOnAudioFocusChangeListener(listener)
                .build().also { request = it }
            manager.requestAudioFocus(r)
        } else {
            @Suppress("DEPRECATION")
            manager.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
    }

    fun drop() {
        if (Build.VERSION.SDK_INT >= 26) request?.let { manager.abandonAudioFocusRequest(it) } else {
            @Suppress("DEPRECATION")
            manager.abandonAudioFocus(listener)
        }
    }
}
