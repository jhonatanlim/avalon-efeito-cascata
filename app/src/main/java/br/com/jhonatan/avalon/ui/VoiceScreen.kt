package br.com.jhonatan.avalon.ui

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.jhonatan.avalon.GameViewModel

/** Lê o texto copiado (para o botão COLAR). Se não houver nada, devolve vazio. */
private fun readClipboard(context: Context): String = try {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = cm.primaryClip
    if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(context)?.toString().orEmpty() else ""
} catch (e: Exception) {
    ""
}

/**
 * Tela "VOZ DA IA": onde o jogador cola a chave do Google AI Studio, escolhe a voz, testa e baixa as falas.
 * A chave digitada fica só neste Composable (e depois nas preferências privadas do app): nunca no código.
 */
@Composable
fun VoiceScreen(vm: GameViewModel) {
    val context = LocalContext.current
    var keyText by remember { mutableStateOf("") }
    val cloudActive = vm.voiceHasKey && vm.voiceCloudOn
    val busy = vm.voiceBusy
    val packing = vm.packRunning

    // Android 13+: pede licença para mostrar a notificação de progresso; o download começa de qualquer jeito
    var pendingEssential by remember { mutableStateOf(true) }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        vm.downloadPack(pendingEssential)
    }
    fun startDownload(essentialOnly: Boolean) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingEssential = essentialOnly
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            vm.downloadPack(essentialOnly)
        }
    }

    Scrim {
        Mono("VOZ DA IA", Pal.Cyan, 24, bold = true, spacing = 6f, align = TextAlign.Center)
        Mono(
            if (cloudActive) "FALANDO AGORA: Gemini · ${vm.voiceName}" else "FALANDO AGORA: voz do sistema (Android)",
            if (cloudActive) Pal.Green else Pal.Amber, 13, Modifier.fillMaxWidth(),
            bold = true, spacing = 1f, align = TextAlign.Center
        )
        Mono(
            "A IA de bordo pode usar a voz do Gemini (Google), bem mais natural que a do Android. " +
                "Se faltar internet, chave ou limite de uso, ela volta sozinha para a voz do sistema. " +
                "A chave fica só neste celular: não vai para o jogo, nem para o GitHub.",
            Pal.Muted, 12
        )
        if (cloudActive && vm.voiceStatus.isNotBlank()) {
            Mono(vm.voiceStatus, Pal.Muted, 11, Modifier.fillMaxWidth())
        }

        // ---- chave
        Mono("CHAVE DO GOOGLE AI STUDIO", Pal.Cyan, 11, Modifier.fillMaxWidth(), bold = true, spacing = 3f)
        if (vm.voiceHasKey) {
            Mono("Chave guardada: ${vm.voiceKeyMasked}", Pal.Green, 12, Modifier.fillMaxWidth())
        }
        val shape = RoundedCornerShape(10.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Color(0x66041A2A))
                .border(1.5.dp, Pal.CyanDim, shape)
                .padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            if (keyText.isEmpty()) {
                Mono(if (vm.voiceHasKey) "Cole aqui para trocar a chave" else "Cole aqui a chave (começa com AIza…)", Pal.Muted, 13)
            }
            BasicTextField(
                value = keyText,
                onValueChange = { keyText = it.take(300) },
                modifier = Modifier.fillMaxWidth(),
                textStyle = TextStyle(color = Pal.Ink, fontSize = 13.sp, fontFamily = FontFamily.Monospace),
                singleLine = true,
                cursorBrush = SolidColor(Pal.Cyan),
                visualTransformation = PasswordVisualTransformation()
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GameButton("COLAR", Pal.Cyan, Modifier.weight(1f)) {
                val t = readClipboard(context)
                if (t.isNotBlank()) keyText = t.trim().take(300)
            }
            GameButton("SALVAR", Pal.Green, Modifier.weight(1f), filled = true, enabled = keyText.isNotBlank()) {
                vm.saveVoiceKey(keyText)
                keyText = ""
            }
        }
        if (vm.voiceHasKey) {
            GameButton("REMOVER CHAVE", Pal.Red, Modifier.fillMaxWidth(), enabled = !busy && !packing) {
                vm.removeVoiceKey()
            }
        }

        // ---- escolha da voz
        Spacer(modifier = Modifier.height(4.dp))
        Mono("VOZ", Pal.Cyan, 11, Modifier.fillMaxWidth(), bold = true, spacing = 3f)
        for (row in vm.voiceChoices.chunked(2)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((name, _) in row) {
                    GameButton(
                        text = name.uppercase(),
                        color = if (name == vm.voiceName) Pal.Green else Pal.Muted,
                        modifier = Modifier.weight(1f),
                        filled = name == vm.voiceName,
                        enabled = !busy && !packing
                    ) { vm.chooseVoice(name) }
                }
            }
        }
        val desc = vm.voiceChoices.firstOrNull { it.first == vm.voiceName }?.second
        if (desc != null) {
            Mono("${vm.voiceName}: voz $desc. Todas falam português do Brasil.", Pal.Muted, 11, Modifier.fillMaxWidth())
        }

        GameButton(
            text = if (busy) "TESTANDO…" else "TESTAR VOZ",
            color = Pal.Green,
            modifier = Modifier.fillMaxWidth(),
            filled = true,
            enabled = !busy && vm.voiceHasKey
        ) { vm.testVoice() }
        GameButton(
            text = if (vm.voiceCloudOn) "VOZ GEMINI: LIGADA" else "VOZ GEMINI: DESLIGADA",
            color = if (vm.voiceCloudOn) Pal.Cyan else Pal.Muted,
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy
        ) { vm.setCloudOn(!vm.voiceCloudOn) }

        if (vm.voiceMsg.isNotBlank()) {
            Mono(vm.voiceMsg, if (vm.voiceMsgOk) Pal.Green else Pal.Red, 12, Modifier.fillMaxWidth())
        }

        // ---- falas baixadas
        Spacer(modifier = Modifier.height(4.dp))
        Mono("FALAS NO CELULAR", Pal.Cyan, 11, Modifier.fillMaxWidth(), bold = true, spacing = 3f)
        Mono(
            "${vm.readyAll} de ${vm.packAll.size} falas prontas (voz ${vm.voiceName}). " +
                "Falas baixadas tocam na hora. Toque uma vez em BAIXAR: o app pede uma fala a cada ${vm.packIntervalSec} s " +
                "(limite grátis do Google), espera e tenta de novo sozinho, e continua com a tela apagada, " +
                "até terminar. Se o app fechar no meio, ele retoma quando você abrir de novo.",
            Pal.Muted, 12
        )
        if (packing) {
            val total = vm.packTotal.coerceAtLeast(1)
            val frac = (vm.packReady.toFloat() / total).coerceIn(0f, 1f)
            Mono(
                "Baixando: ${vm.packReady} de ${vm.packTotal} · faltam ${vm.packEta}",
                Pal.Cyan, 12, Modifier.fillMaxWidth(), bold = true
            )
            Box(modifier = Modifier.fillMaxWidth().height(6.dp).background(Color(0x33FFFFFF))) {
                Box(modifier = Modifier.fillMaxWidth(frac).height(6.dp).background(Pal.Cyan))
            }
            if (vm.packStatus.isNotBlank()) Mono(vm.packStatus, Pal.Muted, 12, Modifier.fillMaxWidth())
            GameButton("PARAR DOWNLOAD", Pal.Red, Modifier.fillMaxWidth()) { vm.cancelPack() }
        } else {
            val essentialMissing = vm.packEssential.size - vm.readyEssential
            val allMissing = vm.packAll.size - vm.readyAll
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GameButton(
                    if (essentialMissing > 0) "ESSENCIAIS (faltam $essentialMissing)" else "ESSENCIAIS ✓",
                    Pal.Cyan, Modifier.weight(1f),
                    enabled = vm.voiceHasKey && !busy && essentialMissing > 0
                ) { startDownload(true) }
                GameButton(
                    if (allMissing > 0) "TODAS (faltam $allMissing)" else "TODAS ✓",
                    Pal.Cyan, Modifier.weight(1f),
                    enabled = vm.voiceHasKey && !busy && allMissing > 0
                ) { startDownload(false) }
            }
            if (vm.packNote.isNotBlank()) {
                Mono(vm.packNote, if (vm.packNoteOk) Pal.Green else Pal.Amber, 12, Modifier.fillMaxWidth())
            }
            GameButton(
                "RITMO: ${vm.voiceRpm} POR MINUTO" + if (vm.voiceRpm == 3) " (GRÁTIS)" else "",
                Pal.Muted, Modifier.fillMaxWidth(), enabled = !busy
            ) { vm.cycleRpm() }
            GameButton("LIMPAR FALAS BAIXADAS", Pal.Muted, Modifier.fillMaxWidth(), enabled = vm.readyAll > 0 && !busy) {
                vm.clearVoiceCache()
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        GameButton("VOLTAR", Pal.Cyan, Modifier.fillMaxWidth(), filled = true) { vm.closeVoice() }
    }
}
