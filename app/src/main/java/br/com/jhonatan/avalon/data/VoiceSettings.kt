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

    /** Pedidos por minuto que o plano da chave aceita (grátis = 3). Define o ritmo do download das falas. */
    var rpm: Int
        get() = prefs.getInt(KEY_RPM, 3).coerceIn(1, 60)
        set(value) { prefs.edit().putInt(KEY_RPM, value.coerceIn(1, 60)).apply() }

    /** Intervalo entre pedidos: 3 por minuto = 21 s (20 s + 1 s de folga). */
    val intervalMs: Long get() = 60_000L / rpm + 1_000L

    /** Formato da API que já funcionou (0 = novo, 1 = antigo), para não gastar um pedido descobrindo de novo. */
    var apiMode: Int
        get() = prefs.getInt(KEY_MODE, 0)
        set(value) { prefs.edit().putInt(KEY_MODE, value).apply() }

    /** Meta do download das falas: 0 = nenhum, 1 = essenciais, 2 = todas. Fica guardada para continuar depois. */
    var packGoal: Int
        get() = prefs.getInt(KEY_GOAL, 0)
        set(value) { prefs.edit().putInt(KEY_GOAL, value).apply() }

    /** Não retomar o download automático antes deste instante (limite do dia do Google). */
    var packResumeAt: Long
        get() = prefs.getLong(KEY_RESUME, 0L)
        set(value) { prefs.edit().putLong(KEY_RESUME, value).apply() }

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
        const val KEY_RPM = "rpm"
        const val KEY_MODE = "api_mode"
        const val KEY_GOAL = "pack_goal"
        const val KEY_RESUME = "pack_resume_at"
    }
}
