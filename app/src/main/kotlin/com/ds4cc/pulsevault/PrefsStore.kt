package com.ds4cc.pulsevault

import android.content.Context
import com.ds4cc.pulsevault.core.KeyValueStore

class PrefsStore(context: Context) : KeyValueStore {
    private val prefs = context.getSharedPreferences("pulse-vault", Context.MODE_PRIVATE)
    private var editor = prefs.edit()

    override fun getInt(key: String, default: Int): Int = try {
        prefs.getInt(key, default)
    } catch (_: ClassCastException) {
        default
    }

    override fun putInt(key: String, value: Int) {
        editor.putInt(key, value)
    }

    override fun flush() = editor.apply()
}
