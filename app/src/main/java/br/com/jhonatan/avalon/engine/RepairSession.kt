package br.com.jhonatan.avalon.engine

import br.com.jhonatan.avalon.model.MinigameKind
import br.com.jhonatan.avalon.model.SystemId
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Lógica dos 3 minigames de reparo (Kotlin puro). A interface só desenha estes
 * campos e chama update(dt) a cada quadro, mais tapNode / tapPulse / nudgePressure.
 *
 *  - CIRCUITOS: repetir a sequência de nós que acendem
 *  - PULSO:     tocar quando a agulha passa pela zona verde (N vezes)
 *  - PRESSAO:   manter o ponteiro na faixa segura por alguns segundos, ajustando com toques
 */
class RepairSession(
    val pointId: Int,
    val system: SystemId,
    val kind: MinigameKind,
    val severity: Int,
    private val rng: Random = Random.Default
) {
    enum class Status { MOSTRANDO, JOGANDO, SUCESSO, FALHOU }

    var status = Status.JOGANDO
        private set
    var message = ""
        private set

    /** A interface marca true depois de aplicar o resultado no motor (evita contar duas vezes). */
    var reported = false

    val timeLimit: Float = when (kind) {
        MinigameKind.CIRCUITOS -> 42f
        MinigameKind.PULSO -> 26f
        MinigameKind.PRESSAO -> 32f
    } - 2f * severity
    var timeLeft = timeLimit
        private set
    var faults = 0
        private set
    val maxFaults = 3
    var progress = 0f
        private set

    /** Cresce a cada erro e decai sozinho: a interface usa para sacudir o cartão. */
    var shake = 0f
        private set

    // ---- circuitos
    val sequence: IntArray = IntArray(3 + severity + 1) { rng.nextInt(4) }.also { s ->
        for (i in 1 until s.size) if (s[i] == s[i - 1]) s[i] = (s[i] + 1 + rng.nextInt(3)) % 4
    }
    var inputIndex = 0
        private set
    var litNode = -1
        private set
    private var showClock = 0f
    private var litClock = 0f

    // ---- pulso
    var needle = 0f
        private set
    private var dir = 1f
    var zoneStart = 0f
        private set
    var zoneWidth = 0.22f - 0.03f * severity
        private set
    var hits = 0
        private set
    val needed: Int = 3 + (if (severity >= 3) 1 else 0)

    // ---- pressão
    var pointer = 0.5f
        private set
    var bandLow = 0f
        private set
    var bandHigh = 0f
        private set
    var hold = 0f
        private set
    val holdTarget: Float = 3.5f + 0.5f * severity
    private var drift = 0f

    init {
        when (kind) {
            MinigameKind.CIRCUITOS -> startShow()
            MinigameKind.PULSO -> {
                newZone()
                message = "Toque quando a agulha estiver na zona verde."
            }
            MinigameKind.PRESSAO -> {
                val half = (0.26f - 0.025f * severity) / 2f
                bandLow = 0.5f - half
                bandHigh = 0.5f + half
                message = "Mantenha o ponteiro na faixa verde usando + e −."
            }
        }
    }

    val finished: Boolean get() = status == Status.SUCESSO || status == Status.FALHOU

    fun update(dt: Float) {
        shake = max(0f, shake - dt * 2.2f)
        if (finished) return
        if (litClock > 0f) {
            litClock -= dt
            if (litClock <= 0f && status == Status.JOGANDO) litNode = -1
        }
        when (kind) {
            MinigameKind.CIRCUITOS -> updateCircuits(dt)
            MinigameKind.PULSO -> {
                val speed = 0.8f + 0.10f * severity + 0.08f * hits
                needle += dir * speed * dt
                if (needle >= 1f) { needle = 1f; dir = -1f }
                if (needle <= 0f) { needle = 0f; dir = 1f }
                tickTimer(dt)
            }
            MinigameKind.PRESSAO -> updatePressure(dt)
        }
    }

    private fun tickTimer(dt: Float) {
        if (finished) return
        timeLeft -= dt
        if (timeLeft <= 0f) {
            timeLeft = 0f
            fail("O tempo acabou! O sistema piorou.")
        }
    }

    private fun fault(msg: String) {
        faults++
        shake = 1f
        message = msg
        if (faults >= maxFaults) fail("Erros demais! O sistema piorou.")
    }

    private fun fail(msg: String) {
        status = Status.FALHOU
        message = msg
        litNode = -1
    }

    private fun win(msg: String) {
        status = Status.SUCESSO
        progress = 1f
        message = msg
        litNode = -1
    }

    // ------------------------------------------------------------ circuitos
    private fun startShow() {
        status = Status.MOSTRANDO
        showClock = -0.6f
        inputIndex = 0
        progress = 0f
        litNode = -1
        message = "Observe a sequência de circuitos…"
    }

    private fun updateCircuits(dt: Float) {
        if (status == Status.MOSTRANDO) {
            showClock += dt
            val step = 0.68f
            val idx = if (showClock < 0f) -1 else (showClock / step).toInt()
            if (idx >= sequence.size) {
                status = Status.JOGANDO
                litNode = -1
                message = "Sua vez: repita a sequência."
            } else if (idx >= 0) {
                litNode = if (showClock - idx * step < 0.46f) sequence[idx] else -1
            }
        } else if (status == Status.JOGANDO) {
            tickTimer(dt)
        }
    }

    fun tapNode(i: Int) {
        if (kind != MinigameKind.CIRCUITOS || status != Status.JOGANDO) return
        litNode = i
        litClock = 0.2f
        if (i == sequence[inputIndex]) {
            inputIndex++
            progress = inputIndex.toFloat() / sequence.size
            if (inputIndex >= sequence.size) {
                win("Circuitos religados!")
            } else {
                message = "Isso! $inputIndex de ${sequence.size}."
            }
        } else {
            inputIndex = 0
            progress = 0f
            fault("Circuito errado! A sequência vai recomeçar.")
            if (status == Status.JOGANDO) startShow()
        }
    }

    // ------------------------------------------------------------ pulso
    private fun newZone() {
        zoneWidth = max(0.12f, 0.22f - 0.03f * severity - 0.015f * hits)
        zoneStart = 0.1f + rng.nextFloat() * (0.8f - zoneWidth)
    }

    fun tapPulse() {
        if (kind != MinigameKind.PULSO || status != Status.JOGANDO) return
        if (needle >= zoneStart && needle <= zoneStart + zoneWidth) {
            hits++
            progress = hits.toFloat() / needed
            if (hits >= needed) {
                win("Pulso sincronizado!")
            } else {
                message = "Acertou! Faltam ${needed - hits}."
                newZone()
            }
        } else {
            fault(if (needle < zoneStart) "Cedo demais!" else "Tarde demais!")
        }
    }

    // ------------------------------------------------------------ pressão
    private fun updatePressure(dt: Float) {
        drift += ((rng.nextFloat() - 0.5f) * 1.7f - drift * 0.55f) * dt
        val limit = 0.16f + 0.02f * severity
        drift = drift.coerceIn(-limit, limit)
        pointer += (drift + 0.05f + 0.015f * severity) * dt
        if (pointer >= 1f || pointer <= 0f) {
            val over = pointer >= 1f
            pointer = 0.5f
            hold = 0f
            progress = 0f
            fault(if (over) "Sobrecarga de pressão!" else "Pressão caiu a zero!")
            if (finished) return
        }
        val inBand = pointer in bandLow..bandHigh
        hold = if (inBand) hold + dt else max(0f, hold - dt * 1.5f)
        progress = min(1f, hold / holdTarget)
        if (hold >= holdTarget) {
            win("Pressão estabilizada!")
            return
        }
        message = if (inBand) "Segure assim…" else if (pointer > bandHigh) "Pressão alta: toque em −" else "Pressão baixa: toque em +"
        tickTimer(dt)
    }

    fun nudgePressure(up: Boolean) {
        if (kind != MinigameKind.PRESSAO || status != Status.JOGANDO) return
        pointer = (pointer + if (up) 0.07f else -0.07f).coerceIn(0.001f, 0.999f)
    }
}
