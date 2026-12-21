package br.com.jhonatan.avalon.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.jhonatan.avalon.GameViewModel
import br.com.jhonatan.avalon.engine.RepairSession
import br.com.jhonatan.avalon.model.MinigameKind
import kotlin.math.ceil
import kotlin.math.sin

private val NODE_COLORS = arrayOf(Pal.Cyan, Pal.Green, Pal.Amber, Pal.VioletLight)

private fun kindTitle(kind: MinigameKind): String = when (kind) {
    MinigameKind.CIRCUITOS -> "SEQUÊNCIA DE CIRCUITOS"
    MinigameKind.PULSO -> "SINCRONIA DE PULSO"
    MinigameKind.PRESSAO -> "CALIBRAÇÃO DE PRESSÃO"
}

/** Área que reage ao toque no instante em que o dedo encosta (melhor para minigames de tempo). */
@Composable
private fun PressBox(
    key: Any,
    modifier: Modifier,
    onPress: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    val callback by rememberUpdatedState(onPress)
    Box(
        modifier = modifier.pointerInput(key) {
            detectTapGestures(onPress = { callback() })
        },
        contentAlignment = Alignment.Center,
        content = content
    )
}

/**
 * Janela do minigame de reparo. A simulação do jogo fica pausada enquanto ela está aberta
 * (o GameViewModel só avança o mundo quando não há reparo aberto).
 */
@Composable
fun RepairOverlay(vm: GameViewModel, session: RepairSession) {
    var tick by remember(session) { mutableIntStateOf(0) }

    // relógio do minigame: um passo por quadro
    LaunchedEffect(session) {
        var last = 0L
        while (true) {
            withFrameNanos { t ->
                if (last != 0L) session.update(((t - last) / 1_000_000_000f).coerceAtMost(0.05f))
                last = t
                tick++
            }
        }
    }
    val frameNow = tick // lido na composição: recompõe a cada quadro

    // avisa o motor uma única vez quando termina (sucesso ou falha)
    LaunchedEffect(session.status) {
        if (session.finished) vm.onRepairFinished(session)
    }

    val card = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xDD01060D))
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .padding(16.dp)
                .widthIn(max = 420.dp)
                .offset(x = (sin(frameNow * 1.9f) * 9f * session.shake).dp)
                .clip(card)
                .background(Color(0xF0041A2A))
                .border(1.dp, Pal.CyanDim, card)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Mono("REPARO EM ANDAMENTO", Pal.Red, 11, spacing = 3f)
            Mono(session.system.rotulo.uppercase(), Pal.Ink, 18, bold = true, spacing = 1f)
            Mono(kindTitle(session.kind), Pal.Cyan, 12, spacing = 2f)

            val timeFrac = if (session.timeLimit > 0f) session.timeLeft / session.timeLimit else 0f
            StatBar(
                label = "TEMPO",
                pct = timeFrac * 100f,
                color = when {
                    timeFrac < 0.2f -> Pal.Red
                    timeFrac < 0.5f -> Pal.Amber
                    else -> Pal.Cyan
                },
                valueText = "${ceil(session.timeLeft).toInt()}s"
            )
            StatBar(
                label = "PROGRESSO",
                pct = session.progress * 100f,
                color = Pal.Green,
                valueText = "${(session.progress * 100f).toInt()}%"
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Mono("ERROS", Pal.Muted, 11, Modifier.width(64.dp), spacing = 1.5f)
                for (i in 0 until session.maxFaults) {
                    Box(
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(if (i < session.faults) Pal.Red else Pal.Red.copy(alpha = 0.18f))
                    )
                }
            }

            // IMPORTANTE: o estado da sessão (agulha, ponteiro, nó aceso...) são campos comuns do
            // Kotlin, que o Compose não observa. Com o "strong skipping" (padrão no Kotlin 2.x) um
            // corpo que recebe só a sessão é PULADO a cada quadro e o desenho congela. Por isso
            // cada corpo recebe o estado como valores simples, que mudam a cada quadro e forçam
            // a recomposição e o redesenho.
            when (session.kind) {
                MinigameKind.CIRCUITOS -> CircuitsBody(session, litNode = session.litNode)
                MinigameKind.PULSO -> PulseBody(
                    session,
                    needle = session.needle,
                    zoneStart = session.zoneStart,
                    zoneWidth = session.zoneWidth,
                    hits = session.hits
                )
                MinigameKind.PRESSAO -> PressureBody(
                    session,
                    pointer = session.pointer,
                    bandLow = session.bandLow,
                    bandHigh = session.bandHigh
                )
            }

            when (session.status) {
                RepairSession.Status.SUCESSO -> {
                    Mono(session.message, Pal.Green, 14, Modifier.fillMaxWidth(), bold = true, align = TextAlign.Center)
                    GameButton("CONCLUIR", Pal.Green, Modifier.fillMaxWidth(), filled = true) { vm.closeRepair() }
                }
                RepairSession.Status.FALHOU -> {
                    Mono(session.message, Pal.Red, 13, Modifier.fillMaxWidth(), bold = true, align = TextAlign.Center)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GameButton("TENTAR DE NOVO", Pal.Amber, Modifier.weight(1f), filled = true) { vm.retryRepair() }
                        GameButton("SAIR", Pal.Muted, Modifier.weight(1f)) { vm.closeRepair() }
                    }
                }
                else -> {
                    Mono(session.message, Pal.Ink, 13, Modifier.fillMaxWidth(), align = TextAlign.Center)
                    GameButton("DESISTIR", Pal.Muted, Modifier.fillMaxWidth()) { vm.closeRepair() }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------- a) sequência de circuitos

@Composable
private fun CircuitsBody(s: RepairSession, litNode: Int) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        for (r in 0 until 2) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (c in 0 until 2) {
                    val i = r * 2 + c
                    val lit = litNode == i
                    val col = NODE_COLORS[i]
                    val shape = RoundedCornerShape(18.dp)
                    PressBox(
                        key = s,
                        modifier = Modifier
                            .size(92.dp)
                            .clip(shape)
                            .background(col.copy(alpha = if (lit) 0.95f else 0.16f))
                            .border(
                                if (lit) 4.dp else 2.dp,
                                if (lit) Color.White else col.copy(alpha = 0.55f),
                                shape
                            ),
                        // tapNode já ignora o toque quando não é a vez do jogador
                        onPress = { s.tapNode(i) },
                        content = {}
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------- b) sincronia de pulso

@Composable
private fun PulseBody(s: RepairSession, needle: Float, zoneStart: Float, zoneWidth: Float, hits: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Canvas(modifier = Modifier.fillMaxWidth().height(64.dp)) {
            val w = size.width
            val h = size.height
            drawRoundRect(color = Pal.Cyan.copy(alpha = 0.12f), cornerRadius = CornerRadius(12.dp.toPx()))
            drawRoundRect(
                color = Pal.Green.copy(alpha = 0.5f),
                topLeft = Offset(w * zoneStart, 0f),
                size = Size(w * zoneWidth, h),
                cornerRadius = CornerRadius(8.dp.toPx())
            )
            val nx = w * needle
            drawLine(
                color = Color.White, start = Offset(nx, 0f), end = Offset(nx, h),
                strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            for (i in 0 until s.needed) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(if (i < hits) Pal.Green else Pal.Green.copy(alpha = 0.18f))
                )
            }
        }
        val shape = RoundedCornerShape(14.dp)
        PressBox(
            key = s,
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .clip(shape)
                .background(Pal.Cyan.copy(alpha = 0.2f))
                .border(2.dp, Pal.Cyan, shape),
            onPress = { s.tapPulse() }
        ) {
            Mono("SINCRONIZAR", Pal.Cyan, 18, bold = true, spacing = 4f, align = TextAlign.Center)
        }
    }
}

// ---------------------------------------------------------------------- c) calibração de pressão

@Composable
private fun PressureBody(s: RepairSession, pointer: Float, bandLow: Float, bandHigh: Float) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(modifier = Modifier.width(72.dp).height(190.dp)) {
            val w = size.width
            val h = size.height
            drawRoundRect(color = Pal.Cyan.copy(alpha = 0.12f), cornerRadius = CornerRadius(12.dp.toPx()))
            // faixa segura (0 embaixo, 1 em cima)
            drawRect(
                color = Pal.Green.copy(alpha = 0.45f),
                topLeft = Offset(0f, h * (1f - bandHigh)),
                size = Size(w, h * (bandHigh - bandLow))
            )
            val py = h * (1f - pointer)
            drawLine(
                color = Color.White, start = Offset(0f, py), end = Offset(w, py),
                strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val shape = RoundedCornerShape(14.dp)
            PressBox(
                key = s,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(76.dp)
                    .clip(shape)
                    .background(Pal.Amber.copy(alpha = 0.18f))
                    .border(2.dp, Pal.Amber, shape),
                onPress = { s.nudgePressure(true) }
            ) {
                Mono("+  AUMENTAR", Pal.Amber, 15, bold = true, spacing = 2f, align = TextAlign.Center)
            }
            PressBox(
                key = s,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(76.dp)
                    .clip(shape)
                    .background(Pal.Cyan.copy(alpha = 0.18f))
                    .border(2.dp, Pal.Cyan, shape),
                onPress = { s.nudgePressure(false) }
            ) {
                Mono("−  REDUZIR", Pal.Cyan, 15, bold = true, spacing = 2f, align = TextAlign.Center)
            }
        }
    }
}
