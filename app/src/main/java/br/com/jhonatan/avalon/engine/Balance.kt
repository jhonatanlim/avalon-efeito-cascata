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

    // ---- Baterias (liberadas na 4ª rotação)
    const val BATT_UNLOCK_ROTATION = 4
    const val BATT_DRAIN_BASE = 10f         // carga drenada por chuva = base + nível * passo
    const val BATT_DRAIN_STEP = 3f
    const val BATT_PROMPT_SECONDS = 9f      // janela em que a legenda pulsa e a IA espera a escolha
    const val BATT_SPEND_COST = 20f         // gastar no escudo ou no reparo
    const val BATT_SHIELD_BONUS = 15f       // escudo recuperado na hora
    const val BATT_SHIELD_BOOST_SECONDS = 12f
    const val BATT_REPAIR_HULL = 8f
    const val BATT_REPAIR_ENERGY = 8f
    const val BATT_ECONOMY_MULT = 1.6f
    const val BATT_CRIT_FRAC = 0.25f
    const val BATT_CRIT_REARM = 0.42f
    const val BATT_CRIT_PENALTY = 0.6f      // sem carga, o escudo sofre até +15% de dano
    const val PLASMA_HEAT = 0.5f            // a célula de plasma esquenta o reator enquanto carrega
    const val CAP_MIN_MANUAL = 8f
    const val CAP_AUTO_MIN = 12f
    const val CAP_AUTO_SHIELD = 18f         // dispara sozinho com o escudo abaixo disto
    const val CAP_AUTO_COOLDOWN = 20f
    const val CAP_GAIN = 1.5f               // % de escudo por ponto de carga do capacitor

    // ---- Créditos de engenharia
    const val VENT_CREDIT_MIN_HEAT = 50f    // só rende crédito ventilar com o reator realmente quente
    const val VENT_CREDITS = 3

    // ---- Upgrades
    const val DRONE_INTERVAL = 20f
    const val SENSOR_WARN_AT = 0.82f
    const val DODGE_CHANCE = 0.25f
    const val INJETOR_SECONDS = 18f
    const val INJETOR_COOLDOWN = 58f
    const val INJETOR_HEAT = 20f
    const val QUANTICO_SECONDS = 16f
    const val QUANTICO_COOLDOWN = 91f
    const val QUANTICO_REGEN = 4f           // % de escudo por segundo enquanto ativo

    // ---- História: registros de bordo e mensagens gravadas dos passageiros
    const val STORY_FIRST_AT = 30f          // segundos até o primeiro registro
    const val STORY_GAP_MIN = 40f
    const val STORY_GAP_SPREAD = 25f
    const val STORY_DEFER_LIMIT = 25f       // se não houver um momento calmo, o registro é descartado
    const val STORY_LOGS = 9                // quantos registros de bordo existem (em ordem)
    const val STORY_PODS = 12               // quantas mensagens gravadas de passageiros existem

    // ---- Eventos aleatórios (só em momento calmo)
    const val EVENT_MIN_ROTATION = 3
    const val EVENT_FIRST_AT = 80f
    const val EVENT_GAP_MIN = 45f
    const val EVENT_GAP_SPREAD = 35f
    const val FLARE_SECONDS = 16f
    const val FLARE_HEAT = 0.45f            // °/s a mais no reator
    const val FLARE_REGEN = 0.9f            // a regeneração do escudo fica 10% mais lenta
    const val FLARE_SOLAR = 3f              // a bateria solar carrega 3x
    const val SIGNAL_SECONDS = 12f
    const val SIGNAL_GOOD_CHANCE = 0.65f
    const val SIGNAL_CREDITS = 2
    const val SIGNAL_CHARGE = 10f           // carga extra no banco (se já liberado)
    const val SIGNAL_FAKE_ENERGY = 12f
    const val SIGNAL_FAKE_HEAT = 10f
    const val GLITCH_SECONDS = 9f
}
