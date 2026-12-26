package br.com.jhonatan.avalon.model

/** Os 8 sistemas da Avalon que podem falhar em cadeia. */
enum class SystemId(val rotulo: String, val curto: String) {
    ENERGIA("conduíte de energia", "Energia"),
    GRAVIDADE("anel de gravidade", "Gravidade"),
    SUPORTE_VIDA("suporte de vida", "Vida"),
    NAVEGACAO("computador de navegação", "Navegação"),
    REATOR("válvula do reator", "Reator"),
    ESCUDO("emissor do escudo", "Escudo"),
    COMUNICACOES("antena de comunicações", "Comunic."),
    CAPSULAS("cápsula de hibernação", "Cápsula")
}

/** Os 3 tipos de minigame de reparo. */
enum class MinigameKind { CIRCUITOS, PULSO, PRESSAO }

enum class Phase { MENU, JOGANDO, PAUSADO, EXPLODINDO, FIM }

enum class DefeatReason { CASCO, REATOR }

/** As 5 baterias do banco de carga (liberado na 4ª rotação). */
enum class BatteryId(
    val nome: String,
    val capacidade: Float,
    val recarga: Float,
    val inicial: Float
) {
    ION("Bateria de íon", 40f, 0.35f, 40f),
    PLASMA("Célula de plasma", 30f, 1.1f, 20f),
    QUANTICA("Bateria quântica", 60f, 0.12f, 60f),
    CAPACITOR("Capacitor de emergência", 25f, 0.45f, 25f),
    SOLAR("Bateria solar", 35f, 0.8f, 20f)
}

enum class UpgradeCategory(val rotulo: String) { ESCUDO("Escudo"), NAVE("Nave"), REATOR("Reator") }

/** Os 12 upgrades, comprados com créditos de engenharia. */
enum class UpgradeId(
    val categoria: UpgradeCategory,
    val custo: Int,
    val nome: String,
    val descricao: String
) {
    ESCUDO_DUPLO(UpgradeCategory.ESCUDO, 2, "Escudo duplo", "cada meteoro tira 25 por cento menos do escudo"),
    ESCUDO_REGEN(UpgradeCategory.ESCUDO, 3, "Escudo regenerativo", "o escudo se regenera quase o dobro mais rápido"),
    ESCUDO_PLASMA(UpgradeCategory.ESCUDO, 4, "Escudo de plasma", "meteoros grandes causam menos da metade do dano e quase nada atravessa"),
    MATRIZ(UpgradeCategory.ESCUDO, 5, "Matriz de escudo", "a regeneração gasta 40 por cento menos energia e o aglomerado atrapalha menos"),
    CASCO(UpgradeCategory.NAVE, 2, "Casco reforçado", "o que atravessa o escudo machuca metade e o casco desgasta menos"),
    DRONES(UpgradeCategory.NAVE, 4, "Drones de reparo", "a cada vinte segundos um drone conserta um ponto vermelho sozinho"),
    SENSORES(UpgradeCategory.NAVE, 2, "Sensores", "avisam antes da chuva e a chuva drena 20 por cento menos das baterias"),
    PROPULSOR(UpgradeCategory.NAVE, 3, "Propulsor iônico", "um em cada quatro meteoros é desviado sem causar dano"),
    FUSAO(UpgradeCategory.REATOR, 3, "Núcleo de fusão", "mais energia e as baterias recarregam 30 por cento mais rápido"),
    DISSIPADOR(UpgradeCategory.REATOR, 2, "Dissipador", "o reator esquenta bem menos e resfria mais rápido"),
    INJETOR(UpgradeCategory.REATOR, 3, "Injetor", "ativo: dobra energia e recarga das baterias por dezoito segundos"),
    NUCLEO_QUANTICO(UpgradeCategory.REATOR, 5, "Núcleo quântico", "ativo: energia infinita e escudo reforçado por dezesseis segundos");

    val ativo: Boolean get() = this == INJETOR || this == NUCLEO_QUANTICO
    val bit: Int get() = 1 shl ordinal
}

enum class CreditReason { ROTACAO, REPARO, AGLOMERADO, VENTILACAO, SINAL }

enum class ChargeAction {
    ESCUDO, REPARO, ECONOMIA_ON, ECONOMIA_OFF, CAPACITOR_AUTO, CAPACITOR_MANUAL, INJETOR, QUANTICO
}

/** Ponto vermelho de manutenção, como a interface enxerga. */
data class MaintInfo(val id: Int, val system: SystemId, val severity: Int)

/** Uma linha do registro de eventos da IA de bordo. level: 0 normal, 1 aviso, 2 crítico, 3 bom, 4 história. */
data class LogLine(val id: Long, val time: String, val text: String, val level: Int)

/** Tudo o que o motor avisa para o resto do app (a IA de bordo, o som, a vibração). */
sealed class GameEvent {
    data class ShowerStart(val level: Int, val rotation: Int) : GameEvent()
    data class ShowerEnd(val level: Int, val shield: Int) : GameEvent()
    data class Impact(val strong: Boolean) : GameEvent()
    data object ClusterEnter : GameEvent()
    data object ClusterExit : GameEvent()
    data class ShieldMark(val percent: Int, val falling: Boolean) : GameEvent()
    data object ReactorHot : GameEvent()
    data object ReactorCritical : GameEvent()
    data object EnergyDepleted : GameEvent()
    data class MaintSpawned(val system: SystemId, val severity: Int, val first: Boolean) : GameEvent()
    data class MaintWorse(val system: SystemId) : GameEvent()
    data class RepairDone(val system: SystemId, val remaining: Int) : GameEvent()
    data class RepairFailed(val system: SystemId) : GameEvent()
    data object VentUsed : GameEvent()
    data object VentDenied : GameEvent()
    data class Milestone(val minutes: Int) : GameEvent()
    data class Defeat(val reason: DefeatReason) : GameEvent()

    // ---- baterias, créditos e upgrades
    data class BatteryUnlocked(val credits: Int) : GameEvent()
    data class BankDrained(val lost: Int, val percent: Int, val first: Boolean) : GameEvent()
    data class BatteryCritical(val percent: Int) : GameEvent()
    data class ChargeUsed(val action: ChargeAction, val ok: Boolean, val system: SystemId? = null) : GameEvent()
    data class CreditsAwarded(val amount: Int, val reason: CreditReason, val show: Boolean) : GameEvent()
    data class UpgradeBought(val id: UpgradeId) : GameEvent()
    data class UpgradeDenied(val id: UpgradeId, val locked: Boolean) : GameEvent()
    data class DroneRepaired(val system: SystemId) : GameEvent()
    data class SensorWarning(val rotation: Int) : GameEvent()

    // ---- história e eventos aleatórios
    /** kind 0 = registro de bordo (index = ordem), kind 1 = mensagem gravada de uma cápsula. */
    data class Story(val kind: Int, val index: Int) : GameEvent()
    data class FlareStart(val solar: Boolean) : GameEvent()
    data object FlareEnd : GameEvent()
    data object SignalDetected : GameEvent()
    data class SignalResult(val ok: Boolean, val bank: Boolean) : GameEvent()
    data object SignalLost : GameEvent()
    data object GlitchStart : GameEvent()
    data object GlitchEnd : GameEvent()
}

/** Retrato imutável da partida, publicado ~15x por segundo para a interface (StateFlow). */
data class GameState(
    val phase: Phase = Phase.MENU,
    val hasSave: Boolean = false,
    val elapsed: Float = 0f,
    val shield: Float = 100f,
    val energy: Float = 100f,
    val heat: Float = 0f,
    val hull: Float = 100f,
    val demand: Int = 5,
    val demandTrend: Int = 0,
    val shieldTrend: Int = 0,
    val regenerating: Boolean = false,
    val rotations: Int = 0,
    val rotationProgress: Float = 0f,
    val showerLevel: Int = 0,
    val showerActive: Boolean = false,
    val clusterActive: Boolean = false,
    val clusterEnv: Float = 0f,
    val ventReady: Float = 1f,
    val canVent: Boolean = true,
    val points: List<MaintInfo> = emptyList(),
    val score: Int = 0,
    val repairs: Int = 0,
    val showersResisted: Int = 0,
    val bestScore: Int = 0,
    val bestTime: Int = 0,
    val newRecord: Boolean = false,
    val log: List<LogLine> = emptyList(),
    val muted: Boolean = false,
    val defeat: DefeatReason? = null,
    // ---- baterias e upgrades
    val battUnlocked: Boolean = false,
    val battCharge: List<Float> = BatteryId.values().map { it.inicial },
    val battFrac: Float = 1f,
    val spendable: Float = 0f,
    val bankPrompt: Boolean = false,
    val economy: Boolean = false,
    val credits: Int = 0,
    val upgradeBits: Int = 0,
    val injetorActive: Float = 0f,
    val injetorCooldown: Float = 0f,
    val quanticoActive: Float = 0f,
    val quanticoCooldown: Float = 0f,
    val capacitorReady: Boolean = false,
    // ---- eventos aleatórios (segundos restantes; 0 = nenhum) e estado dos sistemas
    val flare: Float = 0f,
    val signalLeft: Float = 0f,
    val glitch: Float = 0f,
    val podsOk: Int = 0,
    /** Gravidade (1 a 3) da falha ativa de cada sistema, na ordem de SystemId; 0 = operacional. */
    val systemSeverity: List<Int> = List(8) { 0 }
)
