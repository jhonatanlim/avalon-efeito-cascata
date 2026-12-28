package br.com.jhonatan.avalon.ai

import br.com.jhonatan.avalon.model.ChargeAction
import br.com.jhonatan.avalon.model.CreditReason
import br.com.jhonatan.avalon.model.DefeatReason
import br.com.jhonatan.avalon.model.GameEvent
import br.com.jhonatan.avalon.model.SystemId
import br.com.jhonatan.avalon.model.UpgradeId
import kotlin.random.Random

/** Prioridade da fala. CRITICAL interrompe a fala em andamento; as outras esperam a vez. */
enum class Priority { NORMAL, HIGH, CRITICAL }

/**
 * Humor da IA de bordo: muda o texto de algumas falas e o jeito de falar (velocidade e tom da voz).
 * CALMA é o padrão; TENSA quando a nave está em perigo; ALIVIADA logo depois de uma boa notícia.
 */
enum class Mood(
    /** Velocidade e tom da voz do sistema (TextToSpeech). */
    val rate: Float,
    val pitch: Float,
    /** Mudança suave de velocidade e tom ao tocar a voz da nuvem (ela já vem no estilo do humor). */
    val cloudSpeed: Float,
    val cloudPitch: Float
) {
    CALMA(1.05f, 0.90f, 1.00f, 1.00f),
    TENSA(1.20f, 1.00f, 1.08f, 1.03f),
    ALIVIADA(0.97f, 0.93f, 0.95f, 0.99f);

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
                    "Rotação ${e.rotation} completa. Vem chuva de meteoros, força ${e.level}. Segura firme, engenheiro."
                Mood.TENSA ->
                    "Rotação ${e.rotation}! Chuva de meteoros, força ${e.level}, e a gente já tá no limite. Segura firme!"
                Mood.ALIVIADA ->
                    "Rotação ${e.rotation} completa. Vem mais uma chuva, força ${e.level}. A gente tá de pé, bora de novo."
            },
            Priority.HIGH, 1
        )

        is GameEvent.ShowerEnd -> Line(
            when {
                e.shield >= 100 -> "A chuva acabou e o escudo tá intacto. Boa!"
                mood == Mood.TENSA -> "A chuva passou, mas o escudo tá machucado. Tô regenerando o mais rápido que dá."
                mood == Mood.ALIVIADA -> "Passou! A chuva acabou. Pode respirar, o escudo já tá voltando."
                else -> "A chuva acabou. Já tô regenerando o escudo."
            },
            Priority.NORMAL, 3
        )

        GameEvent.ClusterEnter -> Line(
            "Atenção, a gente tá entrando no aglomerado de energia. Ele vai sugar a energia da nave.",
            Priority.HIGH, 2
        )

        GameEvent.ClusterExit -> Line(
            if (mood == Mood.ALIVIADA) "Saímos do aglomerado! A energia já tá voltando."
            else "Saímos do aglomerado. A energia tá se estabilizando.",
            Priority.NORMAL, 3
        )

        // Falas obrigatórias do escudo, exatamente como pedido.
        // (e, quando está SUBINDO, a fala diz "subindo": nunca "caindo")
        is GameEvent.ShieldMark -> shieldLine(e)

        GameEvent.ReactorHot -> Line(
            if (mood == Mood.TENSA) "O reator tá esquentando de novo! Ventila o núcleo agora, engenheiro!"
            else "Cuidado, o reator tá esquentando demais. Dá uma ventilada no núcleo.",
            Priority.HIGH, 1
        )

        GameEvent.ReactorCritical -> Line(
            "Alerta crítico! O reator tá no limite. Resfria agora!",
            Priority.CRITICAL, 2
        )

        GameEvent.EnergyDepleted -> Line(
            "Acabou a energia! Os sistemas tão em risco.",
            Priority.HIGH, 2
        )

        is GameEvent.MaintSpawned -> if (e.first) Line(
            "Achei um ponto de manutenção: ${e.system.rotulo}. Toca no ponto vermelho no holograma.",
            Priority.HIGH, 1
        ) else Line(
            if (mood == Mood.TENSA) pick(
                rng,
                "Outra falha! ${e.system.rotulo.replaceFirstChar { it.uppercase() }}.",
                "Mais uma: ${e.system.rotulo}. A cascata não para!",
                "De novo, falha em cascata: ${e.system.rotulo}."
            ) else pick(
                rng,
                "Novo ponto de manutenção: ${e.system.rotulo}.",
                "Detectei uma falha: ${e.system.rotulo}.",
                "Olha, falha em cascata: ${e.system.rotulo}."
            ),
            if (e.severity >= 3) Priority.HIGH else Priority.NORMAL, if (e.severity >= 3) 2 else 1
        )

        is GameEvent.MaintWorse -> Line(
            "Essa falha piorou: ${e.system.rotulo}.",
            Priority.NORMAL, 1
        )

        is GameEvent.RepairDone -> Line(
            when {
                e.remaining == 0 && mood == Mood.ALIVIADA ->
                    "Conserto feito: ${e.system.rotulo}. Tá tudo estável de novo. Bom trabalho, engenheiro!"
                e.remaining == 0 -> "Conserto feito: ${e.system.rotulo}. Todos os sistemas estáveis."
                mood == Mood.TENSA -> "Conserto feito: ${e.system.rotulo}. Próximo, rápido!"
                else -> "Conserto feito: ${e.system.rotulo}."
            },
            Priority.NORMAL, 3
        )

        is GameEvent.RepairFailed -> Line(
            "O reparo não deu certo, e o sistema piorou: ${e.system.rotulo}.",
            Priority.NORMAL, 1
        )

        GameEvent.VentUsed -> Line("Ventilando o reator.", Priority.NORMAL, 0, speak = false)

        GameEvent.VentDenied -> Line(
            "Sem energia pra ventilar o reator!",
            Priority.HIGH, 2
        )

        is GameEvent.Milestone -> Line(
            when (mood) {
                Mood.TENSA -> "${e.minutes} minutos de sobrevivência. Ainda de pé, mas ninguém relaxa."
                Mood.ALIVIADA -> "${e.minutes} minutos! A nave tá respirando melhor."
                Mood.CALMA -> "${e.minutes} minutos de sobrevivência. Tá indo bem, engenheiro."
            },
            Priority.NORMAL, 3
        )

        is GameEvent.Defeat -> Line(
            when (e.reason) {
                DefeatReason.REATOR -> "O reator explodiu. A gente perdeu a Avalon."
                DefeatReason.CASCO -> "O casco cedeu. A gente perdeu a Avalon."
            },
            Priority.CRITICAL, 2
        )

        // ---------------------------------------------------------- baterias e upgrades
        is GameEvent.BatteryUnlocked -> Line(
            "Quarta rotação, e agora a chuva é pra valer. Liberei o banco de baterias e os " +
                "upgrades de escudo, nave e reator. Cada chuva vai drenar as baterias: você decide se " +
                "gasta a carga no escudo, no reparo ou guarda pra próxima rotação. " +
                "Você tem ${creditos(e.credits)} de engenharia pra instalar upgrades.",
            Priority.HIGH, 3
        )

        is GameEvent.BankDrained -> Line(
            if (e.first) "A chuva drenou ${e.lost} de carga das baterias. Restam ${e.percent} por cento."
            else "A chuva drenou ${e.lost} de carga das baterias. Restam ${e.percent} por cento. " +
                "Escolhe: gastar no escudo, no reparo ou guardar pra próxima rotação.",
            Priority.NORMAL, if (e.percent < 25) 2 else 1, speak = !e.first
        )

        is GameEvent.BatteryCritical -> Line(
            "Cuidado! As baterias tão no crítico, ${e.percent} por cento de carga. " +
                "Guarda carga, senão a próxima chuva derruba o escudo.",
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
            if (e.locked) "Os upgrades só liberam na quarta rotação."
            else "Faltam créditos pra ${e.id.nome}. Sobrevive a mais rotações ou conserta uns pontos vermelhos.",
            Priority.NORMAL, 1
        )

        is GameEvent.DroneRepaired -> Line(
            "O drone de reparo resolveu um conserto sozinho: ${e.system.rotulo}.",
            Priority.NORMAL, 3
        )

        is GameEvent.SensorWarning -> Line(
            "Os sensores tão avisando: vem chuva de meteoros na rotação ${e.rotation}. " +
                "Prepara o escudo e decide o que fazer com a carga das baterias.",
            Priority.HIGH, 1
        )

        // ---------------------------------------------------------- história e eventos aleatórios
        is GameEvent.Story -> storyLine(e)

        is GameEvent.FlareStart -> Line(
            "Alerta: erupção solar! O reator vai esquentar e o escudo regenera mais devagar por uns instantes." +
                (if (e.solar) " Em compensação, a bateria solar carrega três vezes mais rápido." else ""),
            Priority.HIGH, 1
        )

        GameEvent.FlareEnd -> Line("A erupção solar passou. O reator tá voltando ao normal.", Priority.NORMAL, 3)

        GameEvent.SignalDetected -> Line(
            "Captei o sinal de uma nave à deriva. Toca em SINAL pra responder, você tem doze segundos. " +
                "Pode ser um salvamento, ou só um eco falso.",
            Priority.HIGH, 1
        )

        is GameEvent.SignalResult -> if (e.ok) Line(
            "Contato feito! Pegamos suprimentos da nave à deriva: mais dois créditos de engenharia" +
                (if (e.bank) " e carga extra nas baterias." else "."),
            Priority.HIGH, 3
        ) else Line(
            "Era só um eco falso. Responder gastou energia e esquentou o reator.",
            Priority.HIGH, 2
        )

        GameEvent.SignalLost -> Line("O sinal se perdeu. Talvez fosse só um eco mesmo.", Priority.NORMAL, 0)

        GameEvent.GlitchStart -> Line(
            "Os sensores tão falhando: as barras vão mentir por alguns segundos. " +
                "Confia no holograma, não nos números.",
            Priority.HIGH, 1
        )

        GameEvent.GlitchEnd -> Line("Sensores recalibrados. Pode confiar nas leituras de novo.", Priority.NORMAL, 3)
    }

    // ---------------------------------------------------------- história: textos originais
    private val LOGS = arrayOf(
        "Registro de bordo. A viagem segue, e milhares de pessoas dormem confiando na gente.",
        "Registro de bordo. Cada rotação é um dia a menos até o destino. Parece pouco, mas é o que mantém a gente vivo.",
        "Registro de bordo. O casco guarda as marcas de cada chuva. A Avalon aguenta mais do que parece.",
        "Registro de bordo. A hibernação segue estável. Lá dentro, ninguém faz ideia do que a gente tá enfrentando.",
        "Registro de bordo. A poeira por aqui é bem mais densa do que o previsto. Os mapas estavam errados.",
        "Registro de bordo. Eu nunca me canso, mas entendo que você precise de pausas, engenheiro. Respira um pouco.",
        "Registro de bordo. Se esta nave chegar ao destino, vai ser por causa de cada conserto que você fez.",
        "Registro de bordo. O destino ainda tá longe demais pra ver, mas perto o bastante pra gente continuar.",
        "Registro de bordo. Faz tempo que a gente passa por tanta coisa sem perder o rumo. Se eu pudesse sentir orgulho, seria isso."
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
            if (e.ok) Line("Desviei a carga das baterias pro escudo. Regeneração acelerada.", Priority.NORMAL, 3)
            else Line("Não tem carga suficiente nas baterias pra reforçar o escudo.", Priority.NORMAL, 1)

        ChargeAction.REPARO ->
            if (!e.ok) Line("Não tem carga suficiente nas baterias pra reparar.", Priority.NORMAL, 1)
            else if (e.system != null) Line(
                "Usei a carga das baterias no reparo: conserto feito em ${e.system.rotulo}, sem precisar do minigame.",
                Priority.NORMAL, 3
            ) else Line(
                "Nenhum ponto vermelho. Usei a carga pra reforçar o casco e a energia da nave.",
                Priority.NORMAL, 3
            )

        ChargeAction.ECONOMIA_ON -> Line(
            "Guardando a carga pra próxima rotação. Modo economia ligado: as baterias recarregam " +
                "60 por cento mais rápido até a próxima chuva.",
            Priority.NORMAL, 3
        )

        ChargeAction.ECONOMIA_OFF -> Line("Modo economia desligado. Carga liberada pra gastar.", Priority.NORMAL, 0)

        ChargeAction.CAPACITOR_AUTO -> Line(
            "Quase que o escudo cai! O capacitor de emergência descarregou sozinho e segurou a proa.",
            Priority.HIGH, 3
        )

        ChargeAction.CAPACITOR_MANUAL ->
            if (e.ok) Line("Capacitor de emergência disparado: descarga instantânea no escudo.", Priority.NORMAL, 3)
            else Line("O capacitor ainda não tem carga suficiente.", Priority.NORMAL, 1)

        ChargeAction.INJETOR ->
            if (e.ok) Line(
                "Injetor ligado: energia dobrada e baterias carregando o dobro por dezoito segundos. " +
                    "Cuidado, o reator vai esquentar muito.",
                Priority.HIGH, 1
            ) else Line("O injetor ainda tá recarregando.", Priority.NORMAL, 1)

        ChargeAction.QUANTICO ->
            if (e.ok) Line(
                "Núcleo quântico ligado: energia infinita e escudo reforçado por dezesseis segundos. " +
                    "As baterias ficam intactas nesse tempo.",
                Priority.HIGH, 3
            ) else Line("O núcleo quântico ainda tá recarregando.", Priority.NORMAL, 1)
    }

    private fun pick(rng: Random, vararg options: String): String = options[rng.nextInt(options.size)]

    // ---------------------------------------------------------- falas fixas para baixar no celular
    /**
     * As falas que se repetem e vale a pena deixar prontas no aparelho (o botão "baixar falas" da voz da nuvem),
     * na ordem de importância: escudo, alertas, eventos aleatórios, chuvas, história, manutenção e o resto.
     * Gerada a partir do próprio [narrate], então os textos são exatamente os que o jogo vai falar.
     * Falas que não mudam com o humor entram só no estilo calmo (nos outros humores a voz calma é reaproveitada).
     * Com [sections] = 4 vêm só as essenciais (escudo, alertas, eventos aleatórios e chuvas).
     */
    fun packLines(sections: Int = 7): List<PackLine> {
        val out = LinkedHashMap<String, PackLine>()
        val all = Mood.values().toList()

        fun add(e: GameEvent, seeds: Int = 1, alsoTense: Boolean = false) {
            val byMood = ArrayList<Pair<Mood, Line>>()
            for (m in all) for (sd in 0 until seeds) {
                val l = narrate(e, Random(sd), m) ?: continue
                if (l.speak) byMood.add(m to l)
            }
            if (byMood.isEmpty()) return
            val agnostic = byMood.map { it.second.text }.toSet().size == byMood.size / all.size &&
                byMood.all { (m, l) -> byMood.any { it.second.text == l.text && it.first != m } }
            for ((m, l) in byMood) {
                val moodForStyle = if (agnostic && !(alsoTense && m == Mood.TENSA)) Mood.CALMA else m
                if (agnostic && m != Mood.CALMA && !(alsoTense && m == Mood.TENSA)) continue
                val style = VoiceStyle.of(moodForStyle, l.priority)
                out.putIfAbsent(l.text + "|" + style.tag, PackLine(l.text, style))
            }
        }

        // 1. escudo
        add(GameEvent.ShieldMark(100, false))
        for (p in intArrayOf(90, 50, 10)) add(GameEvent.ShieldMark(p, true), alsoTense = true)
        for (p in intArrayOf(90, 50, 10)) add(GameEvent.ShieldMark(p, false))
        // 2. alertas
        add(GameEvent.ReactorCritical)
        add(GameEvent.Defeat(DefeatReason.REATOR))
        add(GameEvent.Defeat(DefeatReason.CASCO))
        add(GameEvent.EnergyDepleted)
        add(GameEvent.VentDenied)
        add(GameEvent.ClusterEnter)
        add(GameEvent.ClusterExit)
        add(GameEvent.ReactorHot)
        // 3. eventos aleatórios
        add(GameEvent.FlareStart(true))
        add(GameEvent.FlareStart(false))
        add(GameEvent.FlareEnd)
        add(GameEvent.SignalDetected)
        add(GameEvent.SignalResult(ok = true, bank = true))
        add(GameEvent.SignalResult(ok = true, bank = false))
        add(GameEvent.SignalResult(ok = false, bank = true))
        add(GameEvent.SignalLost)
        add(GameEvent.GlitchStart)
        add(GameEvent.GlitchEnd)
        // 4. chuvas
        for (r in 1..12) add(GameEvent.ShowerStart(r, r))
        add(GameEvent.ShowerEnd(3, 100))
        add(GameEvent.ShowerEnd(3, 70))
        if (sections < 5) return out.values.toList()
        // 5. história
        for (i in 0 until LOGS.size) add(GameEvent.Story(0, i))
        for (i in 0 until PODS.size) add(GameEvent.Story(1, i))
        // 6. manutenção
        for (s in SystemId.values()) add(GameEvent.MaintSpawned(s, 1, first = true))
        for (s in SystemId.values()) add(GameEvent.MaintSpawned(s, 1, first = false), seeds = 6)
        for (s in SystemId.values()) {
            add(GameEvent.RepairDone(s, 0))
            add(GameEvent.RepairDone(s, 1))
            add(GameEvent.MaintWorse(s))
            add(GameEvent.RepairFailed(s))
            add(GameEvent.DroneRepaired(s))
        }
        // 7. o resto
        for (m in 1..8) add(GameEvent.Milestone(m))
        for (a in ChargeAction.values()) {
            add(GameEvent.ChargeUsed(a, true, SystemId.ENERGIA))
            add(GameEvent.ChargeUsed(a, true, null))
            add(GameEvent.ChargeUsed(a, false, null))
        }
        for (u in UpgradeId.values()) {
            add(GameEvent.UpgradeBought(u))
            add(GameEvent.UpgradeDenied(u, locked = false))
        }
        add(GameEvent.UpgradeDenied(UpgradeId.values()[0], locked = true))
        for (r in 2..10) add(GameEvent.SensorWarning(r))
        return out.values.toList()
    }
}
