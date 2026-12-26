package br.com.jhonatan.avalon.ai

import br.com.jhonatan.avalon.model.ChargeAction
import br.com.jhonatan.avalon.model.CreditReason
import br.com.jhonatan.avalon.model.DefeatReason
import br.com.jhonatan.avalon.model.GameEvent
import kotlin.random.Random

/** Prioridade da fala. CRITICAL interrompe a fala em andamento; as outras esperam a vez. */
enum class Priority { NORMAL, HIGH, CRITICAL }

/**
 * Humor da IA de bordo: muda o texto de algumas falas e o jeito de falar (velocidade e tom da voz).
 * CALMA é o padrão; TENSA quando a nave está em perigo; ALIVIADA logo depois de uma boa notícia.
 */
enum class Mood(val rate: Float, val pitch: Float) {
    CALMA(1.05f, 0.90f),
    TENSA(1.20f, 1.00f),
    ALIVIADA(0.97f, 0.93f);

    companion object {
        /** Com histerese: quem já está tenso só relaxa abaixo de 0.5, para o humor não ficar pulando. */
        fun of(tension: Float, relief: Boolean, current: Mood): Mood = when {
            tension >= (if (current == TENSA) 0.50f else 0.62f) -> TENSA
            relief -> ALIVIADA
            else -> CALMA
        }
    }
}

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

    fun narrate(e: GameEvent, rng: Random = Random.Default, mood: Mood = Mood.CALMA): Line? = when (e) {
        is GameEvent.Impact -> null

        is GameEvent.ShowerStart -> Line(
            when (mood) {
                Mood.CALMA ->
                    "Rotação ${e.rotation} completa. Chuva de meteoros, força ${e.level}. Preparar para o impacto."
                Mood.TENSA ->
                    "Rotação ${e.rotation}. Chuva de meteoros, força ${e.level}, e já estamos no limite. Segurem firme!"
                Mood.ALIVIADA ->
                    "Rotação ${e.rotation} completa. Nova chuva, força ${e.level}. Estamos de pé, vamos de novo."
            },
            Priority.HIGH, 1
        )

        is GameEvent.ShowerEnd -> Line(
            when {
                e.shield >= 100 -> "Chuva de meteoros encerrada. Escudo intacto."
                mood == Mood.TENSA -> "A chuva passou, mas o escudo está ferido. Regenerando o mais rápido que dá."
                mood == Mood.ALIVIADA -> "Passou! Chuva encerrada. Podem respirar: o escudo já está voltando."
                else -> "Chuva de meteoros encerrada. Iniciando a regeneração do escudo."
            },
            Priority.NORMAL, 3
        )

        GameEvent.ClusterEnter -> Line(
            "Atenção: entrando no aglomerado energético. A energia da nave está sendo sugada.",
            Priority.HIGH, 2
        )

        GameEvent.ClusterExit -> Line(
            if (mood == Mood.ALIVIADA) "Saímos do aglomerado energético. Pronto, a energia está voltando."
            else "Saímos do aglomerado energético. Energia estabilizando.",
            Priority.NORMAL, 3
        )

        // Falas obrigatórias do escudo, exatamente como pedido.
        // (e, quando está SUBINDO, a fala diz "subindo": nunca "caindo")
        is GameEvent.ShieldMark -> shieldLine(e)

        GameEvent.ReactorHot -> Line(
            if (mood == Mood.TENSA) "Reator esquentando de novo! Ventile o núcleo agora, engenheiro."
            else "Alerta: reator superaquecendo. Ventile o núcleo.",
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
            if (mood == Mood.TENSA) pick(
                rng,
                "Outra falha! ${e.system.rotulo.replaceFirstChar { it.uppercase() }}.",
                "Mais uma: ${e.system.rotulo}. A cascata não para.",
                "Falha em cascata, de novo: ${e.system.rotulo}."
            ) else pick(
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
            when {
                e.remaining == 0 && mood == Mood.ALIVIADA ->
                    "Conserto concluído: ${e.system.rotulo}. Todos os sistemas estáveis. Bom trabalho, engenheiro."
                e.remaining == 0 -> "Conserto concluído: ${e.system.rotulo}. Todos os sistemas estáveis."
                mood == Mood.TENSA -> "Conserto concluído: ${e.system.rotulo}. Próximo, rápido!"
                else -> "Conserto concluído: ${e.system.rotulo}."
            },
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
            when (mood) {
                Mood.TENSA -> "${e.minutes} minutos de sobrevivência. Ainda de pé, mas ninguém relaxa."
                Mood.ALIVIADA -> "${e.minutes} minutos de sobrevivência. A nave está respirando melhor."
                Mood.CALMA -> "${e.minutes} minutos de sobrevivência. Continue assim, engenheiro."
            },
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
                CreditReason.SINAL -> "sinal respondido."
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

        // ---------------------------------------------------------- história e eventos aleatórios
        is GameEvent.Story -> storyLine(e)

        is GameEvent.FlareStart -> Line(
            "Alerta: erupção solar. O reator vai esquentar e o escudo regenera mais devagar por alguns segundos." +
                (if (e.solar) " Em compensação, a bateria solar carrega três vezes mais rápido." else ""),
            Priority.HIGH, 1
        )

        GameEvent.FlareEnd -> Line("Erupção solar encerrada. O reator volta ao normal.", Priority.NORMAL, 3)

        GameEvent.SignalDetected -> Line(
            "Sinal de uma nave à deriva captado. Toque no botão SINAL para responder em doze segundos. " +
                "Pode ser salvamento, ou pode ser um eco falso.",
            Priority.HIGH, 1
        )

        is GameEvent.SignalResult -> if (e.ok) Line(
            "Contato estabelecido! Salvamos suprimentos da nave à deriva: mais dois créditos de engenharia" +
                (if (e.bank) " e carga extra nas baterias." else "."),
            Priority.HIGH, 3
        ) else Line(
            "Era um eco falso. Responder custou energia e esquentou o reator.",
            Priority.HIGH, 2
        )

        GameEvent.SignalLost -> Line("O sinal se perdeu. Talvez fosse só um eco.", Priority.NORMAL, 0)

        GameEvent.GlitchStart -> Line(
            "Falha nos sensores: as leituras das barras estão instáveis por alguns segundos. " +
                "Confie no holograma, não nos números.",
            Priority.HIGH, 1
        )

        GameEvent.GlitchEnd -> Line("Sensores recalibrados. Leituras confiáveis de novo.", Priority.NORMAL, 3)
    }

    // ---------------------------------------------------------- história: textos originais
    private val LOGS = arrayOf(
        "Registro de bordo. A travessia segue, e milhares de passageiros dormem confiando em nós.",
        "Registro de bordo. Cada rotação é um dia a menos até o destino. Parece pouco, mas é o que nos mantém vivos.",
        "Registro de bordo. O casco guarda as marcas de todas as chuvas. A Avalon aguenta mais do que parece.",
        "Registro de bordo. Os sistemas de hibernação continuam estáveis. Lá dentro, ninguém sabe o que enfrentamos.",
        "Registro de bordo. A poeira desta região do espaço é mais densa que o previsto. Os mapas estavam errados.",
        "Registro de bordo. Eu nunca me canso, mas entendo por que você precisa de pausas, engenheiro. Respire.",
        "Registro de bordo. Se esta nave chegar ao destino, será por causa de cada conserto que você fez.",
        "Registro de bordo. O destino ainda está longe demais para ser visto, mas perto o bastante para continuar.",
        "Registro de bordo. Faz tempo que passamos por tanta coisa sem perder o rumo. Orgulho é a palavra, se eu pudesse usá-la."
    )

    private val PODS = arrayOf(
        214 to "Mãe, quando eu acordar, o primeiro café é por minha conta.",
        1032 to "Se alguém estiver ouvindo: eu não tenho medo de dormir.",
        87 to "Deixei um bilhete pra mim mesmo. Lembre-se de por que viemos.",
        2210 to "Quando chegarmos, quero plantar uma árvore. Qualquer uma, mas com raiz.",
        455 to "Vovô, a casa nova vai ter varanda, prometo.",
        3071 to "Obrigado, tripulação. Durmam também, quando der.",
        918 to "Meu filho está na cápsula ao lado. Se algo der errado, cuidem primeiro dele.",
        140 to "Tenho uma playlist inteira esperando pelo destino. Alguém me avisa quando chegar?",
        2764 to "Fiz as malas pensando em tudo, menos na saudade.",
        601 to "Se a viagem for longa, que o sonho seja bom.",
        1888 to "Pedi pra ser acordado só no fim. Pelo visto, confiei nas pessoas certas.",
        356 to "Dizem que o espaço é frio, mas aqui dentro tem gente torcendo por vocês."
    )

    private fun storyLine(e: GameEvent.Story): Line {
        val text = if (e.kind == 0) {
            LOGS[e.index.coerceIn(0, LOGS.size - 1)]
        } else {
            val (num, msg) = PODS[e.index.coerceIn(0, PODS.size - 1)]
            "Mensagem gravada, cápsula $num: $msg"
        }
        return Line(text, Priority.NORMAL, 4, group = "historia", ttlMs = 9_000L)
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
