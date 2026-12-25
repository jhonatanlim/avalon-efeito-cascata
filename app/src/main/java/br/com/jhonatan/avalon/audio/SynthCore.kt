package br.com.jhonatan.avalon.audio

import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Parâmetros do som ambiente. São escritos pelo loop do jogo e lidos pela thread de áudio
 * (por isso `@Volatile`); os "gatilhos" são contadores atômicos consumidos a cada bloco.
 */
class AmbientParams {
    @Volatile var master = 1f      // 0 = mudo
    @Volatile var duck = 1f        // abaixa durante minigame/loja
    @Volatile var heat = 0f        // 0..100
    @Volatile var energy = 1f      // 0..1
    @Volatile var tension = 0f     // 0..1 (trilha adaptativa)
    @Volatile var alarm = 0        // 0 nenhum · 1 aviso (escudo/casco) · 2 reator crítico
    @Volatile var storm = false    // chuva de meteoros em andamento
    @Volatile var cluster = 0f     // 0..1 dentro do aglomerado violeta
    val smallImpacts = AtomicInteger()
    val bigImpacts = AtomicInteger()
    val heartbeats = AtomicInteger()
}

/**
 * Sintetizador procedural em Kotlin puro (sem Android): tudo é gerado por fórmula, sem arquivos de áudio.
 *
 *  - zumbido do reator: grave e estável, sobe de tom com o calor e fica instável perto do crítico;
 *    com a energia no fim ele "desliga" (cai de tom);
 *  - trilha adaptativa em camadas pela tensão: quase silêncio calmo → pad → pulso → arpejo → sirene dissonante;
 *  - chuva de meteoros (ruído grave), aglomerado violeta (drone), alarmes e impactos/batimentos pontuais.
 *
 * `render` preenche amostras mono em [-1, 1]; a saída passa por um limitador suave (tanh).
 */
class SynthCore(val sampleRate: Int = 22050) {

    val params = AmbientParams()

    private val dt = 1.0 / sampleRate
    private val twoPi = 2.0 * PI

    // valores suavizados (evitam estalos quando um parâmetro muda de repente)
    private var sMaster = 0f
    private var sDuck = 1f
    private var sHeat = 0f
    private var sEnergy = 1f
    private var sTension = 0f
    private var sCluster = 0f
    private var sStorm = 0f
    private var sAlarm1 = 0f
    private var sAlarm2 = 0f
    private var sGate = 0f

    private fun k(tau: Double): Float = (1.0 - exp(-dt / tau)).toFloat()
    private val kFast = k(0.02)
    private val kMid = k(0.25)
    private val kSlow = k(1.2)
    private val kGate = k(0.004)

    // relógio e fases (double: precisão em tempos longos)
    private var time = 0.0
    private var phHum1 = 0.0
    private val phPad = DoubleArray(5)
    private var phRiser1 = 0.0
    private var phRiser2 = 0.0
    private var phCl1 = 0.0
    private var phCl2 = 0.0
    private var phAl = 0.0
    private var phSiren = 0.0

    // pulso/arpejo
    private var beat = 0.0
    private var thumpT = 9.0
    private var arpT = 9.0
    private var arpPh = 0.0
    private var arpFreq = 220.0

    // ruídos
    private var rng = 0x2545F491
    private var lpRumble = 0f
    private var lpStorm = 0f

    // vozes pontuais: 0 pequeno · 1 grande · 2 batimento
    private val vKind = IntArray(MAX_VOICES) { -1 }
    private val vT = DoubleArray(MAX_VOICES)
    private val vPh = DoubleArray(MAX_VOICES)
    private val vLp = FloatArray(MAX_VOICES)

    private fun noise(): Float {
        var x = rng
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rng = x
        return (x ushr 8) / 8388608f - 1f
    }

    private fun clamp01(x: Float): Float = if (x < 0f) 0f else if (x > 1f) 1f else x

    private fun spawn(kind: Int) {
        // reaproveita uma vaga livre; se não houver, substitui a mais antiga
        var slot = -1
        var oldest = 0
        for (i in 0 until MAX_VOICES) {
            if (vKind[i] < 0) { slot = i; break }
            if (vT[i] > vT[oldest]) oldest = i
        }
        if (slot < 0) slot = oldest
        vKind[slot] = kind
        vT[slot] = 0.0
        vPh[slot] = 0.0
        vLp[slot] = 0f
    }

    private fun voiceSample(i: Int): Float {
        val t = vT[i]
        var out = 0f
        when (vKind[i]) {
            1 -> { // impacto grande
                val f = 28.0 + 42.0 * exp(-t / 0.12)
                vPh[i] += twoPi * f * dt
                val body = sin(vPh[i]).toFloat() * exp(-t / 0.28).toFloat()
                vLp[i] += (noise() - vLp[i]) * 0.10f
                out = body * 0.62f + vLp[i] * exp(-t / 0.10).toFloat() * 0.55f
                if (t > 1.6) vKind[i] = -1
            }
            0 -> { // impacto pequeno
                val f = 60.0 + 70.0 * exp(-t / 0.04)
                vPh[i] += twoPi * f * dt
                val body = sin(vPh[i]).toFloat() * exp(-t / 0.07).toFloat()
                vLp[i] += (noise() - vLp[i]) * 0.25f
                out = body * 0.30f + vLp[i] * exp(-t / 0.03).toFloat() * 0.16f
                if (t > 0.5) vKind[i] = -1
            }
            2 -> { // batimento: "tum-tum"
                vPh[i] += twoPi * 48.0 * dt
                var env = exp(-t / 0.07)
                if (t > 0.2) env += 0.75 * exp(-(t - 0.2) / 0.09)
                out = sin(vPh[i]).toFloat() * env.toFloat() * 0.5f
                if (t > 0.9) vKind[i] = -1
            }
        }
        vT[i] = t + dt
        return out
    }

    /** Gera [n] amostras mono em [-1, 1]. Chamado só pela thread de áudio. */
    fun render(out: FloatArray, n: Int) {
        val p = params
        val tMaster = p.master.coerceIn(0f, 1f)
        val tDuck = p.duck.coerceIn(0f, 1f)
        val tHeat = p.heat.coerceIn(0f, 100f) / 100f
        val tEnergy = p.energy.coerceIn(0f, 1f)
        val tTension = p.tension.coerceIn(0f, 1f)
        val tCluster = p.cluster.coerceIn(0f, 1f)
        val tStorm = if (p.storm) 1f else 0f
        val tAlarm1 = if (p.alarm == 1) 1f else 0f
        val tAlarm2 = if (p.alarm == 2) 1f else 0f

        // gatilhos pontuais (no máximo 3 por bloco, para não empilhar tudo de uma vez)
        var budget = 3
        var c = p.bigImpacts.getAndSet(0)
        while (c > 0 && budget > 0) { spawn(1); c--; budget-- }
        c = p.smallImpacts.getAndSet(0)
        while (c > 0 && budget > 0) { spawn(0); c--; budget-- }
        if (p.heartbeats.getAndSet(0) > 0) spawn(2)

        for (i in 0 until n) {
            sMaster += (tMaster - sMaster) * kMid
            sDuck += (tDuck - sDuck) * kMid
            sHeat += (tHeat - sHeat) * kMid
            sEnergy += (tEnergy - sEnergy) * kMid
            sTension += (tTension - sTension) * kSlow
            sCluster += (tCluster - sCluster) * kMid
            sStorm += (tStorm - sStorm) * kMid
            sAlarm1 += (tAlarm1 - sAlarm1) * kMid
            sAlarm2 += (tAlarm2 - sAlarm2) * kMid

            val t = time
            time = t + dt

            // ---- zumbido do reator
            val power = clamp01(sEnergy / 0.15f)                  // 0 = sem energia, 1 = normal
            val pitchDown = 0.55f + 0.45f * power
            val f0 = (48.0 + 32.0 * sHeat) * pitchDown
            phHum1 += twoPi * f0 * dt
            if (phHum1 > twoPi) phHum1 -= twoPi
            // fundamental grave + harmônicos: o alto-falante do celular quase não reproduz abaixo de ~120 Hz,
            // então a energia audível do zumbido vem dos harmônicos (96 a 300 Hz)
            val ph = phHum1
            var hum = (sin(ph) + 0.7 * sin(2.0 * ph) + 0.5 * sin(3.0 * ph) +
                0.35 * sin(4.0 * ph) + 0.22 * sin(5.0 * ph) + 0.14 * sin(6.0 * ph)).toFloat()
            val unstable = clamp01((sHeat - 0.6f) / 0.4f)
            val lfo = sin(twoPi * (6.0 + 5.0 * sHeat) * t).toFloat()
            hum *= 1f - 0.5f * unstable * (0.5f + 0.5f * lfo)
            hum *= 0.045f * (0.45f + 0.55f * power)

            // ---- ruídos graves: casa do reator e chuva de meteoros
            val nz = noise()
            lpRumble += (nz - lpRumble) * 0.03f
            lpStorm += (nz - lpStorm) * 0.12f
            val stormPulse = 0.65f + 0.35f * sin(twoPi * 1.7 * t).toFloat()
            val rumble = lpRumble * (0.5f + 1.1f * sHeat) + lpStorm * 0.16f * sStorm * stormPulse

            // ---- trilha por camadas
            val tn = sTension
            var music = 0f
            val padGain = (tn * tn).coerceAtMost(1f) * 0.2f
            if (padGain > 0.0005f) {
                val breathe = 0.75f + 0.25f * sin(twoPi * 0.11 * t).toFloat()
                for (v in 0 until 4) {
                    phPad[v] += twoPi * PAD_NOTES[v] * dt
                    val trem = 0.6f + 0.4f * sin(twoPi * (0.07 + 0.05 * v) * t + v).toFloat()
                    music += sin(phPad[v]).toFloat() * trem * 0.25f
                }
                // nota dissonante (si bemol contra o lá) entra com a tensão alta
                phPad[4] += twoPi * 233.08 * dt
                music += sin(phPad[4]).toFloat() * clamp01((tn - 0.55f) / 0.35f) * 0.22f
                music *= padGain * breathe
            }

            val bpm = 66.0 + 54.0 * tn
            val prevBeat = beat
            beat += bpm / 60.0 * dt
            if (beat.toInt() > prevBeat.toInt()) thumpT = 0.0
            if ((beat * 2.0).toInt() > (prevBeat * 2.0).toInt()) {
                arpT = 0.0
                val r = (noise() * 0.5f + 0.5f) * ARP_NOTES.size
                arpFreq = ARP_NOTES[r.toInt().coerceIn(0, ARP_NOTES.size - 1)]
            }
            val pulseLayer = clamp01((tn - 0.35f) / 0.3f)
            if (pulseLayer > 0.001f && thumpT < 0.8) {
                val f = 52.0 + 40.0 * exp(-thumpT / 0.03)
                arpPhThump += twoPi * f * dt
                music += sin(arpPhThump).toFloat() * exp(-thumpT / 0.16).toFloat() * 0.3f * pulseLayer
            }
            thumpT += dt
            val arpLayer = clamp01((tn - 0.6f) / 0.3f)
            if (arpLayer > 0.001f && arpT < 0.6) {
                arpPh += twoPi * arpFreq * dt
                val e = exp(-arpT / 0.12).toFloat()
                music += (sin(arpPh).toFloat() + 0.25f * sin(2.0 * arpPh).toFloat()) * e * 0.07f * arpLayer
            }
            arpT += dt
            val riserLayer = clamp01((tn - 0.75f) / 0.25f)
            if (riserLayer > 0.001f) {
                phRiser1 += twoPi * 880.0 * dt
                phRiser2 += twoPi * 932.33 * dt
                val trem = 0.5f + 0.5f * sin(twoPi * (4.0 + 4.0 * tn) * t).toFloat()
                music += (sin(phRiser1).toFloat() + sin(phRiser2).toFloat()) * 0.025f * riserLayer * trem
            }

            // ---- aglomerado violeta: drone estranho que oscila
            var cl = 0f
            if (sCluster > 0.002f) {
                phCl1 += twoPi * (130.0 + 18.0 * sin(twoPi * 0.25 * t)) * dt
                phCl2 += twoPi * 195.5 * dt
                val trem = 0.6f + 0.4f * sin(twoPi * 3.0 * t).toFloat()
                cl = (sin(phCl1).toFloat() + 0.7f * sin(phCl2).toFloat()) * 0.07f * sCluster * trem
            }

            // ---- alarmes
            var alarm = 0f
            if (sAlarm1 > 0.002f) {
                val cyc = t % 1.2
                val gate = if (cyc < 0.16 || (cyc in 0.2..0.36)) 1f else 0f
                sGate += (gate - sGate) * kGate
                val f = if (cyc < 0.18) 880.0 else 660.0
                phAl += twoPi * f * dt
                alarm += (sin(phAl).toFloat() + 0.3f * sin(3.0 * phAl).toFloat()) * 0.12f * sAlarm1 * sGate
            }
            if (sAlarm2 > 0.002f) {
                phSiren += twoPi * (700.0 + 300.0 * sin(twoPi * 1.1 * t)) * dt
                alarm += (sin(phSiren).toFloat() + 0.3f * sin(3.0 * phSiren).toFloat()) * 0.11f * sAlarm2
            }

            // ---- vozes pontuais
            var vox = 0f
            for (v in 0 until MAX_VOICES) if (vKind[v] >= 0) vox += voiceSample(v)

            val mix = (hum + rumble * 0.22f + music + cl + alarm + vox) * sMaster * sDuck
            val y = tanh(1.25f * mix) * OUT_GAIN
            out[i] = y
        }
    }

    private var arpPhThump = 0.0

    companion object {
        const val MAX_VOICES = 8
        const val OUT_GAIN = 0.85f
        private val PAD_NOTES = doubleArrayOf(110.0, 164.81, 220.0, 261.63)
        private val ARP_NOTES = doubleArrayOf(220.0, 261.63, 329.63, 392.0, 440.0, 523.25)
    }
}
