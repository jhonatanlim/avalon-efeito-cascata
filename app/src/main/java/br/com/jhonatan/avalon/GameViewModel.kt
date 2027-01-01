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
import br.com.jhonatan.avalon.ai.Mood
import br.com.jhonatan.avalon.ai.GeminiTts
import br.com.jhonatan.avalon.ai.Narrator
import br.com.jhonatan.avalon.ai.PackControl
import br.com.jhonatan.avalon.ai.PackDownloader
import br.com.jhonatan.avalon.ai.PackLine
import br.com.jhonatan.avalon.ai.PackText
import br.com.jhonatan.avalon.ai.Priority
import br.com.jhonatan.avalon.audio.AmbientAudio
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.exp
import kotlin.math.max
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

    // ---- imersão: som ambiente, tremor de tela e vibração
    private val ambient = AmbientAudio()
    private var ambientOn = false
    private var heartT = 0f
    private var rumbleT = 0f
    private var shake = 0f
    private var shakeFloor = 0f

    /** Intensidade do tremor de tela agora (0 a 1). Lida a cada quadro pela interface. */
    fun shakeLevel(): Float = if (shake > shakeFloor) shake else shakeFloor

    // ---- tela "VOZ DA IA" (voz da nuvem: chave, teste, falas baixadas)
    var voiceOpen by mutableStateOf(false)
        private set
    var voiceHasKey by mutableStateOf(false)
        private set
    var voiceKeyMasked by mutableStateOf("")
        private set
    var voiceName by mutableStateOf("Aoede")
        private set
    var voiceCloudOn by mutableStateOf(true)
        private set
    var voiceBusy by mutableStateOf(false)
        private set
    var voiceMsg by mutableStateOf("")
        private set
    var voiceMsgOk by mutableStateOf(true)
        private set
    var voiceStatus by mutableStateOf("")
        private set
    /** O download das falas está rodando (ou acabou de ser pedido). */
    var packRunning by mutableStateOf(false)
        private set
    /** Falas prontas / total da meta atual (essenciais ou todas). */
    var packReady by mutableIntStateOf(0)
        private set
    var packTotal by mutableIntStateOf(0)
        private set
    /** Prontas só entre as essenciais e entre todas (para os botões). */
    var readyEssential by mutableIntStateOf(0)
        private set
    var readyAll by mutableIntStateOf(0)
        private set
    /** O que o download faz agora, quanto falta, e como o último terminou. */
    var packStatus by mutableStateOf("")
        private set
    var packEta by mutableStateOf("")
        private set
    var packNote by mutableStateOf("")
        private set
    var packNoteOk by mutableStateOf(true)
        private set
    /** Pedidos por minuto que a chave aceita (ritmo do download). */
    var voiceRpm by mutableIntStateOf(3)
        private set
    /** Segundos entre uma fala e outra no download. */
    var packIntervalSec by mutableIntStateOf(21)
        private set
    private var packStartingUntil = 0L
    private var packWasRunning = false

    /** Todas as falas fixas que dá para baixar, e só as essenciais (escudo, alertas, eventos e chuvas). */
    val packAll: List<PackLine> by lazy { Narrator.packLines() }
    val packEssential: List<PackLine> by lazy { Narrator.packLines(4) }
    val voiceChoices: List<Pair<String, String>> = GeminiTts.VOICES

    private var voicePoll: Job? = null

    fun openVoice() {
        voiceMsg = ""
        voiceOpen = true
        refreshVoice(count = true)
        voicePoll?.cancel()
        voicePoll = viewModelScope.launch {
            while (isActive && voiceOpen) {
                delay(1000L)
                refreshVoice(count = false)
            }
        }
    }

    fun closeVoice() {
        voiceOpen = false
        voicePoll?.cancel()
        ai.silence()
    }

    /** Relê o estado da voz da nuvem. [count] recontar as falas prontas (mais pesado: só quando algo muda). */
    private fun refreshVoice(count: Boolean) {
        val c = ai.cloud
        val set = c.settings
        voiceHasKey = set.hasKey
        voiceKeyMasked = if (set.hasKey) set.maskedKey() else ""
        voiceName = set.voice
        voiceCloudOn = set.enabled
        voiceRpm = set.rpm
        packIntervalSec = (set.intervalMs / 1000L).toInt()
        voiceStatus = if (set.hasKey && set.enabled) c.status else ""
        val running = PackDownloader.running
        if (running) packStartingUntil = 0L
        packRunning = running || SystemClock.uptimeMillis() < packStartingUntil
        packStatus = if (running) PackText.phase(PackDownloader.state) else if (packRunning) "Começando…" else ""
        if (count || packRunning) {
            val flags = packAll.map { c.hasCached(it.text, it.style) }
            readyAll = flags.count { it }
            readyEssential = flags.take(packEssential.size).count { it }
        }
        val essentialGoal = set.packGoal == 1
        packTotal = if (essentialGoal) packEssential.size else packAll.size
        packReady = if (essentialGoal) readyEssential else readyAll
        packEta = PackText.eta(packTotal - packReady, set.intervalMs)
        if (running) {
            packNote = ""
        } else if (PackDownloader.lastMessage.isNotBlank()) {
            packNote = PackDownloader.lastMessage
            packNoteOk = PackDownloader.lastOk
        }
        packWasRunning = running
    }

    private fun voiceNote(text: String, ok: Boolean) {
        voiceMsg = text
        voiceMsgOk = ok
    }

    /** Guarda a chave do Google AI Studio SÓ neste aparelho (nunca vai para o código nem para o repositório). */
    fun saveVoiceKey(raw: String) {
        val k = raw.trim().trim('"', '\'').filter { !it.isWhitespace() }
        when {
            k.length < 20 -> voiceNote("Isso não parece uma chave do Google AI Studio (muito curta). Confira se copiou inteira.", false)
            k.length > 200 -> voiceNote("Isso é grande demais para ser uma chave. Cole só a chave.", false)
            else -> {
                ai.cloud.settings.apiKey = k
                ai.cloud.settings.enabled = true
                ai.cloud.resetCooldown()
                voiceNote("Chave guardada neste celular. Toque em TESTAR VOZ para conferir.", true)
                refreshVoice(count = true)
            }
        }
    }

    fun removeVoiceKey() {
        ai.silence()
        PackControl.stop(getApplication())
        ai.cloud.settings.clearKey()
        ai.cloud.resetCooldown()
        voiceNote("Chave apagada deste celular. A IA volta para a voz do sistema.", true)
        refreshVoice(count = true)
    }

    fun chooseVoice(name: String) {
        if (name == ai.cloud.settings.voice) return
        ai.cloud.settings.voice = name
        voiceNote("Voz trocada para $name. Toque em TESTAR VOZ para ouvir.", true)
        refreshVoice(count = true)
    }

    fun setCloudOn(on: Boolean) {
        ai.cloud.settings.enabled = on
        if (!on) ai.silence()
        voiceNote(if (on) "Voz Gemini ligada." else "Voz Gemini desligada: a IA usa a voz do sistema.", true)
        refreshVoice(count = false)
    }

    fun testVoice() {
        if (voiceBusy) return
        voiceBusy = true
        voiceNote("Pedindo a voz ao Gemini…", true)
        ai.testVoice { ok, msg ->
            voiceBusy = false
            voiceNote(if (ok) "Deu certo! $msg" else msg, ok)
            refreshVoice(count = true)
        }
    }

    /**
     * Começa a baixar as falas. Um toque só: o app pede uma fala a cada ~21 s (o limite grátis do Google), espera e tenta
     * de novo sozinho quando o Google pedir calma, continua com a tela apagada (notificação) e retoma na próxima vez
     * que o app abrir, até terminar.
     */
    fun downloadPack(essentialOnly: Boolean) {
        val c = ai.cloud
        if (PackDownloader.running) return
        if (!c.settings.hasKey) {
            voiceNote("Cole a chave da API primeiro.", false)
            return
        }
        c.resetCooldown()
        val goal = if (essentialOnly) 1 else 2
        c.settings.packGoal = goal
        c.settings.packResumeAt = 0L
        packStartingUntil = SystemClock.uptimeMillis() + 4_000L
        packNote = ""
        PackControl.start(getApplication(), goal)
        voiceNote(
            "Download começou: uma fala a cada ${c.settings.intervalMs / 1000L} s. Pode sair desta tela ou apagar a tela " +
                "do celular: continua sozinho até terminar.",
            true
        )
        refreshVoice(count = true)
    }

    fun cancelPack() {
        PackControl.stop(getApplication())
        voiceNote("Download parado. O que já baixou fica guardado.", true)
        packStartingUntil = 0L
        refreshVoice(count = false)
    }

    /** Troca o ritmo do download: 3 por minuto (grátis) → 10 → 30 (planos pagos). */
    fun cycleRpm() {
        val s = ai.cloud.settings
        s.rpm = when (s.rpm) { 3 -> 10; 10 -> 30; else -> 3 }
        voiceNote(
            if (s.rpm == 3) "Ritmo de 3 por minuto (plano grátis do Google)."
            else "Ritmo de ${s.rpm} por minuto. Só use se a sua chave tem plano pago; no grátis o Google recusa.",
            true
        )
        refreshVoice(count = false)
    }

    /** Ao abrir o app: se um download ficou pela metade (app fechado, sem internet, limite do dia), continua sozinho. */
    private fun resumePackIfNeeded() {
        val s = ai.cloud.settings
        if (s.packGoal == 0 || !s.hasKey || !s.enabled || PackDownloader.running) return
        if (System.currentTimeMillis() < s.packResumeAt) return
        val lines = if (s.packGoal == 1) packEssential else packAll
        if (lines.all { ai.cloud.hasCached(it.text, it.style) }) {
            s.packGoal = 0
            return
        }
        PackControl.start(getApplication(), s.packGoal)
    }

    fun clearVoiceCache() {
        ai.cloud.clearCache()
        voiceNote("Falas baixadas apagadas do celular.", true)
        refreshVoice(count = true)
    }

    // ---- humor da IA de bordo
    private var mood = Mood.CALMA
    private var reliefT = 0f

    private val log = ArrayList<LogLine>()
    private var logId = 0L
    private var lastPublish = 0L
    private var lastAutosave = 0f
    private var loop: Job? = null
    private val choreographer: Choreographer = Choreographer.getInstance()

    init {
        viewModelScope.launch {
            delay(2_500L)
            resumePackIfNeeded()
        }
        bestScore = store.bestScore
        bestTime = store.bestTime
        muted = store.muted
        hasSave = store.hasSave()
        ai.voiceEnabled = !muted
        audio.silent = muted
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
        PackDownloader.gameActive = false
        syncAmbient()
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
        val simRunning = phase == Phase.JOGANDO && repair == null && !shopOpen
        PackDownloader.gameActive = phase == Phase.JOGANDO // o download das falas cede a vez enquanto se joga
        if (!simRunning) shakeFloor = 0f
        shake = when (phase) {
            Phase.EXPLODINDO -> (1f - world.boom).coerceIn(0f, 1f) * 0.9f
            Phase.JOGANDO -> shake * exp(-dt * 6f)
            else -> 0f
        }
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
                immersion(dt)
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
        feedAmbient()
        frame.intValue = frame.intValue + 1
        publish(false)
    }

    // ------------------------------------------------------------------ imersão (som, tato, tremor)

    private fun addShake(amount: Float) {
        shake = min(1f, shake + amount)
    }

    /** Liga o som ambiente só enquanto a partida está rolando (e não está no mudo). */
    private fun syncAmbient() {
        val want = !muted && (phase == Phase.JOGANDO || phase == Phase.EXPLODINDO)
        if (want != ambientOn) {
            ambientOn = want
            ambient.setActive(want)
        }
    }

    /** Batimento do coração com o escudo crítico e trepidação do reator crítico (tato + som). */
    private fun immersion(dt: Float) {
        val w = world
        updateMood(dt)
        shakeFloor = if (w.heat >= Balance.HEAT_CRIT) 0.14f else 0f
        if (w.shield <= 10f) {
            heartT -= dt
            if (heartT <= 0f) {
                heartT = 0.55f + 0.35f * (w.shield / 10f)
                audio.heartbeat()
                ambient.heartbeat()
            }
        } else {
            heartT = 0f
        }
        if (w.heat >= Balance.HEAT_CRIT) {
            rumbleT -= dt
            if (rumbleT <= 0f) {
                rumbleT = 0.34f
                audio.rumble(((w.heat - Balance.HEAT_CRIT) / (100f - Balance.HEAT_CRIT)).coerceIn(0f, 1f))
            }
        } else {
            rumbleT = 0f
        }
    }

    /** Passa o estado do jogo para o sintetizador (tensão da trilha, alarmes, calor, energia). */
    private fun feedAmbient() {
        syncAmbient()
        if (!ambientOn) return
        val a = ambient.params
        val w = world
        a.duck = if (repair != null || shopOpen) 0.45f else if (ai.speaking) 0.7f else 1f
        if (phase == Phase.EXPLODINDO) {
            // a nave "morre": zumbido cai de tom, sem alarme, e tudo some com a explosão
            a.master = (1f - w.boom).coerceIn(0f, 1f)
            a.alarm = 0
            a.energy = 0f
            a.storm = false
            a.cluster = 0f
            a.tension = 1f
            return
        }
        a.master = 1f
        a.heat = w.heat
        a.energy = w.energy / 100f
        a.cluster = w.clusterEnv
        a.alarm = when {
            w.heat >= Balance.HEAT_CRIT -> 2
            w.shield <= 10f || w.hull < 25f -> 1
            else -> 0
        }
        a.tension = w.tension()
        a.storm = w.showerActive || w.flareT > 0f // a erupção solar também "chia" no ambiente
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
        audio.silent = muted
        syncAmbient()
        addLog(
            if (muted) "Som e voz silenciados. A IA continua ativa e escrevendo aqui no registro."
            else "Som e voz da IA reativados.",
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

    /** Botão SINAL: responde ao sinal da nave à deriva (só existe durante a janela do evento). */
    fun respondSignal() = bankCommand { world.respondSignal() }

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
        shake = 1f
        repeat(3) { ambient.impact(true) }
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
            noteRelief(e)
            updateMood(0f)
            val line = Narrator.narrate(e, mood = mood) ?: continue
            say(line)
        }
        evs.clear()
    }

    /** Notícias boas deixam a IA aliviada por alguns segundos. */
    private fun noteRelief(e: GameEvent) {
        val good = when (e) {
            is GameEvent.ShowerEnd -> e.shield >= 50
            GameEvent.ClusterExit, GameEvent.FlareEnd, GameEvent.GlitchEnd -> true
            is GameEvent.RepairDone -> e.remaining == 0
            is GameEvent.SignalResult -> e.ok
            else -> false
        }
        if (good) reliefT = 14f
    }

    private fun updateMood(dt: Float) {
        reliefT = max(0f, reliefT - dt)
        mood = Mood.of(world.tension(), reliefT > 0f, mood)
    }

    private fun sfx(e: GameEvent) {
        when (e) {
            is GameEvent.Impact -> {
                audio.impact(e.strong, synthCovers = ambientOn && ambient.available)
                ambient.impact(e.strong)
                addShake(if (e.strong) 0.55f else 0.14f)
            }
            is GameEvent.ShieldMark -> if (e.percent == 10) audio.alert()
            GameEvent.ClusterEnter -> {
                audio.alert()
                addShake(0.4f)
            }
            GameEvent.ReactorCritical, GameEvent.EnergyDepleted -> audio.alert()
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
        if (line.speak) {
            val stale = line.staleIf
            ai.speak(
                line.text, line.priority,
                group = line.group, ttlMs = line.ttlMs,
                interrupt = line.group == "escudo",
                stale = if (stale == null) null else ({ stale(world.shield) }),
                rate = if (line.priority == Priority.CRITICAL) 1.15f else mood.rate,
                pitch = if (line.priority == Priority.CRITICAL) 1.0f else mood.pitch,
                mood = mood
            )
        }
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

    /** Ruído em degraus (muda ~3x por segundo) para as leituras falsas da falha de sensores. */
    private fun glitchNoise(slot: Int): Float {
        var h = (world.elapsed * 3.2f).toInt() * 7919 + slot * 104729
        h = h xor (h shl 13)
        h = h xor (h ushr 17)
        h = h xor (h shl 5)
        return ((h and 0xFFFF) / 32767.5f) - 1f
    }

    private fun buildState(): GameState {
        val w = displayWorld
        val glitch = if (phase == Phase.MENU) 0f else w.glitchT
        // com os sensores falhando, as BARRAS mentem (o holograma e o motor continuam certos)
        fun shown(v: Float, slot: Int): Float =
            if (glitch <= 0f) v else (v + glitchNoise(slot) * 30f).coerceIn(3f, 100f)
        val recent = if (log.size <= 6) log.toList() else log.subList(log.size - 6, log.size).toList()
        return GameState(
            phase = phase,
            hasSave = hasSave,
            elapsed = w.elapsed,
            shield = shown(w.shield, 1),
            energy = shown(w.energy, 2),
            heat = w.heat,
            hull = shown(w.hull, 3),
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
            capacitorReady = w.batt[br.com.jhonatan.avalon.model.BatteryId.CAPACITOR.ordinal] >= Balance.CAP_MIN_MANUAL,
            flare = w.flareT,
            signalLeft = w.signalT,
            glitch = glitch,
            podsOk = w.podRestored.count { it },
            systemSeverity = SystemId.values().map { s ->
                var sev = 0
                for (p in w.failures) if (p.system == s && p.severity > sev) sev = p.severity
                sev
            }
        )
    }

    override fun onCleared() {
        saveNow()
        loop?.cancel()
        updateJob?.cancel()
        voicePoll?.cancel()
        PackDownloader.gameActive = false
        ai.shutdown()
        ambient.release()
        audio.release()
        super.onCleared()
    }
}
