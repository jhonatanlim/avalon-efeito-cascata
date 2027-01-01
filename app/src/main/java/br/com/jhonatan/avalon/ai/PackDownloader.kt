package br.com.jhonatan.avalon.ai

import android.content.Context
import br.com.jhonatan.avalon.data.VoiceSettings
import java.io.File

/**
 * O download das falas fixas (roda numa thread própria, independente da tela e do jogo). Uma fala a cada
 * intervalo, esperando e tentando de novo sozinho quando o Google pede calma, até acabar. A meta fica guardada
 * ([VoiceSettings.packGoal]): se o app fechar no meio, ele continua na próxima vez que for aberto.
 */
object PackDownloader {

    /** O jogo está rolando (o VM avisa a cada quadro): o download cede a vez para as falas ao vivo. */
    @Volatile var gameActive = false

    @Volatile var running = false
        private set
    @Volatile var state = PackState(PackPhase.INICIANDO)
        private set
    @Volatile var lastMessage = ""
        private set
    @Volatile var lastOk = true
        private set
    @Volatile var userStopped = false
        private set

    @Volatile private var cancelFlag = false
    private var thread: Thread? = null

    /** Começa o download; false se já está rodando ou não há chave. [onChange] a cada mudança, [onEnd] ao terminar. */
    @Synchronized
    fun start(ctx: Context, goal: Int, onChange: () -> Unit = {}, onEnd: () -> Unit = {}): Boolean {
        if (running) return false
        val app = ctx.applicationContext
        val settings = VoiceSettings(app)
        if (!settings.hasKey) return false
        val voice = settings.voice
        val lines = Narrator.packLines(if (goal == 1) 4 else 7)
        val cache = VoiceCache(File(app.cacheDir, "voz"))
        val api = GeminiTts()
        api.apiKey = settings.apiKey
        api.voice = voice
        api.useMode(settings.apiMode)
        settings.packGoal = goal
        settings.packResumeAt = 0L
        running = true
        cancelFlag = false
        userStopped = false
        lastMessage = ""
        lastOk = true
        state = PackState(PackPhase.INICIANDO, 0L, 0, lines.size)

        val t = Thread({
            val runner = PackRunner(
                lines = lines,
                has = { cache.has(cache.key(voice, it.style, it.text)) },
                fetch = { line ->
                    val r = api.synthesize(line.text, line.style)
                    if (r is TtsResult.Ok) {
                        cache.put(cache.key(voice, line.style, line.text), Clip(GeminiTts.normalize(r.pcm), r.rate))
                        if (settings.apiMode != api.mode) settings.apiMode = api.mode
                    }
                    r
                },
                gate = RateGate.shared,
                intervalMs = { settings.intervalMs },
                yieldToGame = { gameActive },
                sleep = { Thread.sleep(it) },
                cancelled = { cancelFlag },
                onState = {
                    state = it
                    onChange()
                }
            )
            val res = try {
                runner.run()
            } catch (e: Exception) {
                PackResult(PackEnd.ERROS, "Erro inesperado no download (${e.javaClass.simpleName}).", 0)
            }
            when (res.end) {
                PackEnd.PRONTO, PackEnd.CHAVE, PackEnd.ERROS -> settings.packGoal = 0
                PackEnd.CANCELADO -> if (userStopped) settings.packGoal = 0
                PackEnd.LIMITE_DIA -> settings.packResumeAt = System.currentTimeMillis() + 3L * 60 * 60 * 1000
                PackEnd.SEM_REDE -> Unit
            }
            lastMessage = res.message
            lastOk = res.end == PackEnd.PRONTO || res.end == PackEnd.CANCELADO
            running = false
            onChange()
            onEnd()
        }, "avalon-pack")
        t.isDaemon = true
        thread = t
        t.start()
        return true
    }

    /** Para o download. [user] = o jogador pediu (então a meta é esquecida); senão ele retoma na próxima abertura. */
    fun cancel(user: Boolean) {
        userStopped = user
        cancelFlag = true
        thread?.interrupt()
    }
}
