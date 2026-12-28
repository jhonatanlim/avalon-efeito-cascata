package br.com.jhonatan.avalon.data

import android.content.Context

/**
 * Configuração da voz da nuvem (Gemini). A chave da API fica SÓ aqui, nas preferências privadas do app
 * neste aparelho: ela nunca vai para o código, para o repositório nem para o APK.
 */
class VoiceSettings(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("avalon_voice", Context.MODE_PRIVATE)

    var apiKey: String
        get() = prefs.getString(KEY_API, "") ?: ""
        set(value) { prefs.edit().putString(KEY_API, value.trim()).apply() }

    /** Nome da voz da API (Aoede, Sulafat…). */
    var voice: String
        get() = prefs.getString(KEY_VOICE, "Aoede") ?: "Aoede"
        set(value) { prefs.edit().putString(KEY_VOICE, value).apply() }

    /** Liga/desliga a voz da nuvem (desligada, a IA usa a voz do sistema). */
    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, true)
        set(value) { prefs.edit().putBoolean(KEY_ENABLED, value).apply() }

    val hasKey: Boolean get() = apiKey.isNotBlank()

    /** A chave escondida: só o começo e o fim, para o jogador reconhecer qual é. */
    fun maskedKey(): String {
        val k = apiKey
        return if (k.length <= 10) "••••" else k.take(4) + "••••••••" + k.takeLast(4)
    }

    fun clearKey() {
        prefs.edit().remove(KEY_API).apply()
    }

    private companion object {
        const val KEY_API = "api_key"
        const val KEY_VOICE = "voice"
        const val KEY_ENABLED = "enabled"
    }
}
