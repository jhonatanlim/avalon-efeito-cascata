package br.com.jhonatan.avalon

import android.app.Application
import android.os.SystemClock
import android.view.Choreographer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.com.jhonatan.avalon.ai.BoardAI
import br.com.jhonatan.avalon.ai.Line
import br.com.jhonatan.avalon.ai.Narrator
import br.com.jhonatan.avalon.ai.Priority
import br.com.jhonatan.avalon.audio.GameAudio
import br.com.jhonatan.avalon.data.GameStore
import br.com.jhonatan.avalon.engine.Balance
import br.com.jhonatan.avalon.engine.GameWorld
import br.com.jhonatan.avalon.engine.RepairSession
import br.com.jhonatan.avalon.model.ChargeAction
import br.com.jhonatan.avalon.model.GameEvent
import br.com.jhonatan.avalon.model.GameState
import br.com.jhonatan.avalon.model.UpgradeId
import br.com.jhonatan.avalon.model.LogLine
import br.com.jhonatan.avalon.model.MaintInfo
import br.com.jhonatan.avalon.model.MinigameKind
import br.com.jhonatan.avalon.model.Phase
import br.com.jhonatan.avalon.model.SystemId
import br.com.jhonatan.avalon.model.clock
import br.com.jhonatan.avalon.update.UpdateException
import br.com.jhonatan.avalon.update.UpdateState
import br.com.jhonatan.avalon.update.Updater
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Cola o motor (GameWorld), a IA de bordo, o áudio e a interface.
 *
 *  - O loop do jogo roda no Choreographer (um passo por quadro, ~60 Hz) dentro do viewModelScope.
 *  - A interface recebe um GameState imutável (StateFlow, ~15x/s) para barras, legenda e registro.
 *  - O desenho do holograma lê o GameWorld direto e se redesenha quando [frame] muda.
 *  - Sobrevive à rotação de tela (é um ViewModel) e a pausa ao sair do app grava a partida.
 */
class GameViewModel(app: Application) : AndroidViewModel(app) {

    private val store = GameStore(app)
    private val audio = GameAudio(app)
    private val ai = BoardAI(app)
    private val updater = Updater(app)

    /** Número da compilação instalada e nome da versão (mostrados no menu). */
    val installedBuild: Int = updater.installedBuild()
    val versionName: String = updater.installedVersionName()

    /** Estado do botão de atualização do menu. */
    var update by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set
    private var updateJob: Job? = null
    private var pendingRelease: Updater.Release? = null
    private var pendingApk: File? = null

    /** Mundo da partida em andamento. */
    var world = GameWorld()
        private set

    /** Mundo "de vitrine" para o menu (nunca avança, só gira). */
    private val menuWorld = GameWorld()
    private var menuRoll = 0f

    /** Muda a cada quadro: o Canvas lê isto para saber que precisa redesenhar. */
    val frame = mutableIntStateOf(0)

    /** Loja de upgrades aberta: a simulação fica parada enquanto o jogador escolhe. */
    var shopOpen by mutableStateOf(false)
        private set

    /** Minigame de reparo aberto (null = nenhum). Enquanto houver um, a simulação fica pausada. */
    var repair by mutableStateOf<RepairSession?>(null)
        private set

    private val _state = MutableStateFlow(GameState())
    val state: StateFlow<GameState> = _state.asStateFlow()

    private var phase = Phase.MENU
    private var hasSave = false
    private var muted = false
    private var bestScore = 0
    private var bestTime = 0
    private var newRecord = false
    private var repairCounter = 0

    private val log = ArrayList<LogLine>()
    private var logId = 0L
    private var lastPublish = 0L
    private var lastAutosave = 0f
    private var loop: Job? = null
    private val choreographer: Choreographer = Choreographer.getInstance()

    init {
        bestScore = store.bestScore
        bestTime = store.bestTime
        muted = store.muted
        hasSave = store.hasSave()
        ai.voiceEnabled = !muted
        publish(true)
        startLoop()
    }

    // ------------------------------------------------------------------ o que a tela desenha

    /** O mundo que o holograma deve desenhar agora. */
    val displayWorld: GameWorld
        get() = if (phase == Phase.MENU) menuWorld else world

    /** Ângulo de rotação do holograma (o menu gira sozinho). */
    val displayRoll: Float
        get() = if (phase == Phase.MENU) menuRoll else world.roll

    // ------------------------------------------------------------------ ciclo de vida do app

    fun onAppResume() {
        startLoop()
    }

    fun onAppPause() {
        if (phase == Phase.JOGANDO) phase = Phase.PAUSADO
        ai.silence()
        saveNow()
        loop?.cancel()
        loop = null
        publish(true)
    }

    private fun startLoop() {
        if (loop?.isActive == true) return
        loop = viewModelScope.launch {
            var last = awaitFrame()
            while (isActive) {
                val now = awaitFrame()
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.1f)
                last = now
                tick(dt)
            }
        }
    }

    private suspend fun awaitFrame(): Long = suspendCancellableCoroutine { cont ->
        val cb = Choreographer.FrameCallback { nanos -> if (cont.isActive) cont.resume(nanos) }
        choreographer.postFrameCallback(cb)
        cont.invokeOnCancellation { choreographer.removeFrameCallback(cb) }
    }

    // ------------------------------------------------------------------ passo do jogo

    private fun tick(dt: Float) {
        when (phase) {
            Phase.MENU -> menuRoll += dt * 0.35f
            Phase.JOGANDO -> if (repair == null && !shopOpen) {
                var left = dt
                while (left > 0f && world.over == null) {
                    val h = min(left, 0.05f)
                    world.step(h)
                    left -= h
                }
                drainEvents()
                if (world.over != null) {
                    onDefeat()
                } else if (world.elapsed - lastAutosave > 10f) {
                    lastAutosave = world.elapsed
                    saveNow()
                }
            }
            Phase.EXPLODINDO -> {
                world.stepBoom(dt)
                if (world.boom >= 1f) {
                    phase = Phase.FIM
                    publish(true)
                }
            }
            Phase.PAUSADO, Phase.FIM -> Unit
        }
        frame.intValue = frame.intValue + 1
        publish(false)
    }

    // ------------------------------------------------------------------ comandos da interface

    fun startNewGame() {
        audio.tap()
        ai.silence()
        world = GameWorld()
        repair = null
        shopOpen = false
        log.clear()
        newRecord = false
        lastAutosave = 0f
        repairCounter = 0
        store.clearSave()
        hasSave = false
        phase = Phase.JOGANDO
        say(
            Line(
                "Sistemas da Avalon online. Eu sou a IA de bordo, sempre ativa. Escudo em cem por cento.",
                Priority.HIGH, 3
            )
        )
        publish(true)
    }

    fun continueGame() {
        val saved = store.loadGame()
        val restored = if (saved != null) GameWorld.deserialize(saved) else null
        if (restored == null) {
            startNewGame()
            return
        }
        audio.tap()
        ai.silence()
        world = restored
        repair = null
        shopOpen = false
        log.clear()
        newRecord = false
        lastAutosave = world.elapsed
        phase = Phase.JOGANDO
        say(Line("Retomando a missão. Todos os sistemas em monitoramento.", Priority.NORMAL, 3))
        publish(true)
    }

    fun togglePause() {
        when (phase) {
            Phase.JOGANDO -> {
                phase = Phase.PAUSADO
                shopOpen = false
                ai.silence()
                saveNow()
            }
            Phase.PAUSADO -> phase = Phase.JOGANDO
            else -> Unit
        }
        publish(true)
    }

    fun restart() {
        startNewGame()
    }

    fun goToMenu() {
        saveNow()
        ai.silence()
        repair = null
        shopOpen = false
        hasSave = store.hasSave()
        phase = Phase.MENU
        publish(true)
    }

    fun toggleMute() {
        muted = !muted
        store.muted = muted
        ai.voiceEnabled = !muted
        addLog(
            if (muted) "Voz silenciada. A IA continua ativa e escrevendo aqui no registro."
            else "Voz da IA reativada.",
            0
        )
        publish(true)
    }

    /** Botão RESFRIAR. */
    fun vent() {
        if (phase != Phase.JOGANDO || repair != null) return
        world.vent()
        drainEvents()
        publish(true)
    }

    // ------------------------------------------------------------------ baterias e upgrades

    private fun bankCommand(action: () -> Unit) {
        if (phase != Phase.JOGANDO || repair != null) return
        action()
        drainEvents()
        publish(true)
    }

    fun openShop() {
        if (phase != Phase.JOGANDO || repair != null || !world.battUnlocked) return
        audio.tap()
        shopOpen = true
        saveNow()
        publish(true)
    }

    fun closeShop() {
        shopOpen = false
        publish(true)
    }

    fun spendOnShield() = bankCommand { world.spendOnShield() }
    fun spendOnRepair() = bankCommand { world.spendOnRepair() }
    fun toggleEconomy() = bankCommand { world.toggleEconomy() }
    fun fireCapacitor() = bankCommand { world.fireCapacitor() }
    fun useInjetor() = bankCommand { world.useInjetor() }
    fun useQuantico() = bankCommand { world.useQuantico() }
    fun buyUpgrade(id: UpgradeId) = bankCommand { world.buyUpgrade(id) }

    // ------------------------------------------------------------------ minigames de reparo

    private fun kindFor(system: SystemId): MinigameKind =
        if (system == SystemId.REATOR) MinigameKind.PRESSAO
        else MinigameKind.values()[repairCounter++ % 3]

    fun openRepair(pointId: Int) {
        if (phase != Phase.JOGANDO || repair != null) return
        val p = world.pointById(pointId) ?: return
        audio.tap()
        repair = RepairSession(p.id, p.system, kindFor(p.system), p.severity)
    }

    /** A interface chama quando o minigame termina (sucesso ou falha). Só vale uma vez por sessão. */
    fun onRepairFinished(session: RepairSession) {
        if (session.reported) return
        session.reported = true
        when (session.status) {
            RepairSession.Status.SUCESSO -> world.repairSuccess(session.pointId)
            RepairSession.Status.FALHOU -> world.repairFailed(session.pointId)
            else -> Unit
        }
        drainEvents()
        publish(true)
    }

    /** Fecha o minigame e volta para a simulação. */
    fun closeRepair() {
        repair = null
        publish(true)
    }

    /** Tentar de novo depois de falhar: mesmo ponto, mesmo tipo de minigame, gravidade atual. */
    fun retryRepair() {
        val old = repair ?: return
        val p = world.pointById(old.pointId)
        repair = if (p == null) null else RepairSession(p.id, p.system, old.kind, p.severity)
    }

    // ------------------------------------------------------------------ atualização do jogo

    /** O botão do menu faz o passo seguinte, conforme o estado: buscar → baixar → instalar. */
    fun onUpdateButton() {
        when (update) {
            is UpdateState.Available -> downloadUpdate()
            is UpdateState.NeedsPermission, is UpdateState.Installing -> launchInstaller()
            is UpdateState.Checking, is UpdateState.Downloading -> Unit
            else -> checkUpdate()
        }
    }

    private fun checkUpdate() {
        if (updateJob?.isActive == true) return
        update = UpdateState.Checking
        updateJob = viewModelScope.launch {
            update = try {
                val release = withContext(Dispatchers.IO) { updater.fetchLatest() }
                if (release.build > installedBuild) {
                    pendingRelease = release
                    UpdateState.Available(release.build, release.size)
                } else {
                    UpdateState.UpToDate(installedBuild)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: UpdateException) {
                UpdateState.Failed(e.message ?: "Não foi possível verificar a atualização.")
            } catch (e: IOException) {
                UpdateState.Failed("Sem conexão com a internet.")
            } catch (e: Exception) {
                UpdateState.Failed("Não foi possível verificar a atualização.")
            }
        }
    }

    private fun downloadUpdate() {
        val release = pendingRelease ?: return
        if (updateJob?.isActive == true) return
        update = UpdateState.Downloading(release.build, 0)
        updateJob = viewModelScope.launch {
            try {
                val apk = withContext(Dispatchers.IO) {
                    updater.download(release) { percent ->
                        update = UpdateState.Downloading(release.build, percent)
                    }
                }
                pendingApk = apk
                launchInstaller()
            } catch (e: CancellationException) {
                throw e
            } catch (e: UpdateException) {
                update = UpdateState.Failed(e.message ?: "Não consegui baixar a atualização.")
            } catch (e: IOException) {
                update = UpdateState.Failed("A conexão caiu durante o download. Tente de novo.")
            } catch (e: Exception) {
                update = UpdateState.Failed("Não consegui baixar a atualização.")
            }
        }
    }

    /** Abre o instalador do Android (ou a tela que permite ao Avalon instalar apps). */
    private fun launchInstaller() {
        val apk = pendingApk
        val build = pendingRelease?.build
        if (apk == null || build == null || !apk.exists()) {
            update = UpdateState.Failed("O arquivo da atualização não está mais aqui. Busque de novo.")
            return
        }
        val context = getApplication<Application>()
        try {
            if (!updater.canInstall()) {
                update = UpdateState.NeedsPermission(build)
                context.startActivity(updater.permissionIntent())
            } else {
                context.startActivity(updater.installIntent(apk))
                update = UpdateState.Installing(build)
            }
        } catch (e: Exception) {
            update = UpdateState.Failed("Não consegui abrir o instalador do Android.")
        }
    }

    // ------------------------------------------------------------------ derrota e recorde

    private fun onDefeat() {
        phase = Phase.EXPLODINDO
        repair = null
        shopOpen = false
        val score = world.score()
        val seconds = world.elapsed.toInt()
        newRecord = score > bestScore
        store.saveBest(score, seconds)
        bestScore = store.bestScore
        bestTime = store.bestTime
        store.clearSave()
        hasSave = false
        audio.boom()
        if (newRecord) {
            say(Line("Novo recorde de sobrevivência: ${score} pontos!", Priority.NORMAL, 3))
        }
        publish(true)
    }

    // ------------------------------------------------------------------ IA de bordo e registro

    private fun drainEvents() {
        val evs = world.events
        if (evs.isEmpty()) return
        for (i in evs.indices) {
            val e = evs[i]
            sfx(e)
            val line = Narrator.narrate(e) ?: continue
            say(line)
        }
        evs.clear()
    }

    private fun sfx(e: GameEvent) {
        when (e) {
            is GameEvent.Impact -> audio.impact(e.strong)
            is GameEvent.ShieldMark -> if (e.percent == 10) audio.alert()
            GameEvent.ReactorCritical, GameEvent.EnergyDepleted, GameEvent.ClusterEnter -> audio.alert()
            is GameEvent.RepairDone -> audio.repairDone()
            is GameEvent.RepairFailed -> audio.repairFailed()
            is GameEvent.UpgradeBought, is GameEvent.DroneRepaired -> audio.repairDone()
            is GameEvent.UpgradeDenied -> audio.repairFailed()
            is GameEvent.BatteryCritical -> audio.alert()
            is GameEvent.ChargeUsed ->
                if (!e.ok) audio.repairFailed()
                else if (e.action == ChargeAction.CAPACITOR_AUTO) audio.alert()
                else audio.tap()
            GameEvent.VentDenied -> audio.repairFailed()
            GameEvent.VentUsed -> audio.vent()
            else -> Unit
        }
    }

    /** A IA fala (se a voz estiver ligada) e SEMPRE escreve no registro. */
    private fun say(line: Line) {
        addLog(line.text, line.level)
        if (line.speak) ai.speak(line.text, line.priority)
    }

    private fun addLog(text: String, level: Int) {
        log.add(LogLine(logId++, clock(world.elapsed.toInt()), text, level))
        while (log.size > 40) log.removeAt(0)
    }

    // ------------------------------------------------------------------ estado publicado

    private fun saveNow() {
        if (phase == Phase.JOGANDO || phase == Phase.PAUSADO) {
            if (world.over == null) {
                store.saveGame(world.serialize())
                hasSave = true
            }
        }
    }

    private fun publish(force: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (!force && now - lastPublish < 66L) return
        lastPublish = now
        _state.value = buildState()
    }

    private fun buildState(): GameState {
        val w = displayWorld
        val recent = if (log.size <= 6) log.toList() else log.subList(log.size - 6, log.size).toList()
        return GameState(
            phase = phase,
            hasSave = hasSave,
            elapsed = w.elapsed,
            shield = w.shield,
            energy = w.energy,
            heat = w.heat,
            hull = w.hull,
            demand = w.demand.roundToInt(),
            demandTrend = w.demandTrend,
            shieldTrend = w.shieldTrend,
            regenerating = w.regenActive,
            rotations = w.rotations,
            rotationProgress = w.rotationFraction,
            showerLevel = w.showerLevel,
            showerActive = w.showerActive,
            clusterActive = w.clusterActive,
            clusterEnv = w.clusterEnv,
            ventReady = 1f - (w.ventCooldown / Balance.VENT_COOLDOWN).coerceIn(0f, 1f),
            canVent = w.ventCooldown <= 0f && w.energy >= 2f && w.over == null,
            points = w.failures.map { MaintInfo(it.id, it.system, it.severity) },
            score = w.score(),
            repairs = w.repairs,
            showersResisted = w.showersResisted,
            bestScore = bestScore,
            bestTime = bestTime,
            newRecord = newRecord,
            log = recent,
            muted = muted,
            defeat = w.over,
            battUnlocked = w.battUnlocked,
            battCharge = w.batt.toList(),
            battFrac = w.battFrac(),
            spendable = w.spendable(),
            bankPrompt = w.bankPrompt > 0f,
            economy = w.economy,
            credits = w.credits,
            upgradeBits = w.upgradeBits,
            injetorActive = w.injetorT,
            injetorCooldown = w.injetorCd,
            quanticoActive = w.quanticoT,
            quanticoCooldown = w.quanticoCd,
            capacitorReady = w.batt[br.com.jhonatan.avalon.model.BatteryId.CAPACITOR.ordinal] >= Balance.CAP_MIN_MANUAL
        )
    }

    override fun onCleared() {
        saveNow()
        loop?.cancel()
        updateJob?.cancel()
        ai.shutdown()
        audio.release()
        super.onCleared()
    }
}
