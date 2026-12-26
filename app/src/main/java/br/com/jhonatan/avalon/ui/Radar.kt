package br.com.jhonatan.avalon.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.unit.dp
import br.com.jhonatan.avalon.engine.Balance
import br.com.jhonatan.avalon.engine.GameWorld
import br.com.jhonatan.avalon.model.GameState
import br.com.jhonatan.avalon.model.UpgradeId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Radarzinho no canto do holograma.
 *  - Sem o upgrade SENSORES: alcance curto, só mostra meteoros já perto (a partir de 25% do caminho).
 *  - Com SENSORES: mostra todos os meteoros da chuva (os que ainda vão chegar ficam no anel de fora) e um
 *    arco em volta que enche até a próxima chuva; ele pulsa em âmbar quando a chuva está para chegar.
 *  - Na falha de sensores o radar mostra ecos falsos.
 */
@Composable
fun Radar(frame: MutableIntState, world: () -> GameWorld, state: GameState, modifier: Modifier = Modifier) {
    val sensors = (state.upgradeBits and UpgradeId.SENSORES.bit) != 0
    val glitch = state.glitch > 0f
    val rotationProgress = state.rotationProgress
    Canvas(modifier = modifier.size(78.dp)) {
        if (frame.intValue < 0) return@Canvas
        drawRadar(world(), SystemClock.uptimeMillis() / 1000f, sensors, glitch, rotationProgress)
    }
}

private fun DrawScope.drawRadar(
    w: GameWorld, now: Float, sensors: Boolean, glitch: Boolean, rotationProgress: Float
) {
    val d = density
    val c = Offset(size.width / 2f, size.height / 2f)
    val outer = min(size.width, size.height) / 2f - 2f * d
    val r = outer - (if (sensors) 6f else 1f) * d

    // fundo e anéis
    drawCircle(Color(0xAA010A12), radius = outer, center = c)
    drawCircle(Pal.Cyan, radius = r, center = c, alpha = 0.5f, style = Stroke(width = 1.2f * d))
    drawCircle(Pal.Cyan, radius = r * 0.66f, center = c, alpha = 0.22f, style = Stroke(width = 1f * d))
    drawCircle(Pal.Cyan, radius = r * 0.33f, center = c, alpha = 0.22f, style = Stroke(width = 1f * d))
    if (!sensors) {
        // alcance curto: o anel tracejado marca até onde o radar enxerga
        drawCircle(
            Pal.Amber, radius = r * 0.75f, center = c, alpha = 0.3f,
            style = Stroke(width = 1f * d, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f * d, 4f * d), 0f))
        )
    }
    drawLine(Pal.Cyan, Offset(c.x - r, c.y), Offset(c.x + r, c.y), strokeWidth = 1f * d, alpha = 0.16f)
    drawLine(Pal.Cyan, Offset(c.x, c.y - r), Offset(c.x, c.y + r), strokeWidth = 1f * d, alpha = 0.16f)

    // varredura (uma volta a cada 2,4 s)
    val sweepA = (now / 2.4f) % 1f * 2f * PI.toFloat()
    drawArc(
        color = Pal.Green, startAngle = sweepA * 180f / PI.toFloat() - 40f, sweepAngle = 40f, useCenter = true,
        topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2f, r * 2f), alpha = 0.16f, style = Fill
    )
    drawLine(
        Pal.Green, c, Offset(c.x + cos(sweepA) * r, c.y + sin(sweepA) * r), strokeWidth = 1.4f * d, alpha = 0.7f
    )

    // a nave no centro
    drawCircle(Pal.Cyan, radius = 2.4f * d, center = c)

    // meteoros
    val col = Pal.storm(w.showerLevel)
    for (i in 0 until w.meteors.size) {
        val m = w.meteors[i]
        if (m.resolved) continue
        val ang = atan2(m.dy, m.dx)
        val pending = m.delay > 0f
        val dist = if (pending) 1f else (1f - m.progress).coerceIn(0f, 1f)
        if (!sensors) {
            if (pending || dist > 0.75f) continue // sem sensores só enxerga o que já está perto
        }
        val rr = r * (0.06f + 0.94f * dist)
        val p = Offset(c.x + cos(ang) * rr, c.y + sin(ang) * rr)
        if (pending) {
            drawCircle(col, radius = 1.2f * d, center = p, alpha = 0.35f)
        } else {
            val near = 1f - dist
            drawCircle(col, radius = (3.2f + 1.3f * m.size) * d * (0.7f + 0.3f * near), center = p, alpha = 0.18f + 0.25f * near)
            drawCircle(Color.White, radius = (1.3f + 0.4f * m.size) * d, center = p, alpha = 0.95f)
        }
    }

    // ecos falsos quando os sensores falham
    if (glitch) {
        val seed = (now * 6f).toInt()
        for (k in 0 until 5) {
            val n = seed * 17 + k * 5
            val a = noise1(n) * PI.toFloat()
            val rr = r * (0.2f + 0.75f * abs(noise1(n + 3)))
            drawCircle(Pal.Red, radius = 2.2f * d, center = Offset(c.x + cos(a) * rr, c.y + sin(a) * rr), alpha = 0.8f)
        }
    }

    // com SENSORES: arco em volta com o tempo até a próxima chuva
    if (sensors) {
        val ro = outer - 2f * d
        val warn = rotationProgress > Balance.SENSOR_WARN_AT && !w.showerActive
        val pulse = if (warn) 0.5f + 0.5f * sin(now * 9f) else 1f
        val colArc = if (warn) Pal.Amber else Pal.Cyan
        drawArc(
            color = Pal.Cyan, startAngle = -90f, sweepAngle = 360f, useCenter = false,
            topLeft = Offset(c.x - ro, c.y - ro), size = Size(ro * 2f, ro * 2f), alpha = 0.18f,
            style = Stroke(width = 2.4f * d)
        )
        drawArc(
            color = colArc, startAngle = -90f, sweepAngle = 360f * rotationProgress.coerceIn(0f, 1f), useCenter = false,
            topLeft = Offset(c.x - ro, c.y - ro), size = Size(ro * 2f, ro * 2f), alpha = 0.55f + 0.45f * pulse,
            style = Stroke(width = 2.4f * d)
        )
    }
}
