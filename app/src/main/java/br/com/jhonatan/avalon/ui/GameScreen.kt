package br.com.jhonatan.avalon.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.jhonatan.avalon.GameViewModel
import br.com.jhonatan.avalon.engine.Balance
import br.com.jhonatan.avalon.model.GameState
import br.com.jhonatan.avalon.model.Phase
import br.com.jhonatan.avalon.model.SystemId
import br.com.jhonatan.avalon.model.clock
import br.com.jhonatan.avalon.model.pts
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** A tela principal do jogo (sempre desenhada; menu, pausa e fim aparecem por cima). */
@Composable
fun GameScreen(vm: GameViewModel, state: GameState) {
    val renderer = remember { HologramRenderer() }
    val density = LocalDensity.current.density

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TopBar(vm, state)
            StatsRow(state)
            Stage(vm, state, renderer, density, Modifier.weight(1f))
            Legend(state, vm.frame)
            BankStrip(
                frame = vm.frame, state = state,
                onShop = { vm.openShop() },
                onShield = { vm.spendOnShield() },
                onRepair = { vm.spendOnRepair() },
                onEconomy = { vm.toggleEconomy() },
                onCapacitor = { vm.fireCapacitor() },
                onInjetor = { vm.useInjetor() },
                onQuantico = { vm.useQuantico() }
            )
            Bars(state)
            VentButton(vm, state)
            LogPanel(state)
        }
        // vidro trincado, alerta vermelho e blecaute por cima de tudo (sem captar toques)
        ScreenFx(vm.frame, state)
    }
}

// ---------------------------------------------------------------------- topo

@Composable
private fun TopBar(vm: GameViewModel, state: GameState) {
    var restartArmed by remember { mutableStateOf(false) }
    LaunchedEffect(restartArmed) {
        if (restartArmed) {
            delay(2500)
            restartArmed = false
        }
    }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Mono("AVALON · EFEITO CASCATA", Pal.Ink, 13, bold = true, spacing = 1.5f, maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Canvas(modifier = Modifier.size(8.dp)) {
                    if (vm.frame.intValue >= 0) {
                        val now = SystemClock.uptimeMillis() / 1000f
                        drawCircle(color = Pal.Green, alpha = 0.55f + 0.45f * sin(now * 3f))
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                Mono("IA SEMPRE ATIVA", Pal.Green, 10, spacing = 1.5f, maxLines = 1)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TopIconButton(if (state.muted) TopIcon.SOUND_OFF else TopIcon.SOUND_ON, active = state.muted) {
                vm.toggleMute()
            }
            TopIconButton(if (state.phase == Phase.PAUSADO) TopIcon.PLAY else TopIcon.PAUSE) {
                vm.togglePause()
            }
            // reiniciar pede um segundo toque (evita perder a partida sem querer)
            TopIconButton(TopIcon.RESTART, active = restartArmed) {
                if (restartArmed) {
                    restartArmed = false
                    vm.restart()
                } else {
                    restartArmed = true
                }
            }
        }
    }
}

@Composable
private fun StatsRow(state: GameState) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Mono("TEMPO ${clock(state.elapsed.toInt())}", Pal.Muted, 11, spacing = 1f, maxLines = 1)
        Mono("ROTAÇÃO ${state.rotations}", Pal.Muted, 11, spacing = 1f, maxLines = 1)
        Mono("PONTOS ${pts(state.score)}", Pal.Cyan, 11, bold = true, spacing = 1f, maxLines = 1)
    }
}

// ---------------------------------------------------------------------- holograma e borda

@Composable
private fun Stage(
    vm: GameViewModel,
    state: GameState,
    renderer: HologramRenderer,
    density: Float,
    modifier: Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    val cam = renderer.cam
    var altered by remember { mutableStateOf(false) }
    var selected by remember { mutableIntStateOf(-1) }
    var selStamp by remember { mutableIntStateOf(0) }
    val lastTap = remember { FloatArray(3) } // instante, x, y do último toque (para o toque duplo)

    fun resetView() {
        cam.reset()
        altered = false
        selected = -1
        renderer.selected = -1
    }
    // voltar ao menu zera a câmera; o cartão do sistema some sozinho depois de alguns segundos
    LaunchedEffect(state.phase) { if (state.phase == Phase.MENU) resetView() }
    LaunchedEffect(selStamp) {
        if (selected >= 0) {
            delay(4500)
            selected = -1
            renderer.selected = -1
        }
    }
    val signalUp = state.signalLeft > 0f
    val cardVisible = selected >= 0 && !signalUp && state.phase == Phase.JOGANDO

    Box(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                // lê o contador de quadros: o tremor é recalculado a cada quadro sem recompor a tela
                val f = vm.frame.intValue
                val dark = blackoutLevel(state.energy)
                val amp = maxOf(vm.shakeLevel(), 0.22f * dark) * 5f * density
                if (amp > 0f) {
                    // com o blecaute a imagem "treme" em degraus (cerca de 9 por segundo), não a cada quadro
                    val seed = if (vm.shakeLevel() > 0.22f * dark) f else (SystemClock.uptimeMillis() / 110L).toInt()
                    translationX = noise1(seed) * amp
                    translationY = noise1(seed + 977) * amp
                }
            }
            .clip(shape)
            .background(Color(0x99020D18))
    ) {
        // o holograma: toque num ponto vermelho conserta; toque num sistema mostra o estado;
        // arrastar gira, pinça amplia, toque duplo volta ao normal
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        cam.gesture(
                            centroid.x, centroid.y, pan.x, pan.y, zoom,
                            size.width.toFloat(), size.height.toFloat()
                        )
                        altered = cam.altered
                    }
                }
                .pointerInput(vm) {
                    detectTapGestures(onTap = { offset ->
                        val t = SystemClock.uptimeMillis().toFloat()
                        val dx = offset.x - lastTap[1]
                        val dy = offset.y - lastTap[2]
                        if (t - lastTap[0] < 320f && dx * dx + dy * dy < 3600f * density * density) {
                            lastTap[0] = 0f
                            resetView()
                        } else {
                            lastTap[0] = t
                            lastTap[1] = offset.x
                            lastTap[2] = offset.y
                            val id = renderer.hitTest(offset.x, offset.y)
                            if (id >= 0) {
                                vm.openRepair(id)
                            } else {
                                val code = renderer.systemAt(offset.x, offset.y)
                                selected = code
                                renderer.selected = code
                                selStamp++
                            }
                        }
                    })
                }
        ) {
            if (vm.frame.intValue >= 0) {
                val now = SystemClock.uptimeMillis() / 1000f
                renderer.draw(this, vm.displayWorld, vm.displayRoll, now, density)
            }
        }
        // a BORDA que muda de cor e intensidade (não captura toques)
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (vm.frame.intValue >= 0) {
                drawEdge(state, SystemClock.uptimeMillis() / 1000f)
            }
        }
        // interferência e linhas de varredura do holograma (não captura toques)
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (vm.frame.intValue >= 0 && state.phase != Phase.MENU) {
                drawInterference(state.shield, state.hull, vm.shakeLevel(), SystemClock.uptimeMillis() / 1000f)
            }
        }
        // rótulos
        Column(
            modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            val level = if (state.showerActive) state.showerLevel else state.showerLevel + 1
            Chip(
                text = if (state.showerActive) "FORÇA $level" else "PRÓXIMA: FORÇA $level",
                color = Pal.storm(level)
            )
            if (state.flare > 0f) Chip(text = "ERUPÇÃO SOLAR ${kotlin.math.ceil(state.flare).toInt()}s", color = Pal.Orange)
            if (state.glitch > 0f) Chip(text = "SENSORES INSTÁVEIS", color = Pal.Red)
        }
        if (state.phase == Phase.JOGANDO) {
            Radar(
                frame = vm.frame, world = { vm.displayWorld }, state = state,
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
            )
        }
        if (signalUp && state.phase == Phase.JOGANDO) {
            SignalButton(
                frame = vm.frame, secondsLeft = state.signalLeft,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
                onTap = { vm.respondSignal() }
            )
        }
        if (cardVisible) {
            SystemCard(
                code = selected, state = state,
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
            )
        }
        if (altered) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 8.dp, bottom = if (cardVisible) 86.dp else 8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xCC010A12))
                    .border(1.dp, Pal.Cyan.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .pointerInput(Unit) { detectTapGestures(onTap = { resetView() }) }
                    .padding(horizontal = 9.dp, vertical = 5.dp)
            ) {
                Mono("↺ VISTA", Pal.Cyan, 11, bold = true, spacing = 1f, maxLines = 1)
            }
        }
        Box(modifier = Modifier.align(Alignment.TopEnd).padding(10.dp)) {
            val arrow = when {
                state.demandTrend > 0 -> " ↑"
                state.demandTrend < 0 -> " ↓"
                else -> ""
            }
            Chip(text = "DEMANDA ${state.demand}%$arrow", color = Pal.ventButton(state.demand * 2.4f))
        }
        if (state.points.isNotEmpty() && state.phase == Phase.JOGANDO && !signalUp && !cardVisible) {
            Box(modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp)) {
                Mono("TOQUE NO PONTO VERMELHO PARA CONSERTAR", Pal.Red, 10, spacing = 1f, maxLines = 1)
            }
        }
    }
}

/** Palavra para o calor do reator (a barra numérica fica escondida de propósito; aqui é só uma pista). */
private fun heatWord(heat: Float): Pair<String, Color> = when {
    heat < 35f -> "FRIO" to Pal.Green
    heat < 55f -> "MORNO" to Pal.Green
    heat < Balance.HEAT_WARN -> "QUENTE" to Pal.Amber
    heat < Balance.HEAT_CRIT -> "MUITO QUENTE" to Pal.Orange
    else -> "CRÍTICO" to Pal.Red
}

/**
 * Cartão com o estado do sistema que o jogador tocou no holograma: nome, se está operacional ou em falha
 * (e a gravidade) e uma leitura do que aquele sistema controla.
 */
@Composable
private fun SystemCard(code: Int, state: GameState, modifier: Modifier) {
    val sys = if (code >= 100) SystemId.CAPSULAS else SystemId.values().getOrNull(code) ?: return
    val sev = state.systemSeverity.getOrElse(sys.ordinal) { 0 }
    val statusColor = when (sev) {
        0 -> Pal.Green
        1 -> Pal.Amber
        else -> Pal.Red
    }
    val status = if (sev == 0) "OPERACIONAL" else "FALHA · GRAVIDADE $sev"
    var metricColor = Pal.Muted
    val metric = when (sys) {
        SystemId.ENERGIA -> "ENERGIA ${state.energy.roundToInt()}% · DEMANDA ${state.demand}%"
        SystemId.GRAVIDADE -> if (sev == 0) "Anel girando estável" else "Anel desequilibrado"
        SystemId.SUPORTE_VIDA -> if (sev == 0) "Ar e temperatura estáveis" else "Ar da nave instável"
        SystemId.NAVEGACAO -> "ROTAÇÃO ${state.rotations} · TEMPO ${clock(state.elapsed.toInt())}"
        SystemId.REATOR -> {
            val (word, c) = heatWord(state.heat)
            metricColor = c
            "NÚCLEO $word"
        }
        SystemId.ESCUDO -> {
            val trend = when {
                state.shieldTrend < 0 -> " · caindo"
                state.shieldTrend > 0 || state.regenerating -> " · regenerando"
                else -> ""
            }
            metricColor = Pal.shield(state.shield)
            "ESCUDO ${state.shield.roundToInt()}%$trend"
        }
        SystemId.COMUNICACOES -> when {
            state.signalLeft > 0f -> "SINAL DETECTADO · ${kotlin.math.ceil(state.signalLeft).toInt()}s"
            sev == 0 -> "Antena em silêncio"
            else -> "Antena danificada"
        }
        SystemId.CAPSULAS -> "RESTAURADAS ${state.podsOk}/${Balance.POD_COUNT}"
    }
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .widthIn(max = 196.dp)
            .clip(shape)
            .background(Color(0xDD010A12))
            .border(1.dp, statusColor.copy(alpha = 0.7f), shape)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Mono(sys.rotulo.uppercase(), Pal.Ink, 11, bold = true, spacing = 1f, maxLines = 1)
        Mono(status, statusColor, 11, bold = true, spacing = 1f, maxLines = 1)
        Mono(metric, metricColor, 11, spacing = 0.5f, maxLines = 1)
    }
}

/** Botão do sinal de uma nave à deriva: aparece só durante a janela do evento. */
@Composable
private fun SignalButton(
    frame: androidx.compose.runtime.MutableIntState,
    secondsLeft: Float,
    modifier: Modifier,
    onTap: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(0xCC010A12))
            .drawBehind {
                if (frame.intValue >= 0) {
                    val now = SystemClock.uptimeMillis() / 1000f
                    val pulse = 0.5f + 0.5f * sin(now * 7f)
                    drawRect(color = Pal.Cyan, alpha = 0.10f + 0.18f * pulse)
                    drawRoundRect(
                        color = Pal.Cyan, cornerRadius = CornerRadius(12.dp.toPx()),
                        alpha = 0.55f + 0.45f * pulse, style = Stroke(width = 2.dp.toPx())
                    )
                }
            }
            .pointerInput(Unit) { detectTapGestures(onPress = { onTap() }) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Mono(
            "SINAL · RESPONDER ${kotlin.math.ceil(secondsLeft).toInt()}s",
            Pal.Cyan, 13, bold = true, spacing = 1f, maxLines = 1
        )
    }
}

@Composable
private fun Chip(text: String, color: Color) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(Color(0x99010A12))
            .border(1.dp, color.copy(alpha = 0.6f), shape)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Mono(text, color, 11, bold = true, spacing = 1f, maxLines = 1)
    }
}

/**
 * A borda do holograma:
 *  - escudo cheio: verde; caindo: amarelo -> laranja -> vermelho, mais grossa e brilhante quanto pior;
 *  - tempestade de meteoros e reator muito quente intensificam;
 *  - dentro do aglomerado: roxa com vermelho pulsando.
 */
private fun DrawScope.drawEdge(st: GameState, now: Float) {
    val shield = st.shield
    var a = Pal.shield(shield)
    var b = a
    val bad = (1f - shield / 100f).coerceIn(0f, 1f)
    var widthDp = 1.8f + bad * 3f
    var glow = 0.22f + bad * 0.5f

    if (st.showerActive) {
        b = Pal.storm(st.showerLevel)
        widthDp += 0.8f
        glow = min(0.9f, glow + 0.25f)
    }
    if (st.heat > 70f) {
        b = Pal.mix(b, Pal.Red, ((st.heat - 70f) / 25f).coerceIn(0f, 0.85f))
        glow = min(0.92f, glow + 0.2f)
    }
    val ck = st.clusterEnv
    if (ck > 0.03f) {
        a = Pal.mix(a, Pal.Violet, 0.35f + 0.65f * ck)
        b = Pal.mix(b, Pal.Red, 0.3f + 0.7f * ck)
        widthDp += 2.6f * ck
        glow = min(0.95f, glow + 0.45f * ck)
    }
    if (st.phase == Phase.EXPLODINDO || st.phase == Phase.FIM) {
        a = Pal.Red
        b = Pal.Amber
        widthDp = 4f
        glow = 0.9f
    }
    val pulse = when {
        ck > 0.35f -> 0.5f + 0.5f * sin(now * 9f)
        shield <= 25f || st.showerActive || st.heat >= Balance.HEAT_CRIT -> 0.5f + 0.5f * sin(now * 5f)
        else -> 1f
    }
    val gl = glow * (0.55f + 0.45f * pulse)
    val w = widthDp * density
    val inset = 5f * density
    val tl = Offset(inset, inset)
    val sz = Size(size.width - 2f * inset, size.height - 2f * inset)
    val corner = CornerRadius(14f * density)
    val brush = Brush.linearGradient(
        colors = listOf(a, b, a),
        start = Offset.Zero,
        end = Offset(size.width, size.height)
    )
    drawRoundRect(brush = brush, topLeft = tl, size = sz, cornerRadius = corner, alpha = gl * 0.22f, style = Stroke(width = w * 4.2f))
    drawRoundRect(brush = brush, topLeft = tl, size = sz, cornerRadius = corner, alpha = gl * 0.5f, style = Stroke(width = w * 2.2f))
    drawRoundRect(brush = brush, topLeft = tl, size = sz, cornerRadius = corner, alpha = 0.95f, style = Stroke(width = w))
}

// ---------------------------------------------------------------------- barras

@Composable
private fun Bars(state: GameState) {
    val energyColor = when {
        state.energy < 15f -> Pal.Red
        state.energy < 35f -> Pal.Amber
        else -> Pal.Cyan
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        StatBar("ESCUDO", state.shield, Pal.shield(state.shield), "${state.shield.roundToInt()}%")
        StatBar("ENERGIA", state.energy, energyColor, "${state.energy.roundToInt()}%")
        StatBar("CASCO", state.hull, Pal.level(state.hull), "${state.hull.roundToInt()}%")
        // O prompt pede que o calor apareça só na cor do botão RESFRIAR; a barra é opcional (Balance.SHOW_TEMPERATURE_BAR).
        if (Balance.SHOW_TEMPERATURE_BAR) {
            StatBar("REATOR", state.heat, Pal.ventButton(state.heat), "${(400 + state.heat * 17f).roundToInt()}°C")
        }
    }
}

// ---------------------------------------------------------------------- botão RESFRIAR

@Composable
private fun VentButton(vm: GameViewModel, state: GameState) {
    val color = Pal.ventButton(state.heat)
    val critical = state.heat >= Balance.HEAT_CRIT
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(shape)
            .drawBehind {
                if (vm.frame.intValue >= 0) {
                    val now = SystemClock.uptimeMillis() / 1000f
                    val pulse = if (critical) 0.5f + 0.5f * sin(now * 10f) else 0f
                    drawRect(color = color, alpha = 0.16f + 0.24f * pulse)
                    if (state.ventReady < 1f) {
                        drawRect(
                            color = Color.Black, size = Size(size.width * (1f - state.ventReady), size.height),
                            alpha = 0.4f
                        )
                    }
                    val inset = 2.dp.toPx()
                    val tl = Offset(inset, inset)
                    val sz = Size(size.width - 2f * inset, size.height - 2f * inset)
                    val corner = CornerRadius(15.dp.toPx())
                    drawRoundRect(
                        color = color, topLeft = tl, size = sz, cornerRadius = corner,
                        alpha = 0.12f + 0.2f * pulse, style = Stroke(width = 8.dp.toPx())
                    )
                    drawRoundRect(
                        color = color, topLeft = tl, size = sz, cornerRadius = corner,
                        alpha = 0.95f, style = Stroke(width = 2.dp.toPx() + 2.dp.toPx() * pulse)
                    )
                }
            }
            .pointerInput(vm) { detectTapGestures(onPress = { vm.vent() }) },
        contentAlignment = Alignment.Center
    ) {
        Mono(
            text = if (state.energy < 2f) "SEM ENERGIA" else "RESFRIAR",
            color = color, size = 20, bold = true, align = TextAlign.Center, spacing = 5f, maxLines = 1
        )
    }
}

// ---------------------------------------------------------------------- registro da IA

@Composable
private fun LogPanel(state: GameState) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (state.battUnlocked) 60.dp else 92.dp)
            .clip(shape)
            .background(Color(0x66010A12))
            .border(1.dp, Pal.Cyan.copy(alpha = 0.18f), shape)
            .padding(8.dp)
            .clipToBounds(),
        verticalArrangement = Arrangement.Bottom
    ) {
        val lines = state.log.takeLast(if (state.battUnlocked) 3 else 4)
        for (i in lines.indices) {
            val l = lines[i]
            val base = when (l.level) {
                1 -> Pal.Amber
                2 -> Pal.Red
                3 -> Pal.Green
                4 -> Pal.VioletLight
                else -> Pal.Ink
            }
            val age = lines.size - 1 - i
            Mono(
                text = "${l.time}  ${l.text}",
                color = base.copy(alpha = (1f - age * 0.2f).coerceAtLeast(0.4f)),
                size = 11,
                maxLines = 2
            )
        }
    }
}
