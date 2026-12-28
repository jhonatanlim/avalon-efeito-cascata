package br.com.jhonatan.avalon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.jhonatan.avalon.model.DefeatReason
import br.com.jhonatan.avalon.model.GameState
import br.com.jhonatan.avalon.model.clock
import br.com.jhonatan.avalon.model.pts
import br.com.jhonatan.avalon.update.UpdateState

/** Painel escuro por cima do jogo; bloqueia os toques no que está embaixo. */
@Composable
internal fun Scrim(content: @Composable ColumnScope.() -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xE601060D))
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .padding(24.dp)
                .widthIn(max = 420.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

// ---------------------------------------------------------------------- início

private fun updateLabel(u: UpdateState): String = when (u) {
    UpdateState.Idle, is UpdateState.UpToDate, is UpdateState.Failed -> "BUSCAR ATUALIZAÇÃO"
    UpdateState.Checking -> "VERIFICANDO…"
    is UpdateState.Available -> "BAIXAR E INSTALAR"
    is UpdateState.Downloading -> "BAIXANDO…"
    is UpdateState.NeedsPermission -> "INSTALAR"
    is UpdateState.Installing -> "ABRIR O INSTALADOR"
}

private fun updateMessage(u: UpdateState): String? = when (u) {
    UpdateState.Idle -> null
    UpdateState.Checking -> "Consultando a versão mais recente…"
    is UpdateState.UpToDate -> "Você está na versão mais recente (build ${u.build})."
    is UpdateState.Available ->
        "Nova versão disponível: build ${u.build}" +
            (if (u.sizeBytes > 0) " (%.1f MB)".format(u.sizeBytes / 1_048_576.0) else "") + "."
    is UpdateState.Downloading ->
        if (u.percent >= 0) "Baixando a build ${u.build}… ${u.percent}%" else "Baixando a build ${u.build}…"
    is UpdateState.NeedsPermission ->
        "Permita que o Avalon instale apps (tela que o Android abriu), volte aqui e toque em INSTALAR."
    is UpdateState.Installing -> "Instalador aberto: confirme a instalação. Se nada abriu, toque de novo."
    is UpdateState.Failed -> u.message
}

private fun updateColor(u: UpdateState): Color = when (u) {
    is UpdateState.Available, is UpdateState.NeedsPermission -> Pal.Amber
    is UpdateState.UpToDate -> Pal.Green
    is UpdateState.Failed -> Pal.Red
    else -> Pal.Cyan
}

@Composable
fun MenuOverlay(
    state: GameState,
    versionLabel: String,
    update: UpdateState,
    onStart: () -> Unit,
    onContinue: () -> Unit,
    onUpdate: () -> Unit,
    onVoice: () -> Unit
) {
    Scrim {
        Text(
            text = "AVALON",
            color = Color(0xFFEAFCFF),
            fontSize = 46.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.SansSerif,
            letterSpacing = 10.sp
        )
        Mono("EFEITO CASCATA", Pal.Cyan, 16, bold = true, spacing = 6f, align = TextAlign.Center)
        Spacer(modifier = Modifier.height(4.dp))
        Mono(
            "Você é o engenheiro de bordo da nave Avalon. As falhas vêm em cascata: " +
                "mantenha a nave viva pelo maior tempo possível.",
            Pal.Muted, 13, align = TextAlign.Center
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Mono("COMO JOGAR", Pal.Cyan, 11, bold = true, spacing = 3f)
            Mono("• Toque nos PONTOS VERMELHOS do holograma para consertar. O tempo para durante o reparo.", Pal.Ink, 12)
            Mono("• Toque em RESFRIAR antes que o reator exploda. Ventilar gasta energia e aumenta a demanda do escudo.", Pal.Ink, 12)
            Mono("• Cada rotação traz uma chuva de meteoros mais forte que a anterior. Não existe fim: sobreviva!", Pal.Ink, 12)
            Mono("• Toque num sistema da nave para ver o estado dele. Arraste para girar o holograma, use a pinça para ampliar (ampliado, arraste para mover) e toque duas vezes para voltar.", Pal.Ink, 12)
            Mono("• De vez em quando algo acontece: erupção solar, sinal de nave à deriva ou falha nos sensores. A IA de bordo avisa e conta a história da viagem.", Pal.Ink, 12)
        }
        if (state.bestScore > 0) {
            Mono(
                "RECORDE  ${pts(state.bestScore)} pts · ${clock(state.bestTime)}",
                Pal.Amber, 13, bold = true, align = TextAlign.Center, spacing = 1f
            )
        }
        if (state.hasSave) {
            GameButton("CONTINUAR MISSÃO", Pal.Green, Modifier.fillMaxWidth(), filled = true, onClick = onContinue)
            GameButton("NOVA MISSÃO", Pal.Cyan, Modifier.fillMaxWidth(), onClick = onStart)
        } else {
            GameButton("INICIAR MISSÃO", Pal.Cyan, Modifier.fillMaxWidth(), filled = true, onClick = onStart)
        }

        // ---- atualização do jogo
        Spacer(modifier = Modifier.height(8.dp))
        Mono("VERSÃO $versionLabel", Pal.Muted, 11, Modifier.fillMaxWidth(), spacing = 1.5f, align = TextAlign.Center)
        val message = updateMessage(update)
        if (message != null) {
            Mono(message, updateColor(update), 12, Modifier.fillMaxWidth(), align = TextAlign.Center)
        }
        GameButton(
            text = updateLabel(update),
            color = updateColor(update),
            modifier = Modifier.fillMaxWidth(),
            filled = update is UpdateState.Available || update is UpdateState.NeedsPermission,
            enabled = update !is UpdateState.Checking && update !is UpdateState.Downloading,
            onClick = onUpdate
        )

        // ---- voz da IA de bordo
        GameButton("VOZ DA IA", Pal.Violet, Modifier.fillMaxWidth(), onClick = onVoice)
    }
}

// ---------------------------------------------------------------------- pausa

@Composable
fun PauseOverlay(onResume: () -> Unit, onRestart: () -> Unit, onMenu: () -> Unit, onVoice: () -> Unit) {
    Scrim {
        Mono("PAUSADO", Pal.Cyan, 28, bold = true, spacing = 8f, align = TextAlign.Center)
        Mono("A simulação está parada. A IA de bordo continua de prontidão.", Pal.Muted, 12, align = TextAlign.Center)
        Spacer(modifier = Modifier.height(6.dp))
        GameButton("RETOMAR", Pal.Green, Modifier.fillMaxWidth(), filled = true, onClick = onResume)
        GameButton("REINICIAR", Pal.Amber, Modifier.fillMaxWidth(), onClick = onRestart)
        GameButton("VOZ DA IA", Pal.Violet, Modifier.fillMaxWidth(), onClick = onVoice)
        GameButton("MENU PRINCIPAL", Pal.Muted, Modifier.fillMaxWidth(), onClick = onMenu)
    }
}

// ---------------------------------------------------------------------- fim de jogo

@Composable
fun GameOverOverlay(state: GameState, onAgain: () -> Unit, onMenu: () -> Unit) {
    Scrim {
        Mono(
            if (state.defeat == DefeatReason.REATOR) "O REATOR EXPLODIU" else "O CASCO CEDEU",
            Pal.Red, 22, bold = true, spacing = 4f, align = TextAlign.Center
        )
        Mono("A Avalon foi destruída.", Pal.Muted, 13, align = TextAlign.Center)
        if (state.newRecord) {
            Mono("NOVO RECORDE!", Pal.Amber, 18, bold = true, spacing = 4f, align = TextAlign.Center)
        }
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            StatLine("TEMPO SOBREVIVIDO", clock(state.elapsed.toInt()))
            StatLine("ROTAÇÕES COMPLETAS", "${state.rotations}")
            StatLine("FORÇA MÁXIMA DA CHUVA", "${state.showerLevel}")
            StatLine("CHUVAS RESISTIDAS", "${state.showersResisted}")
            StatLine("CONSERTOS FEITOS", "${state.repairs}")
            StatLine("PONTUAÇÃO", pts(state.score), highlight = true)
            StatLine("RECORDE", "${pts(state.bestScore)} · ${clock(state.bestTime)}")
        }
        Spacer(modifier = Modifier.height(6.dp))
        GameButton("JOGAR DE NOVO", Pal.Cyan, Modifier.fillMaxWidth(), filled = true, onClick = onAgain)
        GameButton("MENU PRINCIPAL", Pal.Muted, Modifier.fillMaxWidth(), onClick = onMenu)
    }
}

@Composable
private fun StatLine(label: String, value: String, highlight: Boolean = false) {
    SpacedRow {
        Mono(label, Pal.Muted, 12, spacing = 1f)
        Mono(value, if (highlight) Pal.Amber else Pal.Ink, if (highlight) 16 else 13, bold = true)
    }
}
