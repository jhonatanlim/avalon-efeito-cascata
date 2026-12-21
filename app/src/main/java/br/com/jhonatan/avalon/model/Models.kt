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

/** Ponto vermelho de manutenção, como a interface enxerga. */
data class MaintInfo(val id: Int, val system: SystemId, val severity: Int)

/** Uma linha do registro de eventos da IA de bordo. level: 0 normal, 1 aviso, 2 crítico, 3 bom. */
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
    val defeat: DefeatReason? = null
)
