package br.com.jhonatan.avalon.ai

enum class PackPhase { INICIANDO, ESPERANDO, BAIXANDO, LIMITE, SEM_REDE, JOGANDO }

/** O que o download está fazendo agora (para a tela e para a notificação). */
class PackState(
    val phase: PackPhase,
    /** Quanto falta (ms) para o próximo pedido. */
    val waitMs: Long = 0L,
    /** Falas já prontas no aparelho e total da meta. */
    val ready: Int = 0,
    val total: Int = 0
)

enum class PackEnd { PRONTO, CANCELADO, CHAVE, LIMITE_DIA, SEM_REDE, ERROS }

class PackResult(val end: PackEnd, val message: String, val downloaded: Int)

/**
 * O laço do "baixar falas": pega a próxima fala que falta, espera a vez (uma a cada intervalo, sem passar do limite
 * do Google), pede, guarda e segue até acabar. Quando o Google diz "devagar" (429) ou a internet cai, ESPERA e tenta a
 * mesma fala de novo em vez de desistir; só para de vez se a chave for recusada, o limite do dia acabar ou o erro
 * não passar. Fica parado enquanto o jogador está jogando (as falas ao vivo têm prioridade nas vagas).
 * Kotlin puro: tudo que mexe no Android/rede entra por parâmetro, então dá para testar na JVM.
 */
class PackRunner(
    private val lines: List<PackLine>,
    private val has: (PackLine) -> Boolean,
    /** Pede a fala à nuvem e, se deu certo, guarda no aparelho. */
    private val fetch: (PackLine) -> TtsResult,
    private val gate: RateGate,
    private val intervalMs: () -> Long,
    private val yieldToGame: () -> Boolean,
    private val sleep: (Long) -> Unit,
    private val cancelled: () -> Boolean,
    private val onState: (PackState) -> Unit
) {
    fun run(): PackResult {
        val skipped = HashSet<PackLine>()
        val lineErrors = HashMap<PackLine, Int>()
        var downloaded = 0
        var badStreak = 0
        var offlineStreak = 0
        var serverStreak = 0
        var quotaStreak = 0
        var waitPhase = PackPhase.ESPERANDO
        var total = lines.size
        try {
            while (true) {
                if (cancelled()) return PackResult(PackEnd.CANCELADO, "Download parado.", downloaded)
                val pending = lines.filter { it !in skipped && !has(it) }
                val ready = total - pending.size - skipped.size
                if (pending.isEmpty()) {
                    onState(PackState(PackPhase.ESPERANDO, 0L, ready, total))
                    val sk = if (skipped.isEmpty()) "" else " (${skipped.size} ficaram de fora e usam a voz do sistema)"
                    return PackResult(PackEnd.PRONTO, "Pronto: $ready de $total falas estão no celular$sk.", downloaded)
                }
                val line = pending.first()
                // espera a vez
                while (true) {
                    if (cancelled()) return PackResult(PackEnd.CANCELADO, "Download parado.", downloaded)
                    if (yieldToGame()) {
                        onState(PackState(PackPhase.JOGANDO, 0L, ready, total))
                        sleep(1_000L)
                        continue
                    }
                    val w = gate.waitMs()
                    if (w <= 0L && gate.tryAcquire(intervalMs())) break
                    onState(PackState(waitPhase, w, ready, total))
                    sleep(w.coerceIn(200L, 1_000L))
                }
                onState(PackState(PackPhase.BAIXANDO, 0L, ready, total))
                when (val r = fetch(line)) {
                    is TtsResult.Ok -> {
                        downloaded++
                        badStreak = 0; offlineStreak = 0; serverStreak = 0; quotaStreak = 0
                        waitPhase = PackPhase.ESPERANDO
                    }
                    is TtsResult.Fail -> when (r.kind) {
                        TtsError.AUTH, TtsError.NO_KEY ->
                            return PackResult(PackEnd.CHAVE, r.message, downloaded)
                        TtsError.QUOTA_DAY ->
                            return PackResult(
                                PackEnd.LIMITE_DIA,
                                "O limite diário do Google acabou. O que já baixou fica guardado; continuo sozinho mais tarde.",
                                downloaded
                            )
                        TtsError.QUOTA -> {
                            quotaStreak++
                            if (quotaStreak >= 5) {
                                return PackResult(
                                    PackEnd.LIMITE_DIA,
                                    "O Google continua recusando por limite de uso. O que já baixou fica guardado; continuo sozinho mais tarde.",
                                    downloaded
                                )
                            }
                            val w = maxOf(r.retryAfterMs, 30_000L shl (quotaStreak - 1)).coerceAtMost(10 * 60_000L) + 1_500L
                            gate.blockFor(w)
                            waitPhase = PackPhase.LIMITE
                        }
                        TtsError.OFFLINE, TtsError.TIMEOUT -> {
                            offlineStreak++
                            if (offlineStreak >= 20) {
                                return PackResult(PackEnd.SEM_REDE, "Fiquei muito tempo sem internet. Continuo quando você abrir o app de novo.", downloaded)
                            }
                            gate.blockFor((20_000L * offlineStreak).coerceAtMost(5 * 60_000L))
                            waitPhase = PackPhase.SEM_REDE
                        }
                        TtsError.THROTTLED -> waitPhase = PackPhase.ESPERANDO
                        TtsError.SERVER -> {
                            serverStreak++
                            if (serverStreak >= 8) return PackResult(PackEnd.ERROS, "O servidor do Google falhou várias vezes: ${r.message}", downloaded)
                            gate.blockFor(30_000L)
                            waitPhase = PackPhase.ESPERANDO
                        }
                        TtsError.NOT_FOUND, TtsError.BAD_REQUEST, TtsError.BAD_RESPONSE -> {
                            badStreak++
                            val n = (lineErrors[line] ?: 0) + 1
                            lineErrors[line] = n
                            if (n >= 2) skipped.add(line)
                            if (badStreak >= 6) return PackResult(PackEnd.ERROS, "Erros seguidos: ${r.message}", downloaded)
                        }
                    }
                }
            }
        } catch (e: InterruptedException) {
            return PackResult(PackEnd.CANCELADO, "Download parado.", downloaded)
        }
    }
}

/** Textos do download (tela e notificação). */
object PackText {
    fun phase(st: PackState): String {
        val s = ((st.waitMs + 999L) / 1000L).coerceAtLeast(1L)
        return when (st.phase) {
            PackPhase.INICIANDO -> "Começando…"
            PackPhase.ESPERANDO -> if (st.waitMs <= 0L) "Preparando o próximo pedido…" else "Próxima fala em $s s"
            PackPhase.BAIXANDO -> "Pedindo uma fala ao Gemini…"
            PackPhase.LIMITE -> "O Google pediu calma: esperando $s s"
            PackPhase.SEM_REDE -> "Sem internet: tentando de novo em $s s"
            PackPhase.JOGANDO -> "Pausado enquanto você joga"
        }
    }

    /** Quanto falta, em palavras, se as falas saírem uma a cada [intervalMs]. */
    fun eta(remaining: Int, intervalMs: Long): String {
        if (remaining <= 0) return "pronto"
        val min = ((remaining * intervalMs) / 60_000L).toInt()
        return when {
            min < 1 -> "menos de 1 min"
            min < 60 -> "cerca de $min min"
            else -> "cerca de ${min / 60} h ${min % 60} min"
        }
    }
}
