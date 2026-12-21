package br.com.jhonatan.avalon.ai

import br.com.jhonatan.avalon.model.DefeatReason
import br.com.jhonatan.avalon.model.GameEvent
import kotlin.random.Random

/** Prioridade da fala. CRITICAL interrompe a fala em andamento; as outras esperam a vez. */
enum class Priority { NORMAL, HIGH, CRITICAL }

/**
 * Uma frase da IA de bordo.
 * level (cor no registro): 0 normal, 1 aviso, 2 crítico, 3 bom.
 * speak = false: só escreve no registro, sem falar.
 */
class Line(
    val text: String,
    val priority: Priority = Priority.NORMAL,
    val level: Int = 0,
    val speak: Boolean = true
)

/** Transforma eventos do motor em frases em português do Brasil. Kotlin puro. */
object Narrator {

    fun narrate(e: GameEvent, rng: Random = Random.Default): Line? = when (e) {
        is GameEvent.Impact -> null

        is GameEvent.ShowerStart -> Line(
            "Rotação ${e.rotation} completa. Chuva de meteoros, força ${e.level}. Preparar para o impacto.",
            Priority.HIGH, 1
        )

        is GameEvent.ShowerEnd -> Line(
            if (e.shield < 100) "Chuva de meteoros encerrada. Iniciando a regeneração do escudo."
            else "Chuva de meteoros encerrada. Escudo intacto.",
            Priority.NORMAL, 3
        )

        GameEvent.ClusterEnter -> Line(
            "Atenção: entrando no aglomerado energético. A energia da nave está sendo sugada.",
            Priority.HIGH, 2
        )

        GameEvent.ClusterExit -> Line(
            "Saímos do aglomerado energético. Energia estabilizando.",
            Priority.NORMAL, 3
        )

        // Falas obrigatórias do escudo, exatamente como pedido.
        is GameEvent.ShieldMark -> when (e.percent) {
            100 -> Line("Escudo em cem por cento", Priority.HIGH, 3)
            90 -> Line("Escudo em noventa por cento, caindo", Priority.HIGH, 1)
            50 -> Line("Escudo em cinquenta por cento, caindo", Priority.HIGH, 1)
            10 -> Line("Escudo em dez por cento, caindo", Priority.CRITICAL, 2)
            else -> null
        }

        GameEvent.ReactorHot -> Line(
            "Alerta: reator superaquecendo. Ventile o núcleo.",
            Priority.HIGH, 1
        )

        GameEvent.ReactorCritical -> Line(
            "Alerta crítico! Temperatura do reator crítica. Resfrie agora!",
            Priority.CRITICAL, 2
        )

        GameEvent.EnergyDepleted -> Line(
            "Energia esgotada. Sistemas em risco.",
            Priority.HIGH, 2
        )

        is GameEvent.MaintSpawned -> if (e.first) Line(
            "Ponto de manutenção detectado: ${e.system.rotulo}. Toque no ponto vermelho no holograma.",
            Priority.HIGH, 1
        ) else Line(
            pick(
                rng,
                "Novo ponto de manutenção: ${e.system.rotulo}.",
                "Falha detectada: ${e.system.rotulo}.",
                "Atenção, falha em cascata: ${e.system.rotulo}."
            ),
            if (e.severity >= 3) Priority.HIGH else Priority.NORMAL, if (e.severity >= 3) 2 else 1
        )

        is GameEvent.MaintWorse -> Line(
            "A falha piorou: ${e.system.rotulo}.",
            Priority.NORMAL, 1
        )

        is GameEvent.RepairDone -> Line(
            if (e.remaining == 0) "Conserto concluído: ${e.system.rotulo}. Todos os sistemas estáveis."
            else "Conserto concluído: ${e.system.rotulo}.",
            Priority.NORMAL, 3
        )

        is GameEvent.RepairFailed -> Line(
            "Falha no reparo. O sistema piorou: ${e.system.rotulo}.",
            Priority.NORMAL, 1
        )

        GameEvent.VentUsed -> Line("Ventilando o reator.", Priority.NORMAL, 0, speak = false)

        GameEvent.VentDenied -> Line(
            "Energia insuficiente para ventilar o reator.",
            Priority.HIGH, 2
        )

        is GameEvent.Milestone -> Line(
            "${e.minutes} minutos de sobrevivência. Continue assim, engenheiro.",
            Priority.NORMAL, 3
        )

        is GameEvent.Defeat -> Line(
            when (e.reason) {
                DefeatReason.REATOR -> "O reator explodiu. A Avalon foi destruída."
                DefeatReason.CASCO -> "O casco cedeu. A Avalon foi destruída."
            },
            Priority.CRITICAL, 2
        )
    }

    private fun pick(rng: Random, vararg options: String): String = options[rng.nextInt(options.size)]
}
