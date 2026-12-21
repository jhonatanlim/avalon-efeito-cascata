package br.com.jhonatan.avalon.engine

import kotlin.math.PI

/**
 * Todos os números de equilíbrio do jogo num lugar só.
 * Quer deixar o jogo mais fácil ou mais difícil? Mexa aqui.
 */
object Balance {
    val TWO_PI: Float = (2.0 * PI).toFloat()

    /** Segundos para o holograma dar uma volta completa (uma volta = uma chuva de meteoros). */
    const val ROTATION_SECONDS = 26f

    // ---- Mostrar a temperatura também como barra? O prompt pede que só a cor do
    // botão RESFRIAR indique o calor; mude para true se quiser a barra de °C.
    const val SHOW_TEMPERATURE_BAR = false

    // ---- Chuva de meteoros (cada uma é mais forte que a anterior)
    const val METEORS_BASE = 8
    const val METEORS_PER_LEVEL = 2
    const val MAX_METEORS = 56
    const val SHOWER_SPAN = 5.5f            // meteoros caem durante ~5,5 s
    const val SHOWER_DAMAGE_BASE = 30f      // % de escudo drenado na chuva FORÇA 1
    const val SHOWER_DAMAGE_STEP = 6f       // + isto a cada nível
    const val SHOWER_DAMAGE_MAX = 94f       // chuvas fortes deixam só "poucos por cento"
    const val THROUGH_BELOW = 22f           // abaixo disto de escudo, meteoros atravessam
    const val THROUGH_MAX = 0.7f
    const val HULL_PER_METEOR = 0.4f

    // ---- Escudo, regeneração e demanda
    const val DEMAND_BASE = 5f              // "DEMANDA 5%"
    const val DEMAND_STEP = 1.6f            // cada regeneração custa isto a mais que a anterior
    const val DEMAND_CAP = 26f              // teto do custo acumulado das regenerações
    const val DEMAND_TO_DRAIN = 0.075f       // % de energia gasta por segundo = demanda * isto
    const val REGEN_START = 4.6f            // % de escudo por segundo (demanda mínima)
    const val REGEN_SLOWDOWN = 0.13f        // quanto a regeneração desacelera por ponto de demanda
    const val REGEN_MIN = 0.5f
    const val VENT_DEMAND_BONUS = 1.4f      // ventilar sobe a demanda
    const val VENT_BONUS_DECAY = 0.02f

    // ---- Energia
    const val ENERGY_REGEN = 2.0f

    // ---- Aglomerado energético
    const val CLUSTER_FIRST_MIN = 52f
    const val CLUSTER_FIRST_SPREAD = 16f
    const val CLUSTER_DRAIN = 5.5f          // % de energia por segundo no auge
    const val CLUSTER_DEMAND = 12f
    const val CLUSTER_HEAT = 0.9f

    // ---- Reator
    const val HEAT_START = 22f
    const val HEAT_BASE = 0.30f
    const val HEAT_PER_LEVEL = 0.025f
    const val HEAT_PER_DRAW = 0.22f         // quanto mais energia a nave puxa, mais esquenta
    const val HEAT_PASSIVE_COOL = 0.12f
    const val HEAT_WARN = 70f
    const val HEAT_CRIT = 88f
    const val CRIT_LIMIT = 12f              // segundos acima do crítico até explodir
    const val VENT_HEAT_DROP = 20f
    const val VENT_SPEED = 22f
    const val VENT_ENERGY_COST = 4f
    const val VENT_COOLDOWN = 3f

    // ---- Falhas em cascata e pontos de manutenção
    const val FIRST_POINT_AT = 10f          // o primeiro ponto vermelho é o da CÁPSULA
    const val WEAR_FIRST_DELAY = 26f
    const val MAX_FAILURES = 5
    const val MIN_SPAWN_GAP = 3.5f
    const val CASCADE_MULT = 0.18f
    const val CASCADE_RATE = 0.0045f        // chance por segundo, por falha ativa
    const val ESCALATE_AFTER = 32f          // falha esquecida piora sozinha
    const val POD_COUNT = 6

    // ---- Pontuação
    const val SCORE_PER_SECOND = 1f
    const val SCORE_PER_ROTATION = 50
    const val SCORE_PER_SHOWER = 40
    const val SCORE_PER_REPAIR = 100

    const val MILESTONE_SECONDS = 180f
}
