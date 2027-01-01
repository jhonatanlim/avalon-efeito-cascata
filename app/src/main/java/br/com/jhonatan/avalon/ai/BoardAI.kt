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
 * A voz da IA de bordo, em português do Brasil.
 *
 * Duas vozes, uma fila só:
 *  - voz da nuvem (Gemini TTS), quando há chave, internet e a fala está pronta ou chega logo;
 *  - voz do sistema (TextToSpeech do Android) como reserva: sem internet, sem chave, erro, limite de uso
 *    ou fala que demorou demais para chegar.
 *
 * Regras (as mesmas de sempre):
 *  - nunca fala duas coisas ao mesmo tempo (uma fala por vez, as outras esperam na fila);
 *  - a fila é ordenada por prioridade; CRITICAL passa na frente e interrompe a fala comum;
 *  - fala velha demais é descartada (não adianta anunciar algo de 20 s atrás);
 *  - silenciar a voz NÃO desliga a IA: o registro de eventos continua sendo escrito
 *    pelo GameViewModel, aqui só some o áudio.
 *
 * O humor (CALMA, TENSA, ALIVIADA) muda o jeito de falar: na voz da nuvem, o estilo pedido e uma pequena mudança
 * de velocidade e tom; na voz do sistema, velocidade e tom.
 *
 * Tudo roda na thread principal; os callbacks do TTS e da rede são reenviados para ela.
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
        val pitch: Float,
        val mood: Mood
    ) {
        /** Esperando a voz da nuvem chegar (ainda não está falando). */
        var waiting = false
    }

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private val queue = ArrayList<Item>()
    private var current: Item? = null
    private var currentSince = 0L
    private var counter = 0

    /** A voz da nuvem (chave, cache, estado). */
    val cloud = CloudVoice(app)
    private val player = PcmPlayer(context.applicationContext)

    /** false se o aparelho não tem voz em português (a IA continua escrevendo no registro). */
    var voiceAvailable = true
        private set

    /** Ligado/desligado pelo botão de silenciar. */
    var voiceEnabled = true
        set(value) {
            field = value
            if (!value) silence() else pump()
        }

    /** A IA está falando agora (a trilha abaixa um pouco enquanto isso). */
    val speaking: Boolean get() = current?.waiting == false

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
        /** Velocidade e tom da voz do sistema nesta fala. */
        rate: Float = 1.05f,
        pitch: Float = 0.9f,
        /** Humor da IA nesta fala (decide o estilo da voz da nuvem). */
        mood: Mood = Mood.CALMA
    ) {
        if (!voiceEnabled) return
        if (!voiceAvailable && !cloud.configured) return
        val now = SystemClock.uptimeMillis()
        // Se a fala atual travou (motor de voz bugado, rede presa), libera depois de 12 s.
        if (current != null && now - currentSince > 12_000L) cancelCurrent()
        // Muita fila de fala comum: descarta a nova (as importantes nunca são descartadas).
        if (priority == Priority.NORMAL && queue.size >= 4) return

        val ttl = if (ttlMs > 0L) ttlMs else if (priority == Priority.NORMAL) 7_000L else 20_000L
        // uma fala nova do mesmo grupo substitui a que ainda esperava (ex.: o escudo mudou de novo)
        if (group != null) queue.removeAll { it.group == group }
        val item = Item("avalon-${counter++}", text, priority, now + ttl, group, stale, rate, pitch, mood)

        // Insere depois do último item de prioridade igual ou maior (fila estável por prioridade).
        var at = queue.size
        while (at > 0 && queue[at - 1].priority < priority) at--
        queue.add(at, item)

        // Alerta crítico (ou fala marcada para interromper) corta a fala comum em andamento.
        val cur = current
        if ((priority == Priority.CRITICAL || interrupt) && cur != null && cur.priority != Priority.CRITICAL) {
            cancelCurrent()
        }

        // Já começa a buscar a voz da nuvem desta fala enquanto ela espera a vez.
        if (cloud.usable && cloud.slotFree && queue.size <= 3) prefetch(item)
        pump()
    }

    private fun styleOf(item: Item) = VoiceStyle.of(item.mood, item.priority)

    private fun prefetch(item: Item) {
        val style = styleOf(item)
        if (!cloud.hasCached(item.text, style) &&
            !(style != VoiceStyle.CALMA && cloud.hasCached(item.text, VoiceStyle.CALMA))
        ) {
            cloud.fetch(item.text, style) { }
        }
    }

    private fun pump() {
        if (!voiceEnabled || current != null) return
        val now = SystemClock.uptimeMillis()
        while (queue.isNotEmpty()) {
            val next = queue.removeAt(0)
            if (next.expiresAt < now) continue
            if (next.stale?.invoke() == true) continue // já não é verdade (ex.: "caindo" com o escudo subindo)
            if (start(next, now)) return
        }
    }

    /** Começa a falar [item]; devolve false se não deu para falar de jeito nenhum (passa para o próximo). */
    private fun start(item: Item, now: Long): Boolean {
        if (cloud.usable) {
            val style = styleOf(item)
            // pronta no aparelho? (se não existir no estilo do humor, serve a versão calma: o humor vai no ritmo e no tom)
            val clip = cloud.cached(item.text, style)
                ?: (if (style != VoiceStyle.CALMA) cloud.cached(item.text, VoiceStyle.CALMA) else null)
            if (clip != null && playClip(item, clip, now)) return true
            // ainda não existe: só vale esperar a nuvem se já está sendo buscada ou se há vaga no ritmo do Google
            if (clip == null && (cloud.inFlight(item.text, style) || cloud.slotFree)) {
                // busca e espera um pouco; se demorar, a voz do sistema assume
                current = item
                currentSince = now
                item.waiting = true
                cloud.fetch(item.text, style) { c -> onFetched(item, c) }
                main.postDelayed({ waitTimeout(item) }, maxWait(item.priority))
                return true
            }
        }
        return speakSystem(item, now)
    }

    private fun maxWait(p: Priority): Long = when (p) {
        Priority.CRITICAL -> 900L
        Priority.HIGH -> 2_200L
        Priority.NORMAL -> 3_200L
    }

    private fun onFetched(item: Item, clip: Clip?) {
        if (current !== item || !item.waiting) return // já desistiu: a fala só ficou guardada para a próxima vez
        if (clip != null && playClip(item, clip, SystemClock.uptimeMillis())) return
        fallbackToSystem(item)
    }

    private fun waitTimeout(item: Item) {
        if (current === item && item.waiting) fallbackToSystem(item)
    }

    private fun fallbackToSystem(item: Item) {
        item.waiting = false
        if (item.expiresAt < SystemClock.uptimeMillis() || item.stale?.invoke() == true ||
            !speakSystem(item, SystemClock.uptimeMillis())
        ) {
            current = null
            pump()
        }
    }

    private fun playClip(item: Item, clip: Clip, now: Long): Boolean {
        current = item
        currentSince = now
        item.waiting = false
        val ok = player.play(clip, item.mood.cloudSpeed, item.mood.cloudPitch) {
            if (current === item) {
                current = null
                pump()
            }
        }
        if (!ok) current = null
        return ok
    }

    private fun speakSystem(item: Item, now: Long): Boolean {
        val engine = tts
        if (!ready || !voiceAvailable || engine == null) return false
        current = item
        currentSince = now
        engine.setSpeechRate(item.rate)
        engine.setPitch(item.pitch)
        val r = engine.speak(item.text, TextToSpeech.QUEUE_FLUSH, null, item.id)
        if (r == TextToSpeech.SUCCESS) return true
        current = null
        return false
    }

    /** Corta a fala em andamento (das duas vozes) sem mexer na fila. */
    private fun cancelCurrent() {
        current = null
        player.stop()
        if (ready) tts?.stop()
    }

    /** Corta a fala e limpa a fila (pausa, silenciar, sair do app). */
    fun silence() {
        queue.clear()
        cancelCurrent()
    }

    /**
     * Botão "TESTAR VOZ" da tela de configuração: busca uma fala de verdade na internet, toca e mostra o resultado
     * (ou o erro exato que o Google devolveu).
     */
    fun testVoice(done: (Boolean, String) -> Unit) {
        if (!cloud.settings.hasKey) {
            done(false, "Cole a chave da API primeiro.")
            return
        }
        silence()
        cloud.test(TEST_TEXT) { clip, msg ->
            if (clip == null) {
                done(false, msg)
            } else {
                val ok = player.play(clip, 1f, 1f) { }
                done(
                    ok,
                    if (ok) "$msg Tocando: ${clip.rate} Hz, ${"%.1f".format(clip.durationMs / 1000f)} s."
                    else "O áudio chegou, mas o aparelho não conseguiu tocar. Motivo: ${player.lastError}"
                )
            }
        }
    }

    /** Toca uma fala de exemplo na voz atual (para comparar as vozes). */
    fun previewVoice(done: (Boolean, String) -> Unit) = testVoice(done)

    fun shutdown() {
        queue.clear()
        cancelCurrent()
        ready = false
        tts?.shutdown()
        tts = null
        cloud.shutdown()
    }

    private companion object {
        const val TEST_TEXT = "Oi, engenheiro. Aqui é a IA de bordo da Avalon. Voz conectada, tô com você."
    }
}
