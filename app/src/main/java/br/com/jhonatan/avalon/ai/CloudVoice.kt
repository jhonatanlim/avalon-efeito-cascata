package br.com.jhonatan.avalon.ai

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import br.com.jhonatan.avalon.data.VoiceSettings
import java.io.File
import java.util.concurrent.Executors

/**
 * A voz da nuvem (Gemini TTS) do ponto de vista do jogo: guarda as falas no aparelho, busca as que faltam em
 * segundo plano, e quando algo dá errado (sem internet, limite de uso, chave recusada) "descansa" por um tempo
 * para a IA usar a voz do sistema sem ficar insistindo. Os callbacks voltam sempre na thread principal.
 */
class CloudVoice(context: Context) {

    private val app = context.applicationContext
    val settings = VoiceSettings(app)
    private val cache = VoiceCache(File(app.cacheDir, "voz"))
    private val api = GeminiTts()
    private val pool = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())

    private val waiting = HashMap<String, MutableList<(Clip?) -> Unit>>() // só na thread principal
    @Volatile private var coolUntil = 0L
    private var failures = 0
    @Volatile private var packCancel = false
    @Volatile var packRunning = false
        private set

    /** Texto para a tela de configuração: o que a voz da nuvem está fazendo agora. */
    @Volatile var status: String = ""
        private set

    /** A última chamada à nuvem deu certo. */
    @Volatile var online: Boolean = false
        private set

    /** Tem chave e está ligada (mesmo que esteja "descansando" depois de um erro). */
    val configured: Boolean get() = settings.enabled && settings.hasKey

    /** Pode tentar a nuvem agora. */
    val usable: Boolean get() = configured && SystemClock.uptimeMillis() >= coolUntil

    /** Segundos até a nuvem voltar a ser tentada (0 = já pode). */
    val coolSeconds: Int get() = ((coolUntil - SystemClock.uptimeMillis()) / 1000L).toInt().coerceAtLeast(0)

    fun cachedCount(): Int = cache.count()
    fun cacheBytes(): Long = cache.sizeBytes()

    fun cached(text: String, style: VoiceStyle): Clip? = cache.get(cache.key(settings.voice, style, text))

    fun hasCached(text: String, style: VoiceStyle): Boolean = cache.has(cache.key(settings.voice, style, text))

    fun clearCache() = cache.clear()

    /** Esquece o "descanso" depois de um erro (chave nova, botão de testar). */
    fun resetCooldown() {
        coolUntil = 0L
        failures = 0
    }

    /**
     * Garante que a fala está no aparelho. Se já está, responde na hora; se não, busca em segundo plano.
     * [cb] recebe o áudio, ou null se falhou. Vários pedidos da mesma fala viram uma busca só.
     */
    fun fetch(text: String, style: VoiceStyle, cb: (Clip?) -> Unit) {
        val voice = settings.voice
        val key = cache.key(voice, style, text)
        cache.get(key)?.let { cb(it); return }
        val list = waiting[key]
        if (list != null) {
            list.add(cb)
            return
        }
        waiting[key] = arrayListOf(cb)
        val apiKey = settings.apiKey
        pool.execute {
            api.apiKey = apiKey
            api.voice = voice
            val r = api.synthesize(text, style)
            var clip: Clip? = null
            var fail: TtsResult.Fail? = null
            when (r) {
                is TtsResult.Ok -> {
                    clip = Clip(GeminiTts.normalize(r.pcm), r.rate)
                    cache.put(key, clip)
                }
                is TtsResult.Fail -> fail = r
            }
            main.post {
                val cbs = waiting.remove(key).orEmpty()
                if (fail != null) onFailure(fail) else onSuccess()
                for (c in cbs) c(clip)
            }
        }
    }

    private fun onSuccess() {
        failures = 0
        coolUntil = 0L
        online = true
        status = "Voz da nuvem funcionando (${settings.voice}, ${api.modeName})."
    }

    private fun onFailure(f: TtsResult.Fail) {
        failures++
        online = false
        val now = SystemClock.uptimeMillis()
        val waitMs = when (f.kind) {
            TtsError.NO_KEY, TtsError.AUTH -> 10 * 60_000L
            TtsError.QUOTA -> maxOf(f.retryAfterMs, minOf(30_000L shl (failures - 1).coerceAtMost(5), 10 * 60_000L))
            TtsError.OFFLINE, TtsError.TIMEOUT -> 15_000L * failures.coerceAtMost(4)
            TtsError.SERVER -> 30_000L
            TtsError.NOT_FOUND, TtsError.BAD_REQUEST, TtsError.BAD_RESPONSE -> 45_000L * failures.coerceAtMost(4)
        }
        coolUntil = now + waitMs
        status = f.message + " Usando a voz do sistema por ${(waitMs / 1000L).coerceAtLeast(1L)} s."
    }

    /**
     * Teste do botão "TESTAR VOZ": apaga a fala de teste do aparelho (para provar que a internet e a chave
     * funcionam de verdade), busca de novo e devolve o áudio ou a mensagem de erro real.
     */
    fun test(text: String, done: (Clip?, String) -> Unit) {
        resetCooldown()
        cache.delete(cache.key(settings.voice, VoiceStyle.CALMA, text))
        fetch(text, VoiceStyle.CALMA) { clip ->
            done(clip, if (clip != null) status else status.ifBlank { "Não deu certo." })
        }
    }

    /**
     * Baixa [lines] uma de cada vez (com uma pausa entre os pedidos para respeitar os limites do Google). Para
     * sozinho se a chave for recusada, a internet cair ou o limite de uso estourar; o que já baixou fica guardado.
     */
    fun downloadPack(lines: List<PackLine>, onProgress: (done: Int, total: Int) -> Unit, onFinish: (String) -> Unit) {
        if (packRunning) return
        packRunning = true
        packCancel = false
        val voice = settings.voice
        val apiKey = settings.apiKey
        Thread {
            api.apiKey = apiKey
            api.voice = voice
            var done = 0
            var errors = 0
            var downloaded = 0
            var stop: String? = null
            for (line in lines) {
                if (packCancel) { stop = "Parei a pedido seu."; break }
                val key = cache.key(voice, line.style, line.text)
                if (!cache.has(key)) {
                    when (val r = api.synthesize(line.text, line.style)) {
                        is TtsResult.Ok -> {
                            cache.put(key, Clip(GeminiTts.normalize(r.pcm), r.rate))
                            downloaded++
                        }
                        is TtsResult.Fail -> when (r.kind) {
                            TtsError.AUTH, TtsError.NO_KEY -> { stop = r.message; }
                            TtsError.QUOTA -> { stop = r.message + " O que já baixou fica guardado; tente de novo mais tarde." }
                            TtsError.OFFLINE, TtsError.TIMEOUT -> { stop = r.message }
                            else -> { errors++; if (errors >= 6) stop = "Muitos erros seguidos: ${r.message}" }
                        }
                    }
                    if (stop != null) break
                    try {
                        Thread.sleep(PACK_GAP_MS)
                    } catch (e: InterruptedException) {
                        stop = "Interrompido."
                        break
                    }
                }
                done++
                main.post { onProgress(done, lines.size) }
            }
            val total = lines.size
            val msg = stop?.let { "Parou em $done de $total. $it" }
                ?: "Pronto: as $total falas fixas estão no celular ($downloaded novas)."
            packRunning = false
            main.post {
                onProgress(done, total)
                onFinish(msg)
            }
        }.start()
    }

    fun cancelPack() {
        packCancel = true
    }

    fun shutdown() {
        packCancel = true
        pool.shutdownNow()
    }

    private companion object {
        const val PACK_GAP_MS = 700L
    }
}
