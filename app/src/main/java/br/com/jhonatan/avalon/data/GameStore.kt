package br.com.jhonatan.avalon.data

import android.content.Context

/** Recorde, preferência de voz e a partida salva, tudo em SharedPreferences (100% local). */
class GameStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("avalon_prefs", Context.MODE_PRIVATE)

    var bestScore: Int
        get() = prefs.getInt(KEY_BEST_SCORE, 0)
        private set(value) { prefs.edit().putInt(KEY_BEST_SCORE, value).apply() }

    var bestTime: Int
        get() = prefs.getInt(KEY_BEST_TIME, 0)
        private set(value) { prefs.edit().putInt(KEY_BEST_TIME, value).apply() }

    var muted: Boolean
        get() = prefs.getBoolean(KEY_MUTED, false)
        set(value) { prefs.edit().putBoolean(KEY_MUTED, value).apply() }

    fun saveBest(score: Int, seconds: Int) {
        if (score > bestScore) bestScore = score
        if (seconds > bestTime) bestTime = seconds
    }

    fun saveGame(serialized: String) {
        prefs.edit().putString(KEY_SAVE, serialized).apply()
    }

    fun loadGame(): String? = prefs.getString(KEY_SAVE, null)

    fun hasSave(): Boolean = prefs.contains(KEY_SAVE)

    fun clearSave() {
        prefs.edit().remove(KEY_SAVE).apply()
    }

    private companion object {
        const val KEY_BEST_SCORE = "best_score"
        const val KEY_BEST_TIME = "best_time"
        const val KEY_MUTED = "muted"
        const val KEY_SAVE = "save_v1"
    }
}
