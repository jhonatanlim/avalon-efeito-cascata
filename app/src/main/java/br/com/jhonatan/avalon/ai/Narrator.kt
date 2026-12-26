package br.com.jhonatan.avalon.ai

import br.com.jhonatan.avalon.model.ChargeAction
import br.com.jhonatan.avalon.model.CreditReason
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
    val speak: Boolean = true,
    /** Falas do mesmo grupo se substituem na fila (só a mais recente vale). */
    val group: String? = null,
    /** Validade da fala na fila, em ms (0 = padrão da prioridade). */
    val ttlMs: Long = 0L,
    /** Dado o escudo atual, diz se a fala já ficou velha demais para ser dita. */
    val staleIf: ((Float) -> Boolean)? = null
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
        // (e, quando está SUBINDO, a fala diz "subindo": nunca "caindo")
        is GameEvent.ShieldMark -> shieldLine(e)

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

        // ---------------------------------------------------------- baterias e upgrades
        is GameEvent.BatteryUnlocked -> Line(
            "Quarta rotação. A chuva ficou forte de verdade, então liberei o banco de baterias e os " +
                "upgrades de escudo, nave e reator. Cada chuva vai drenar as baterias: você escolhe se " +
                "gasta a carga no escudo, no reparo ou guarda pra próxima rotação. " +
                "Você tem ${creditos(e.credits)} de engenharia pra instalar upgrades.",
            Priority.HIGH, 3
        )

        is GameEvent.BankDrained -> Line(
            if (e.first) "A chuva drenou ${e.lost} de carga das baterias: restam ${e.percent} por cento."
            else "A chuva drenou ${e.lost} de carga das baterias: restam ${e.percent} por cento. " +
                "Escolha: gastar no escudo, no reparo ou guardar pra próxima rotação.",
            Priority.NORMAL, if (e.percent < 25) 2 else 1, speak = !e.first
        )

        is GameEvent.BatteryCritical -> Line(
            "Alerta. Baterias em estado crítico, ${e.percent} por cento de carga. " +
                "Guardem carga ou a próxima chuva derruba o escudo.",
            Priority.HIGH, 2
        )

        is GameEvent.ChargeUsed -> chargeLine(e)

        is GameEvent.CreditsAwarded -> if (!e.show) null else Line(
            "+${creditos(e.amount)} de engenharia — " + when (e.reason) {
                CreditReason.ROTACAO -> "rotação completa."
                CreditReason.REPARO -> "reparo concluído."
                CreditReason.AGLOMERADO -> "aglomerado atravessado."
                CreditReason.VENTILACAO -> "reator ventilado."
            },
            Priority.NORMAL, 3, speak = false
        )

        is GameEvent.UpgradeBought -> Line(
            "Upgrade instalado: ${e.id.nome}. ${e.id.descricao.replaceFirstChar { it.uppercase() }}.",
            Priority.HIGH, 3
        )

        is GameEvent.UpgradeDenied -> Line(
            if (e.locked) "Upgrades liberam na quarta rotação."
            else "Créditos insuficientes pra ${e.id.nome}. Sobreviva a mais rotações ou conserte pontos vermelhos.",
            Priority.NORMAL, 1
        )

        is GameEvent.DroneRepaired -> Line(
            "O drone de reparo concluiu um conserto sozinho: ${e.system.rotulo}.",
            Priority.NORMAL, 3
        )

        is GameEvent.SensorWarning -> Line(
            "Sensores: chuva de meteoros se aproximando na rotação ${e.rotation}. " +
                "Preparem o escudo e decidam a carga das baterias.",
            Priority.HIGH, 1
        )
    }

    private fun shieldWords(percent: Int): String? = when (percent) {
        90 -> "noventa"
        50 -> "cinquenta"
        10 -> "dez"
        else -> null
    }

    private fun shieldLine(e: GameEvent.ShieldMark): Line? {
        if (e.percent == 100) {
            return Line(
                "Escudo em cem por cento", Priority.HIGH, 3,
                group = "escudo", ttlMs = SHIELD_TTL, staleIf = { s -> s < 92f }
            )
        }
        val words = shieldWords(e.percent) ?: return null
        val p = e.percent.toFloat()
        return if (e.falling) {
            Line(
                "Escudo em $words por cento, caindo",
                if (e.percent == 10) Priority.CRITICAL else Priority.HIGH,
                if (e.percent == 10) 2 else 1,
                group = "escudo", ttlMs = SHIELD_TTL, staleIf = { s -> s > p + 8f }
            )
        } else {
            Line(
                "Escudo em $words por cento, subindo", Priority.HIGH, 3,
                group = "escudo", ttlMs = SHIELD_TTL, staleIf = { s -> s < p - 8f }
            )
        }
    }

    /** As falas do escudo só valem na hora: depois de poucos segundos o número já mudou. */
    private const val SHIELD_TTL = 3_500L

    private fun creditos(n: Int): String = if (n == 1) "1 crédito" else "$n créditos"

    private fun chargeLine(e: GameEvent.ChargeUsed): Line = when (e.action) {
        ChargeAction.ESCUDO ->
            if (e.ok) Line("Carga das baterias desviada pro escudo. Regeneração acelerada.", Priority.NORMAL, 3)
            else Line("Carga insuficiente nas baterias pra reforçar o escudo.", Priority.NORMAL, 1)

        ChargeAction.REPARO ->
            if (!e.ok) Line("Carga insuficiente nas baterias pra reparar.", Priority.NORMAL, 1)
            else if (e.system != null) Line(
                "Carga das baterias usada no reparo: conserto concluído em ${e.system.rotulo}, sem precisar do minigame.",
                Priority.NORMAL, 3
            ) else Line(
                "Nenhum ponto vermelho. Carga das baterias usada pra reforçar o casco e a energia da nave.",
                Priority.NORMAL, 3
            )

        ChargeAction.ECONOMIA_ON -> Line(
            "Guardando a carga pra próxima rotação. Modo economia ligado: as baterias recarregam " +
                "60 por cento mais rápido até a próxima chuva.",
            Priority.NORMAL, 3
        )

        ChargeAction.ECONOMIA_OFF -> Line("Modo economia desligado. Carga liberada pra gastar.", Priority.NORMAL, 0)

        ChargeAction.CAPACITOR_AUTO -> Line(
            "Escudo quase caindo: o capacitor de emergência descarregou sozinho e segurou a proa.",
            Priority.HIGH, 3
        )

        ChargeAction.CAPACITOR_MANUAL ->
            if (e.ok) Line("Capacitor de emergência disparado na mão: descarga instantânea no escudo.", Priority.NORMAL, 3)
            else Line("O capacitor ainda não tem carga suficiente.", Priority.NORMAL, 1)

        ChargeAction.INJETOR ->
            if (e.ok) Line(
                "Injetor ativado: energia dobrada e baterias carregando o dobro por dezoito segundos. " +
                    "Atenção, o reator vai esquentar muito.",
                Priority.HIGH, 1
            ) else Line("O injetor ainda está recarregando.", Priority.NORMAL, 1)

        ChargeAction.QUANTICO ->
            if (e.ok) Line(
                "Núcleo quântico ativado: energia infinita e escudo reforçado por dezesseis segundos. " +
                    "O banco de baterias fica intacto nesse período.",
                Priority.HIGH, 3
            ) else Line("O núcleo quântico ainda está recarregando.", Priority.NORMAL, 1)
    }

    private fun pick(rng: Random, vararg options: String): String = options[rng.nextInt(options.size)]
}
