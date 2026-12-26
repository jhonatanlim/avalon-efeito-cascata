package br.com.jhonatan.avalon.ai

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * A voz da IA de bordo (TextToSpeech do Android, pt-BR).
 *
 * Regras:
 *  - nunca fala duas coisas ao mesmo tempo (uma fala por vez, as outras esperam na fila);
 *  - a fila é ordenada por prioridade; CRITICAL passa na frente e interrompe a fala comum;
 *  - fala comum velha demais é descartada (não adianta anunciar algo de 20 s atrás);
 *  - silenciar a voz NÃO desliga a IA: o registro de eventos continua sendo escrito
 *    pelo GameViewModel, aqui só some o áudio.
 *
 * Tudo roda na thread principal; os callbacks do TTS são reenviados para ela.
 */
class BoardAI(context: Context) {

    private class Item(
        val id: String,
        val text: String,
        val priority: Priority,
        val expiresAt: Long,
        val group: String?,
        val stale: (() -> Boolean)?,
        val rate: Float,
        val pitch: Float
    )

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private val queue = ArrayList<Item>()
    private var current: Item? = null
    private var currentSince = 0L
    private var counter = 0

    /** false se o aparelho não tem voz em português (a IA continua escrevendo no registro). */
    var voiceAvailable = true
        private set

    /** Ligado/desligado pelo botão de silenciar. */
    var voiceEnabled = true
        set(value) {
            field = value
            if (!value) silence() else pump()
        }

    init {
        tts = TextToSpeech(app) { status -> main.post { onInit(status) } }
    }

    private fun onInit(status: Int) {
        val engine = tts
        if (status != TextToSpeech.SUCCESS || engine == null) {
            voiceAvailable = false
            return
        }
        val result = engine.setLanguage(Locale.forLanguageTag("pt-BR"))
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            voiceAvailable = false
            return
        }
        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        engine.setSpeechRate(1.05f)
        engine.setPitch(0.9f)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { finished(utteranceId) }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { finished(utteranceId) }

            override fun onError(utteranceId: String?, errorCode: Int) { finished(utteranceId) }
        })
        ready = true
        pump()
    }

    private fun finished(id: String?) {
        main.post {
            if (id != null && current?.id == id) {
                current = null
                pump()
            }
        }
    }

    /** Fala [text]. Se a voz estiver silenciada ou indisponível, não faz nada. */
    fun speak(
        text: String,
        priority: Priority,
        group: String? = null,
        ttlMs: Long = 0L,
        interrupt: Boolean = false,
        stale: (() -> Boolean)? = null,
        /** Velocidade e tom da voz nesta fala (o humor da IA muda isso). */
        rate: Float = 1.05f,
        pitch: Float = 0.9f
    ) {
        if (!voiceEnabled || !voiceAvailable) return
        val now = SystemClock.uptimeMillis()
        // Se a fala atual travou (motor de voz bugado), libera depois de 12 s.
        if (current != null && now - currentSince > 12_000L) current = null
        // Muita fila de fala comum: descarta a nova (as importantes nunca são descartadas).
        if (priority == Priority.NORMAL && queue.size >= 4) return

        val ttl = if (ttlMs > 0L) ttlMs else if (priority == Priority.NORMAL) 7_000L else 20_000L
        // uma fala nova do mesmo grupo substitui a que ainda esperava (ex.: o escudo mudou de novo)
        if (group != null) queue.removeAll { it.group == group }
        val item = Item("avalon-${counter++}", text, priority, now + ttl, group, stale, rate, pitch)

        // Insere depois do último item de prioridade igual ou maior (fila estável por prioridade).
        var at = queue.size
        while (at > 0 && queue[at - 1].priority < priority) at--
        queue.add(at, item)

        // Alerta crítico interrompe a fala comum: o QUEUE_FLUSH do próximo speak() corta a atual.
        val cur = current
        if ((priority == Priority.CRITICAL || interrupt) && cur != null && cur.priority != Priority.CRITICAL) {
            current = null
        }
        pump()
    }

    private fun pump() {
        if (!ready || !voiceEnabled || current != null) return
        val engine = tts ?: return
        val now = SystemClock.uptimeMillis()
        while (queue.isNotEmpty()) {
            val next = queue.removeAt(0)
            if (next.expiresAt < now) continue
            if (next.stale?.invoke() == true) continue // já não é verdade (ex.: "caindo" com o escudo subindo)
            current = next
            currentSince = now
            engine.setSpeechRate(next.rate)
            engine.setPitch(next.pitch)
            val r = engine.speak(next.text, TextToSpeech.QUEUE_FLUSH, null, next.id)
            if (r == TextToSpeech.SUCCESS) return
            current = null
        }
    }

    /** Corta a fala e limpa a fila (pausa, silenciar, sair do app). */
    fun silence() {
        queue.clear()
        current = null
        tts?.stop()
    }

    fun shutdown() {
        queue.clear()
        current = null
        ready = false
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
