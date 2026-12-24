package br.com.jhonatan.avalon.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import br.com.jhonatan.avalon.engine.Balance
import br.com.jhonatan.avalon.model.GameState
import br.com.jhonatan.avalon.model.SystemId
import br.com.jhonatan.avalon.model.UpgradeCategory
import br.com.jhonatan.avalon.model.UpgradeId
import br.com.jhonatan.avalon.ui.BankIcons.drawBankIcon
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Legenda SÓ COM ÍCONES (sem texto): rotação, tempestade, escudo, aglomerado, reator,
 * baterias e os upgrades de escudo, nave e reator.
 * Os pontinhos embaixo de cada ícone mostram o nível/intensidade (nos upgrades: quantos dos 4 já estão instalados).
 */
@Composable
fun Legend(state: GameState, frame: MutableIntState, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxWidth().height(58.dp)) {
        if (frame.intValue < 0) return@Canvas // lê o contador: o Canvas se redesenha a cada quadro
        val now = SystemClock.uptimeMillis() / 1000f
        val d = density
        val slot = size.width / 8f
        val iconPx = min(34f * d, slot * 0.8f)
        val top = 2f * d

        fun pips(cxp: Float, lit: Int, color: Color, total: Int = 6) {
            val gap = 1.5f * d
            val pw = min(5f * d, (slot - 6f * d - (total - 1) * gap) / total)
            var x = cxp - (total * pw + (total - 1) * gap) / 2f
            for (i in 0 until total) {
                drawRect(
                    color = color, topLeft = Offset(x, 46f * d), size = Size(pw, 3f * d),
                    alpha = if (i < lit) 1f else 0.16f
                )
                x += pw + gap
            }
        }

        // 1) rotação: o ícone gira junto com o holograma
        val c0 = slot * 0.5f
        rotate(degrees = state.rotationProgress * 360f, pivot = Offset(c0, top + iconPx / 2f)) {
            drawIcon(Icons.Rotate, Pal.Cyan, Offset(c0 - iconPx / 2f, top), iconPx)
            drawIcon(Icons.RotateArrow, Pal.Cyan, Offset(c0 - iconPx / 2f, top), iconPx)
        }
        pips(c0, min(6, state.rotations), Pal.Cyan)

        // 2) tempestade: amarela -> laranja -> vermelha conforme a força
        val c1 = slot * 1.5f
        val level = if (state.showerActive) state.showerLevel else state.showerLevel + 1
        val stormCol = Pal.storm(level)
        val shakeX = if (state.showerActive) sin(now * 50f) * 1.4f * d else 0f
        val stormA = if (state.showerActive) 1f else 0.6f
        drawIcon(Icons.Cloud, stormCol, Offset(c1 - iconPx / 2f + shakeX, top), iconPx, alpha = stormA)
        drawIcon(Icons.Bolt, stormCol, Offset(c1 - iconPx / 2f + shakeX, top), iconPx, filled = true, alpha = stormA)
        pips(c1, min(6, level), stormCol)

        // 3) escudo: preenchido pelo nível, trinca quando baixo, setinha caindo/regenerando
        val c2 = slot * 2.5f
        val sc = Pal.shield(state.shield)
        val tl = Offset(c2 - iconPx / 2f, top)
        val fillTop = 21.4f - 18.6f * (state.shield / 100f).coerceIn(0f, 1f)
        translate(left = tl.x, top = tl.y) {
            scale(scaleX = iconPx / 24f, scaleY = iconPx / 24f, pivot = Offset.Zero) {
                clipPath(Icons.Shield) {
                    drawRect(color = sc, topLeft = Offset(0f, fillTop), size = Size(24f, 24f - fillTop), alpha = 0.55f)
                }
            }
        }
        drawIcon(Icons.Shield, sc, tl, iconPx)
        if (state.shield < 55f) drawIcon(Icons.Crack, Color.White, tl, iconPx, strokeUnits = 1.5f, alpha = 0.9f)
        val arrowPx = min(15f * d, iconPx * 0.45f)
        val arrowAt = Offset(c2 + iconPx / 2f - 3f * d, 0f)
        if (state.shieldTrend < 0) {
            drawIcon(Icons.ArrowDown, Pal.Red, arrowAt, arrowPx, strokeUnits = 2.6f)
        } else if (state.shieldTrend > 0 || state.regenerating) {
            scale(scaleX = 1f, scaleY = -1f, pivot = Offset(arrowAt.x + arrowPx / 2f, arrowAt.y + arrowPx / 2f)) {
                drawIcon(Icons.ArrowDown, Pal.Green, arrowAt, arrowPx, strokeUnits = 2.6f)
            }
        }
        // barrinha da demanda (quanto custa regenerar agora)
        val demandFrac = (state.demand / 45f).coerceIn(0f, 1f)
        val barW = min(40f * d, slot * 0.9f)
        drawRect(Pal.Cyan, Offset(c2 - barW / 2f, 46f * d), Size(barW, 3f * d), alpha = 0.16f)
        drawRect(Pal.ventButton(state.demand * 2.4f), Offset(c2 - barW / 2f, 46f * d), Size(barW * demandFrac, 3f * d))

        // 4) aglomerado energético: violeta, gira e acende quando estamos dentro
        val c3 = slot * 3.5f
        val clusterA = if (state.clusterActive) 1f else 0.38f
        val spin = if (state.clusterActive) now * 120f else 0f
        rotate(degrees = spin, pivot = Offset(c3, top + iconPx / 2f)) {
            drawIcon(Icons.Cluster, Pal.VioletLight, Offset(c3 - iconPx / 2f, top), iconPx, alpha = clusterA)
        }
        pips(c3, if (state.clusterActive) 1 + (state.clusterEnv * 5f).toInt() else 0, Pal.Violet)

        // 5) reator: aviso de falha no reator e alerta crítico (a temperatura em si só aparece na cor do botão)
        val c4 = slot * 4.5f
        var reactorSev = 0
        for (p in state.points) if (p.system == SystemId.REATOR) reactorSev = p.severity
        val critical = state.heat >= Balance.HEAT_CRIT
        val reactorCol = when {
            critical -> Pal.Red
            reactorSev == 1 -> Pal.Amber
            reactorSev == 2 -> Pal.Orange
            reactorSev >= 3 -> Pal.Red
            else -> Pal.Cyan
        }
        val reactorA = if (critical) 0.55f + 0.45f * (0.5f + 0.5f * sin(now * 10f)) else 1f
        drawIcon(Icons.Flame, reactorCol, Offset(c4 - iconPx / 2f, top), iconPx, alpha = reactorA)
        pips(c4, reactorSev, reactorCol)

        // 6) baterias: verde (cheia), amarelo (metade), vermelho piscando (crítica); apagada até a 4ª rotação
        val c5 = slot * 5.5f
        val bf = state.battFrac
        val battCol = if (!state.battUnlocked) Pal.Muted else bankColor(bf)
        var battA = if (state.battUnlocked) 1f else 0.38f
        if (state.battUnlocked && bf < 0.25f) battA = 0.35f + 0.65f * (0.5f + 0.5f * sin(now * 9f))
        if (state.bankPrompt) {
            val halo = 0.5f + 0.5f * sin(now * 7f)
            drawCircle(color = battCol, radius = iconPx * (0.62f + 0.08f * halo), center = Offset(c5, top + iconPx / 2f), alpha = 0.12f + 0.16f * halo)
        }
        drawBankIcon(BIcon.ION, battCol, Offset(c5 - iconPx / 2f, top), iconPx, alpha = battA)
        pips(c5, if (state.battUnlocked) (bf * 6f).roundToInt() else 0, battCol)

        // 7-9) upgrades por categoria: pips = quantos dos 4 já estão instalados
        val cats = arrayOf(
            Pair(UpgradeCategory.ESCUDO, BIcon.SHIELD_DOUBLE),
            Pair(UpgradeCategory.NAVE, BIcon.DRONES),
            Pair(UpgradeCategory.REATOR, BIcon.FUSAO)
        )
        for (k in cats.indices) {
            var n = 0
            for (u in UpgradeId.values()) {
                if (u.categoria == cats[k].first && (state.upgradeBits and u.bit) != 0) n++
            }
            val cx = slot * (6.5f + k)
            val col = if (n > 0) Pal.Green else Pal.Muted
            drawBankIcon(cats[k].second, col, Offset(cx - iconPx / 2f, top), iconPx, alpha = if (n > 0) 1f else 0.5f)
            pips(cx, n, col, total = 4)
        }
    }
}

/** Cor do estado de carga: verde cheia, amarelo na metade, vermelho crítica. */
fun bankColor(frac: Float): Color = when {
    frac > 0.55f -> Pal.Green
    frac > 0.25f -> Pal.Amber
    else -> Pal.Red
}
