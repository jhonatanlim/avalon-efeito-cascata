package br.com.jhonatan.avalon.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import br.com.jhonatan.avalon.GameViewModel
import br.com.jhonatan.avalon.model.Phase

/** Raiz da interface: a tela do jogo sempre embaixo, e menu / pausa / fim / reparo por cima. */
@Composable
fun AvalonApp(vm: GameViewModel) {
    val state by vm.state.collectAsState()
    val repair = vm.repair

    // Botão voltar: fecha o reparo, pausa o jogo, ou sai do fim de jogo para o menu.
    BackHandler(enabled = state.phase != Phase.MENU || repair != null || vm.shopOpen || vm.voiceOpen) {
        when {
            vm.voiceOpen -> vm.closeVoice()
            repair != null -> vm.closeRepair()
            vm.shopOpen -> vm.closeShop()
            state.phase == Phase.FIM -> vm.goToMenu()
            state.phase == Phase.JOGANDO || state.phase == Phase.PAUSADO -> vm.togglePause()
            else -> Unit
        }
    }

    MaterialTheme(colorScheme = darkColorScheme()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(Color(0xFF020B16), Pal.Bg, Color(0xFF00040A)))
                )
        ) {
            GameScreen(vm, state)

            when (state.phase) {
                Phase.MENU -> MenuOverlay(
                    state = state,
                    versionLabel = "${vm.versionName} · build ${vm.installedBuild}",
                    update = vm.update,
                    onStart = { vm.startNewGame() },
                    onContinue = { vm.continueGame() },
                    onUpdate = { vm.onUpdateButton() },
                    onVoice = { vm.openVoice() }
                )
                Phase.PAUSADO -> PauseOverlay(
                    onResume = { vm.togglePause() },
                    onRestart = { vm.restart() },
                    onMenu = { vm.goToMenu() },
                    onVoice = { vm.openVoice() }
                )
                Phase.FIM -> GameOverOverlay(
                    state = state,
                    onAgain = { vm.startNewGame() },
                    onMenu = { vm.goToMenu() }
                )
                Phase.JOGANDO, Phase.EXPLODINDO -> Unit
            }

            if (repair != null && state.phase == Phase.JOGANDO) {
                RepairOverlay(vm, repair)
            }

            if (vm.shopOpen && state.phase == Phase.JOGANDO) {
                UpgradeShop(
                    frame = vm.frame,
                    state = state,
                    onBuy = { vm.buyUpgrade(it) },
                    onClose = { vm.closeShop() }
                )
            }

            if (vm.voiceOpen) {
                VoiceScreen(vm)
            }
        }
    }
}
