package br.com.jhonatan.avalon.engine

import br.com.jhonatan.avalon.model.DefeatReason
import br.com.jhonatan.avalon.model.GameEvent
import br.com.jhonatan.avalon.model.SystemId
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Um meteoro em voo. dx/dy = ponto de impacto na calota do escudo (-1..1). */
class Meteor(
    val dx: Float,
    val dy: Float,
    var delay: Float,
    val speed: Float,
    val size: Float,
    val damage: Float
) {
    var progress = 0f
    var resolved = false
}

/** Ondulação visual de um impacto no escudo. */
class ImpactFx(val dx: Float, val dy: Float, val through: Boolean, val power: Float) {
    var age = 0f
}

/** Ponto vermelho de manutenção = um sistema em falha. */
class MaintPoint(val id: Int, val system: SystemId, var severity: Int, val pod: Int) {
    var unresolvedFor = 0f
}

/**
 * O motor da simulação. Kotlin puro (sem Android), 100% determinado por step(dt).
 * Roda na thread principal; o desenho do holograma só LÊ estes campos.
 */
class GameWorld(private val rng: Random = Random.Default) {

    // ---------------------------------------------------------------- sinais vitais
    var shield = 100f
    var energy = 100f
    var heat = Balance.HEAT_START
    var hull = 100f
    var elapsed = 0f
    var over: DefeatReason? = null
    var boom = 0f

    // ---------------------------------------------------------------- rotação
    var roll = 0f
    var rotations = 0

    // ---------------------------------------------------------------- chuva de meteoros
    var showerLevel = 0
    var showerActive = false
    var showersResisted = 0
    val meteors = ArrayList<Meteor>()
    val impacts = ArrayList<ImpactFx>()
    private var spawnedThisShower = false

    // ---------------------------------------------------------------- escudo / regeneração
    var regenCycle = 0
    var regenActive = false
    var regenDrain = 0f
    var shieldTrend = 0
    var demand = Balance.DEMAND_BASE
    var demandTrend = 0
    private var regenOpen = false
    private var shieldBoost = 0f
    private var shieldSample = 100f
    private var shieldSampleAt = 0f
    private var demandSample = Balance.DEMAND_BASE
    private var demandSampleAt = 0f
    private val markArmed = booleanArrayOf(true, true, true) // 90, 50, 10
    private var mark100Armed = false
    private var prevShield = 100f

    // ---------------------------------------------------------------- aglomerado energético
    var clusterActive = false
    var clusterEnv = 0f
    var clusterStrength = 1f
    var clusterCount = 0
    private var clusterT = 0f
    private var clusterDuration = 12f
    private var nextClusterAt =
        Balance.CLUSTER_FIRST_MIN + rng.nextFloat() * Balance.CLUSTER_FIRST_SPREAD

    // ---------------------------------------------------------------- energia e reator
    var totalDraw = 0f
    var ventCooldown = 0f
    var ventFx = 0f
    var ventCount = 0
    var ventBonus = 0f
    var critTimer = 0f
    private var ventPending = 0f
    private var heatEase = 0f
    private var heatWarned = false
    private var critAnnounced = false
    private var blackout = 0f
    private var energyWarned = false

    // ---------------------------------------------------------------- sistemas em falha
    val failures = ArrayList<MaintPoint>()
    val podRestored = BooleanArray(Balance.POD_COUNT)
    var repairs = 0
    private var nextId = 1
    private var firstCapsuleDone = false
    private var nextWearAt = Balance.FIRST_POINT_AT + Balance.WEAR_FIRST_DELAY
    private var lastSpawnAt = -99f
    private var milestoneDone = 0

    /** Fila de eventos para a IA de bordo, o som e a vibração. */
    val events = ArrayList<GameEvent>()

    val rotationFraction: Float
        get() {
            val turns = roll / Balance.TWO_PI
            return turns - floor(turns)
        }

    // ================================================================ passo da simulação
    fun step(dt: Float) {
        if (over != null) return
        elapsed += dt
        stepRotation(dt)
        stepMeteors(dt)
        stepCluster(dt)
        stepFailures(dt)
        stepShield(dt)
        stepEnergy(dt)
        stepHeat(dt)
        stepHull(dt)
        stepTimers(dt)
        checkThresholds(dt)
    }

    /** Animação da explosão depois da derrota. */
    fun stepBoom(dt: Float) {
        if (over != null && boom < 1f) boom = min(1f, boom + dt / 3.4f)
        stepFx(dt)
    }

    // ---------------------------------------------------------------- rotação e chuva
    private fun stepRotation(dt: Float) {
        roll += dt * Balance.TWO_PI / Balance.ROTATION_SECONDS
        val full = floor(roll / Balance.TWO_PI).toInt()
        if (full > rotations) {
            rotations = full
            startShower()
        }
    }

    private fun startShower() {
        showerLevel++
        val lvl = showerLevel
        val n = min(Balance.MAX_METEORS, Balance.METEORS_BASE + Balance.METEORS_PER_LEVEL * lvl)
        val total = min(
            Balance.SHOWER_DAMAGE_MAX,
            Balance.SHOWER_DAMAGE_BASE + Balance.SHOWER_DAMAGE_STEP * (lvl - 1)
        )
        val baseSpeed = min(1.5f, 0.55f + 0.045f * lvl)
        for (i in 0 until n) {
            val a = rng.nextFloat() * Balance.TWO_PI
            val r = sqrt(rng.nextFloat()) * 0.92f
            meteors.add(
                Meteor(
                    dx = cos(a) * r,
                    dy = sin(a) * r,
                    delay = i.toFloat() / n * Balance.SHOWER_SPAN + rng.nextFloat() * 0.35f,
                    speed = baseSpeed * (0.85f + 0.3f * rng.nextFloat()),
                    size = 1f + rng.nextFloat() * (0.8f + 0.12f * lvl),
                    damage = total / n * (0.6f + 0.8f * rng.nextFloat())
                )
            )
        }
        showerActive = true
        spawnedThisShower = false
        regenOpen = false
        events.add(GameEvent.ShowerStart(lvl, rotations))
    }

    private fun stepMeteors(dt: Float) {
        if (meteors.isEmpty()) {
            if (showerActive) endShower()
            return
        }
        var anyLeft = false
        for (i in meteors.indices) {
            val m = meteors[i]
            if (m.resolved) continue
            if (m.delay > 0f) {
                m.delay -= dt
                anyLeft = true
                continue
            }
            m.progress += m.speed * dt
            if (m.progress >= 1f) {
                resolveImpact(m)
                m.resolved = true
            } else {
                anyLeft = true
            }
        }
        if (!anyLeft) {
            meteors.clear()
            if (showerActive) endShower()
        } else {
            meteors.removeAll { it.resolved }
        }
    }

    private fun resolveImpact(m: Meteor) {
        var dmg = m.damage
        val esc = sevFactor(SystemId.ESCUDO)
        if (esc > 0f) dmg *= 1f + 0.25f * esc
        val absorbed = min(shield, dmg)
        shield -= absorbed
        val leftover = dmg - absorbed
        val pThrough = if (shield < Balance.THROUGH_BELOW) {
            (Balance.THROUGH_BELOW - shield) / Balance.THROUGH_BELOW * Balance.THROUGH_MAX
        } else 0f
        val through = leftover > 0.01f || rng.nextFloat() < pThrough
        if (through) {
            hull -= Balance.HULL_PER_METEOR * (1f + 0.1f * showerLevel) * max(0.6f, m.size / 1.5f)
            if (!spawnedThisShower && rng.nextFloat() < 0.28f) {
                val pick = randomSystem(
                    arrayOf(
                        SystemId.ESCUDO, SystemId.ENERGIA, SystemId.GRAVIDADE,
                        SystemId.SUPORTE_VIDA, SystemId.COMUNICACOES
                    )
                )
                if (pick != null && spawnFailure(pick)) spawnedThisShower = true
            }
        }
        impacts.add(ImpactFx(m.dx, m.dy, through, dmg))
        events.add(GameEvent.Impact(strong = dmg > 2.2f || through))
    }

    private fun endShower() {
        showerActive = false
        if (hull > 0f) showersResisted++
        events.add(GameEvent.ShowerEnd(showerLevel, shield.toInt()))
        if (showerLevel >= 2 && rng.nextFloat() < 0.4f) {
            val pick = randomSystem(arrayOf(SystemId.ESCUDO, SystemId.ENERGIA))
            if (pick != null) spawnFailure(pick)
        }
    }

    // ---------------------------------------------------------------- aglomerado
    private fun stepCluster(dt: Float) {
        if (!clusterActive) {
            clusterEnv = 0f
            if (elapsed >= nextClusterAt) {
                clusterActive = true
                clusterT = 0f
                clusterCount++
                clusterStrength = min(3f, 1f + 0.3f * (clusterCount - 1))
                clusterDuration = 11f + rng.nextFloat() * 3f
                events.add(GameEvent.ClusterEnter)
            }
            return
        }
        clusterT += dt
        val k = clusterT / clusterDuration
        val env = when {
            k < 0.15f -> k / 0.15f
            k > 0.85f -> (1f - k) / 0.15f
            else -> 1f
        }.coerceIn(0f, 1f)
        clusterEnv = env * env * (3f - 2f * env)
        if (k >= 1f) {
            clusterActive = false
            clusterEnv = 0f
            val gap = (50f + rng.nextFloat() * 35f) * (1f - 0.03f * showerLevel).coerceAtLeast(0.55f)
            nextClusterAt = elapsed + max(30f, gap)
            events.add(GameEvent.ClusterExit)
            if (rng.nextFloat() < 0.6f) {
                val pick = randomSystem(arrayOf(SystemId.ENERGIA, SystemId.REATOR))
                if (pick != null) spawnFailure(pick)
            }
        }
    }

    // ---------------------------------------------------------------- falhas em cascata
    fun failureOf(s: SystemId): MaintPoint? {
        for (p in failures) if (p.system == s) return p
        return null
    }

    fun pointById(id: Int): MaintPoint? {
        for (p in failures) if (p.id == id) return p
        return null
    }

    /** 0 se o sistema está bem; 1,0 / 1,3 / 1,6 conforme a gravidade da falha. */
    fun sevFactor(s: SystemId): Float {
        val p = failureOf(s) ?: return 0f
        return 0.7f + 0.3f * p.severity
    }

    private fun weightedFailures(): Float {
        var w = 0f
        for (p in failures) w += 0.7f + 0.3f * p.severity
        return w
    }

    /** Quanto as falhas ativas aceleram o aquecimento e a drenagem. */
    fun cascadeMult(): Float = 1f + Balance.CASCADE_MULT * weightedFailures()

    private fun linkedFrom(s: SystemId): Array<SystemId> = when (s) {
        SystemId.REATOR -> arrayOf(SystemId.ENERGIA, SystemId.ESCUDO)
        SystemId.ENERGIA -> arrayOf(
            SystemId.ESCUDO, SystemId.GRAVIDADE, SystemId.NAVEGACAO, SystemId.COMUNICACOES
        )
        SystemId.GRAVIDADE -> arrayOf(SystemId.SUPORTE_VIDA)
        SystemId.SUPORTE_VIDA -> arrayOf(SystemId.CAPSULAS)
        SystemId.ESCUDO -> arrayOf(SystemId.NAVEGACAO)
        SystemId.NAVEGACAO -> arrayOf(SystemId.COMUNICACOES)
        SystemId.COMUNICACOES -> arrayOf(SystemId.ENERGIA)
        SystemId.CAPSULAS -> arrayOf(SystemId.SUPORTE_VIDA, SystemId.ENERGIA)
    }

    private fun randomSystem(pool: Array<SystemId>): SystemId? {
        val ok = ArrayList<SystemId>()
        for (s in pool) if (failureOf(s) == null) ok.add(s)
        return if (ok.isEmpty()) null else ok[rng.nextInt(ok.size)]
    }

    private fun pickPod(): Int {
        val free = ArrayList<Int>()
        for (i in 0 until Balance.POD_COUNT) if (!podRestored[i]) free.add(i)
        if (free.isEmpty()) {
            podRestored.fill(false)
            for (i in 0 until Balance.POD_COUNT) free.add(i)
        }
        return free[rng.nextInt(free.size)]
    }

    /** Acende um ponto vermelho de manutenção. Devolve false se não deu (já falhado, limite, intervalo). */
    fun spawnFailure(system: SystemId, force: Boolean = false): Boolean {
        if (over != null) return false
        if (failureOf(system) != null) return false
        if (failures.size >= Balance.MAX_FAILURES) return false
        if (!force && elapsed - lastSpawnAt < Balance.MIN_SPAWN_GAP) return false
        val sev = (1 + showerLevel / 5 + (if (rng.nextFloat() < 0.2f) 1 else 0)).coerceIn(1, 3)
        val pod = if (system == SystemId.CAPSULAS) pickPod() else 0
        val p = MaintPoint(nextId++, system, sev, pod)
        failures.add(p)
        lastSpawnAt = elapsed
        events.add(GameEvent.MaintSpawned(system, sev, first = !firstCapsuleDone && system == SystemId.CAPSULAS))
        return true
    }

    private fun stepFailures(dt: Float) {
        // 1) o primeiro ponto vermelho é sempre o da cápsula
        if (!firstCapsuleDone && elapsed >= Balance.FIRST_POINT_AT) {
            firstCapsuleDone = true
            spawnFailure(SystemId.CAPSULAS, force = true)
        }
        // 2) desgaste geral: novos pontos surgem com o tempo, cada vez mais rápido
        if (firstCapsuleDone && elapsed >= nextWearAt) {
            val interval = max(11f, (26f + rng.nextFloat() * 10f) * (1f - 0.04f * showerLevel).coerceAtLeast(0.45f))
            val pick = randomSystem(
                arrayOf(
                    SystemId.ENERGIA, SystemId.ENERGIA, SystemId.REATOR, SystemId.REATOR,
                    SystemId.ESCUDO, SystemId.ESCUDO, SystemId.GRAVIDADE, SystemId.SUPORTE_VIDA,
                    SystemId.NAVEGACAO, SystemId.COMUNICACOES, SystemId.CAPSULAS
                )
            )
            if (pick != null && spawnFailure(pick)) nextWearAt = elapsed + interval
            else nextWearAt = elapsed + 4f
        }
        // 3) efeito cascata: falha não consertada puxa a próxima da cadeia
        if (failures.isNotEmpty()) {
            val chance = Balance.CASCADE_RATE * weightedFailures() * (1f + 0.08f * showerLevel) * dt
            if (rng.nextFloat() < chance) {
                val from = failures[rng.nextInt(failures.size)].system
                val next = randomSystem(linkedFrom(from))
                if (next != null) spawnFailure(next)
            }
        }
        // 4) falha esquecida piora sozinha
        for (p in failures) {
            p.unresolvedFor += dt
            if (p.unresolvedFor >= Balance.ESCALATE_AFTER && p.severity < 3) {
                p.unresolvedFor = 0f
                p.severity++
                events.add(GameEvent.MaintWorse(p.system))
            }
        }
    }

    // ---------------------------------------------------------------- escudo e demanda
    fun currentDemand(): Float {
        val cycles = max(0, regenCycle - 1)
        return Balance.DEMAND_BASE +
            min(Balance.DEMAND_CAP, Balance.DEMAND_STEP * cycles) +
            ventBonus +
            clusterEnv * clusterStrength * Balance.CLUSTER_DEMAND +
            1.5f * sevFactor(SystemId.ENERGIA)
    }

    private fun stepShield(dt: Float) {
        demand = currentDemand()
        regenActive = false
        regenDrain = 0f
        if (shield >= 100f) {
            shield = 100f
            regenOpen = false
        } else if (!showerActive && energy > 0.5f) {
            if (!regenOpen) {
                regenOpen = true
                regenCycle++
            }
            regenActive = true
            var rate = max(
                Balance.REGEN_MIN,
                Balance.REGEN_START - Balance.REGEN_SLOWDOWN * (demand - Balance.DEMAND_BASE)
            )
            val esc = sevFactor(SystemId.ESCUDO)
            if (esc > 0f) rate /= 1f + 0.6f * esc
            if (shieldBoost > 0f) rate *= 1.6f
            rate *= 1f - 0.55f * clusterEnv
            shield = min(100f, shield + rate * dt)
            regenDrain = demand * Balance.DEMAND_TO_DRAIN
        }
        // tendência do escudo (para a setinha: caindo / regenerando)
        if (elapsed - shieldSampleAt >= 0.5f) {
            shieldTrend = when {
                shield < shieldSample - 0.4f -> -1
                shield > shieldSample + 0.3f -> 1
                else -> 0
            }
            shieldSample = shield
            shieldSampleAt = elapsed
        }
        if (elapsed - demandSampleAt >= 3f) {
            demandTrend = when {
                demand < demandSample - 0.15f -> -1
                regenCycle == 0 && demand <= Balance.DEMAND_BASE + 0.01f -> 0
                else -> 1
            }
            demandSample = demand
            demandSampleAt = elapsed
        }
    }

    // ---------------------------------------------------------------- energia
    private fun stepEnergy(dt: Float) {
        val clusterDrain = Balance.CLUSTER_DRAIN * clusterStrength * clusterEnv
        val capsule = 0.35f * sevFactor(SystemId.CAPSULAS)
        var regen = Balance.ENERGY_REGEN * (1f - heat / 160f)
        if (failureOf(SystemId.ENERGIA) != null) regen *= 0.45f
        totalDraw = (regenDrain + clusterDrain + capsule) * cascadeMult()
        energy = (energy + (regen - totalDraw) * dt).coerceIn(0f, 100f)
        if (energy <= 0.01f) blackout += dt else blackout = max(0f, blackout - dt)
        if (energy < 3f && !energyWarned) {
            energyWarned = true
            events.add(GameEvent.EnergyDepleted)
        } else if (energy > 15f) {
            energyWarned = false
        }
    }

    // ---------------------------------------------------------------- reator
    private fun stepHeat(dt: Float) {
        var rate = (Balance.HEAT_BASE + Balance.HEAT_PER_LEVEL * showerLevel) * cascadeMult()
        val rea = sevFactor(SystemId.REATOR)
        if (rea > 0f) rate *= 1f + 0.5f * rea
        rate += Balance.HEAT_PER_DRAW * totalDraw
        rate += clusterEnv * clusterStrength * Balance.CLUSTER_HEAT
        if (blackout > 0f) rate += 0.25f
        if (heatEase > 0f) rate *= 0.55f
        rate -= Balance.HEAT_PASSIVE_COOL
        heat += rate * dt
        if (ventPending > 0f) {
            val d = min(ventPending, Balance.VENT_SPEED * dt)
            heat -= d
            ventPending -= d
        }
        heat = heat.coerceIn(0f, 100f)
    }

    /** O jogador tocou em RESFRIAR. */
    fun vent(): Boolean {
        if (over != null || ventCooldown > 0f) return false
        if (energy < 2f) {
            events.add(GameEvent.VentDenied)
            return false
        }
        energy -= Balance.VENT_ENERGY_COST
        ventPending += Balance.VENT_HEAT_DROP
        ventBonus += Balance.VENT_DEMAND_BONUS
        ventCooldown = Balance.VENT_COOLDOWN
        ventFx = 1f
        ventCount++
        events.add(GameEvent.VentUsed)
        return true
    }

    // ---------------------------------------------------------------- casco
    private fun stepHull(dt: Float) {
        var loss = 0f
        loss += 0.05f * sevFactor(SystemId.GRAVIDADE)
        loss += 0.07f * sevFactor(SystemId.SUPORTE_VIDA)
        if (blackout > 6f) loss += 0.35f
        hull -= loss * dt
    }

    // ---------------------------------------------------------------- temporizadores e efeitos
    private fun stepTimers(dt: Float) {
        ventCooldown = max(0f, ventCooldown - dt)
        shieldBoost = max(0f, shieldBoost - dt)
        heatEase = max(0f, heatEase - dt)
        ventBonus = max(0f, ventBonus - Balance.VENT_BONUS_DECAY * dt)
        stepFx(dt)
    }

    private fun stepFx(dt: Float) {
        ventFx = max(0f, ventFx - dt * 1.4f)
        if (impacts.isNotEmpty()) {
            for (fx in impacts) fx.age += dt
            impacts.removeAll { it.age > 1.1f }
        }
    }

    // ---------------------------------------------------------------- limites, marcos e derrota
    private fun checkThresholds(dt: Float) {
        shieldMarks()
        if (heat >= Balance.HEAT_WARN && !heatWarned) {
            heatWarned = true
            events.add(GameEvent.ReactorHot)
        } else if (heat < Balance.HEAT_WARN - 12f) {
            heatWarned = false
        }
        if (heat >= Balance.HEAT_CRIT) {
            critTimer += dt
            if (!critAnnounced) {
                critAnnounced = true
                events.add(GameEvent.ReactorCritical)
            }
        } else {
            critTimer = max(0f, critTimer - 2f * dt)
            if (heat < Balance.HEAT_CRIT - 8f) critAnnounced = false
        }
        val minutes = (elapsed / Balance.MILESTONE_SECONDS).toInt()
        if (minutes > milestoneDone) {
            milestoneDone = minutes
            events.add(GameEvent.Milestone((minutes * Balance.MILESTONE_SECONDS / 60f).toInt()))
        }
        if (critTimer >= Balance.CRIT_LIMIT) {
            finish(DefeatReason.REATOR)
        } else if (hull <= 0f) {
            hull = 0f
            finish(DefeatReason.CASCO)
        }
    }

    private fun finish(reason: DefeatReason) {
        if (over != null) return
        over = reason
        boom = 0f
        meteors.clear()
        events.add(GameEvent.Defeat(reason))
    }

    /** Falas do escudo: 100 / 90 / 50 / 10 %, cada marco uma vez por queda. */
    private fun shieldMarks() {
        val s = shield
        val marks = intArrayOf(90, 50, 10)
        for (i in marks.indices) {
            if (s >= marks[i] + 6f) markArmed[i] = true
        }
        if (s < 96f) mark100Armed = true
        var lowest = -1
        for (i in marks.indices) {
            if (markArmed[i] && prevShield > marks[i] && s <= marks[i]) {
                markArmed[i] = false
                lowest = marks[i] // o loop vai de 90 a 10: o último cruzado é o menor
            }
        }
        if (lowest > 0) {
            events.add(GameEvent.ShieldMark(lowest, falling = true))
        } else if (mark100Armed && s >= 99.9f) {
            mark100Armed = false
            events.add(GameEvent.ShieldMark(100, falling = false))
        }
        prevShield = s
    }

    // ================================================================ consertos
    fun repairSuccess(id: Int) {
        val p = pointById(id) ?: return
        failures.remove(p)
        repairs++
        hull = min(100f, hull + 2f)
        when (p.system) {
            SystemId.REATOR -> {
                heat = max(0f, heat - 20f)
                heatEase = 20f
            }
            SystemId.ESCUDO -> {
                shield = min(100f, shield + 15f)
                shieldBoost = 20f
                ventBonus = max(0f, ventBonus - 1.5f)
            }
            SystemId.ENERGIA -> energy = min(100f, energy + 12f)
            SystemId.CAPSULAS -> podRestored[p.pod] = true
            else -> Unit
        }
        events.add(GameEvent.RepairDone(p.system, failures.size))
    }

    /** Falhou o minigame: o sistema piora. */
    fun repairFailed(id: Int) {
        val p = pointById(id) ?: return
        if (p.severity < 3) p.severity++
        p.unresolvedFor = 0f
        energy = max(0f, energy - 3f)
        events.add(GameEvent.RepairFailed(p.system))
    }

    // ================================================================ pontuação
    fun score(): Int = (
        elapsed * Balance.SCORE_PER_SECOND +
            rotations * Balance.SCORE_PER_ROTATION +
            showersResisted * Balance.SCORE_PER_SHOWER +
            repairs * Balance.SCORE_PER_REPAIR
        ).toInt()

    // ================================================================ salvar / restaurar
    fun serialize(): String = buildString {
        fun put(k: String, v: Any) {
            append(k).append('=').append(v).append('\n')
        }
        put("v", 1)
        put("elapsed", elapsed)
        put("shield", shield)
        put("energy", energy)
        put("heat", heat)
        put("hull", hull)
        put("roll", roll)
        put("rotations", rotations)
        put("showerLevel", showerLevel)
        put("showersResisted", showersResisted)
        put("regenCycle", regenCycle)
        put("ventBonus", ventBonus)
        put("ventCount", ventCount)
        put("repairs", repairs)
        put("clusterCount", clusterCount)
        put("nextClusterAt", nextClusterAt)
        put("nextWearAt", nextWearAt)
        put("firstCapsuleDone", if (firstCapsuleDone) 1 else 0)
        put("milestoneDone", milestoneDone)
        put("nextId", nextId)
        var bits = 0
        for (i in podRestored.indices) if (podRestored[i]) bits = bits or (1 shl i)
        put("pods", bits)
        for (p in failures) put("f", "${p.system.name}|${p.severity}|${p.pod}|${p.unresolvedFor}|${p.id}")
    }

    companion object {
        fun deserialize(text: String, rng: Random = Random.Default): GameWorld? {
            return try {
                val map = HashMap<String, String>()
                val fails = ArrayList<String>()
                for (line in text.lines()) {
                    val i = line.indexOf('=')
                    if (i <= 0) continue
                    val k = line.substring(0, i)
                    val v = line.substring(i + 1)
                    if (k == "f") fails.add(v) else map[k] = v
                }
                if (map["v"] != "1") return null
                fun f(k: String, d: Float) = map[k]?.toFloatOrNull() ?: d
                fun n(k: String, d: Int) = map[k]?.toIntOrNull() ?: d
                val w = GameWorld(rng)
                w.elapsed = f("elapsed", 0f)
                w.shield = f("shield", 100f).coerceIn(0f, 100f)
                w.energy = f("energy", 100f).coerceIn(0f, 100f)
                w.heat = f("heat", Balance.HEAT_START).coerceIn(0f, 100f)
                w.hull = f("hull", 100f).coerceIn(1f, 100f)
                w.roll = f("roll", 0f)
                w.rotations = n("rotations", 0)
                w.showerLevel = n("showerLevel", 0)
                w.showersResisted = n("showersResisted", 0)
                w.regenCycle = n("regenCycle", 0)
                w.ventBonus = f("ventBonus", 0f)
                w.ventCount = n("ventCount", 0)
                w.repairs = n("repairs", 0)
                w.clusterCount = n("clusterCount", 0)
                w.nextClusterAt = f("nextClusterAt", w.elapsed + 50f)
                w.nextWearAt = f("nextWearAt", w.elapsed + 20f)
                w.firstCapsuleDone = n("firstCapsuleDone", 0) == 1
                w.milestoneDone = n("milestoneDone", 0)
                w.nextId = n("nextId", 1)
                val bits = n("pods", 0)
                for (i in w.podRestored.indices) w.podRestored[i] = (bits and (1 shl i)) != 0
                for (line in fails) {
                    val part = line.split('|')
                    if (part.size < 5) continue
                    val sys = SystemId.valueOf(part[0])
                    val p = MaintPoint(part[4].toInt(), sys, part[1].toInt().coerceIn(1, 3), part[2].toInt())
                    p.unresolvedFor = part[3].toFloat()
                    w.failures.add(p)
                }
                w.prevShield = w.shield
                w.shieldSample = w.shield
                w.shieldSampleAt = w.elapsed
                w.demandSampleAt = w.elapsed
                w.lastSpawnAt = w.elapsed
                for (i in 0 until 3) w.markArmed[i] = w.shield > listOf(90f, 50f, 10f)[i] + 6f
                w.mark100Armed = w.shield < 96f
                w
            } catch (e: Exception) {
                null
            }
        }
    }
}
