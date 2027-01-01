package br.com.jhonatan.avalon.ai

/**
 * Controla o ritmo dos pedidos à nuvem (o plano grátis do Google aceita poucos por minuto). Vale para o processo
 * inteiro: as falas pedidas durante o jogo, o botão de testar e o download das falas usam a mesma fila de vagas,
 * então nunca passam do limite juntos. Kotlin puro (o relógio pode ser trocado nos testes).
 */
class RateGate(private val clock: () -> Long = { System.nanoTime() / 1_000_000L }) {

    private val lock = Any()
    private var nextAt = Long.MIN_VALUE / 2

    /** Quanto falta (em ms) para a próxima vaga; 0 = livre agora. */
    fun waitMs(): Long = synchronized(lock) { (nextAt - clock()).coerceAtLeast(0L) }

    /** Pega a vaga se estiver livre (e já reserva o intervalo até a próxima). */
    fun tryAcquire(intervalMs: Long): Boolean = synchronized(lock) {
        val now = clock()
        if (now >= nextAt) {
            nextAt = now + intervalMs
            true
        } else {
            false
        }
    }

    /** Usa a vaga mesmo se não estiver livre (botão de testar): só empurra a próxima para mais tarde. */
    fun claim(intervalMs: Long) = synchronized(lock) { nextAt = maxOf(nextAt, clock() + intervalMs) }

    /** Ninguém pede nada até daqui a [ms] (o Google mandou esperar, ou a internet caiu). */
    fun blockFor(ms: Long) = synchronized(lock) { nextAt = maxOf(nextAt, clock() + ms) }

    fun reset() = synchronized(lock) { nextAt = Long.MIN_VALUE / 2 }

    companion object {
        /** A fila de vagas do app inteiro. */
        val shared = RateGate()
    }
}
