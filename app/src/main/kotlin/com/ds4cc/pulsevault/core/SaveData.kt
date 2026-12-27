package com.ds4cc.pulsevault.core

/** Minimal storage port so the save model stays free of Android types. */
interface KeyValueStore {
    fun getInt(key: String, default: Int): Int
    fun putInt(key: String, value: Int)
    /** Makes pending writes durable without blocking the caller. */
    fun flush()
}

/** Progress and settings. Every value is range-checked on load, so a damaged save cannot break the game. */
class SaveData(private val store: KeyValueStore) {
    /** Best normal-mode progress per signal, 0..1000. */
    val best = IntArray(Signals.COUNT)
    val practiceBest = IntArray(Signals.COUNT)
    val secured = BooleanArray(Signals.COUNT)
    val flawless = BooleanArray(Signals.COUNT)
    val attempts = IntArray(Signals.COUNT + 1)
    var endlessBest = 0

    var musicVolume = 0.8f
    var sfxVolume = 0.7f
    var haptics = true
    var offsetMs = 0
    var practice = false
    var selected = 0
    var hintSeen = false

    fun load() {
        for (i in 0 until Signals.COUNT) {
            best[i] = store.getInt("best$i", 0).coerceIn(0, 1000)
            practiceBest[i] = store.getInt("practiceBest$i", 0).coerceIn(0, 1000)
            secured[i] = store.getInt("secured$i", 0) == 1
            flawless[i] = secured[i] && store.getInt("flawless$i", 0) == 1
        }
        for (i in attempts.indices) attempts[i] = store.getInt("attempts$i", 0).coerceIn(0, 1_000_000_000)
        endlessBest = store.getInt("endlessBest", 0).coerceAtLeast(0)
        musicVolume = store.getInt("music", 80).coerceIn(0, 100) / 100f
        sfxVolume = store.getInt("sfx", 70).coerceIn(0, 100) / 100f
        haptics = store.getInt("haptics", 1) == 1
        offsetMs = store.getInt("offset", 0).coerceIn(OFFSET_MIN, OFFSET_MAX)
        practice = store.getInt("practice", 0) == 1
        selected = store.getInt("selected", 0).coerceIn(0, Signals.ENDLESS)
        hintSeen = store.getInt("hintSeen", 0) == 1
    }

    fun save() {
        for (i in 0 until Signals.COUNT) {
            store.putInt("best$i", best[i])
            store.putInt("practiceBest$i", practiceBest[i])
            store.putInt("secured$i", if (secured[i]) 1 else 0)
            store.putInt("flawless$i", if (flawless[i]) 1 else 0)
        }
        for (i in attempts.indices) store.putInt("attempts$i", attempts[i])
        store.putInt("endlessBest", endlessBest)
        store.putInt("music", Math.round(musicVolume * 100))
        store.putInt("sfx", Math.round(sfxVolume * 100))
        store.putInt("haptics", if (haptics) 1 else 0)
        store.putInt("offset", offsetMs)
        store.putInt("practice", if (practice) 1 else 0)
        store.putInt("selected", selected)
        store.putInt("hintSeen", if (hintSeen) 1 else 0)
        store.flush()
    }

    /** Clears progress; volume, haptics and sync settings are kept. */
    fun resetProgress() {
        best.fill(0)
        practiceBest.fill(0)
        secured.fill(false)
        flawless.fill(false)
        attempts.fill(0)
        endlessBest = 0
        hintSeen = false
        save()
    }

    companion object {
        const val OFFSET_MIN = -150
        const val OFFSET_MAX = 300
    }
}
