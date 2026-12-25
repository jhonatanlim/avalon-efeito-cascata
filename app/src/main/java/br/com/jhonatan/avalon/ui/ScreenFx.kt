package br.com.jhonatan.avalon.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import br.com.jhonatan.avalon.engine.Balance
import br.com.jhonatan.avalon.model.GameState
import br.com.jhonatan.avalon.model.Phase
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Número "aleatório" estável entre -1 e 1 para uma semente inteira (tremor e falhas de imagem). */
fun noise1(seed: Int): Float {
    var x = seed * 1103515245 + 12345
    x = x xor (x ushr 15)
    x *= 0x2c1b3c6d
    x = x xor (x ushr 12)
    return ((x ushr 8) and 0xFFFF) / 32768f - 1f
}

/** Quanto a tela escurece quando a energia acaba (0 = normal, 1 = blecaute total). */
fun blackoutLevel(energy: Float): Float = ((BLACKOUT_BELOW - energy) / BLACKOUT_BELOW).coerceIn(0f, 1f)

private const val BLACKOUT_BELOW = 10f

/** Rachaduras do "vidro da cabine": polilinhas fixas, reveladas aos poucos conforme o casco cai. */
private class Crack(val ox: Float, val oy: Float, val segs: FloatArray)

private val CRACKS: List<Crack> by lazy {
    val rnd = java.util.Random(77L)
    val origins = arrayOf(
        floatArrayOf(0.20f, 0.16f), floatArrayOf(0.80f, 0.22f), floatArrayOf(0.52f, 0.60f),
        floatArrayOf(0.10f, 0.72f), floatArrayOf(0.88f, 0.82f), floatArrayOf(0.36f, 0.36f),
        floatArrayOf(0.66f, 0.92f)
    )
    origins.map { o ->
        val list = ArrayList<Float>()
        fun walk(x0: Float, y0: Float, a0: Float, n: Int, depth: Int) {
            var x = x0
            var y = y0
            var a = a0
            for (i in 0 until n) {
                a += (rnd.nextFloat() - 0.5f) * 0.9f
                val len = 0.05f + rnd.nextFloat() * 0.07f
                val nx = x + cos(a) * len
                val ny = y + sin(a) * len
                list.add(x); list.add(y); list.add(nx); list.add(ny)
                x = nx
                y = ny
                if (depth == 0 && i >= 1 && rnd.nextFloat() < 0.45f) {
                    walk(x, y, a + (if (rnd.nextBoolean()) 0.7f else -0.7f), 2 + rnd.nextInt(2), 1)
                }
            }
        }
        walk(0f, 0f, rnd.nextFloat() * (2f * PI.toFloat()), 6 + rnd.nextInt(4), 0)
        Crack(o[0], o[1], list.toFloatArray())
    }
}

/**
 * Efeitos que cobrem a tela inteira (não captam toques):
 *  - alerta vermelho pulsando nas bordas (escudo ≤ 10%, reator crítico ou casco baixo);
 *  - vidro trincado quando o casco cai abaixo de 40%;
 *  - blecaute com falhas de imagem quando a energia acaba.
 * O pulso é lento (cerca de 1,2 por segundo) e nunca vai de zero a cheio de uma vez.
 */
@Composable
fun ScreenFx(frame: MutableIntState, state: GameState) {
    if (state.phase != Phase.JOGANDO) return
    Canvas(modifier = Modifier.fillMaxSize()) {
        if (frame.intValue < 0) return@Canvas
        val now = SystemClock.uptimeMillis() / 1000f
        drawAlertEdges(state, now)
        drawCracks(state.hull)
        drawBlackout(state.energy, now)
    }
}

private fun DrawScope.drawAlertEdges(st: GameState, now: Float) {
    var level = 0f
    if (st.shield <= 10f) level = maxOf(level, 0.55f + 0.45f * (1f - st.shield / 10f))
    if (st.heat >= Balance.HEAT_CRIT) level = maxOf(level, 1f)
    if (st.hull < 25f) level = maxOf(level, 0.35f + 0.5f * (1f - st.hull / 25f))
    if (level <= 0f) return
    val pulse = 0.5f + 0.5f * sin(now * 2f * PI.toFloat() * 1.2f)
    val a = level * (0.14f + 0.26f * pulse)
    val red = Color(1f, 0.12f, 0.16f, a)
    val clear = Color(1f, 0.12f, 0.16f, 0f)
    val w = size.width
    val h = size.height
    val band = min(w, h) * 0.2f
    drawRect(Brush.linearGradient(listOf(red, clear), Offset(0f, 0f), Offset(band, 0f)), Offset(0f, 0f), Size(band, h))
    drawRect(Brush.linearGradient(listOf(red, clear), Offset(w, 0f), Offset(w - band, 0f)), Offset(w - band, 0f), Size(band, h))
    drawRect(Brush.linearGradient(listOf(red, clear), Offset(0f, 0f), Offset(0f, band)), Offset(0f, 0f), Size(w, band))
    drawRect(Brush.linearGradient(listOf(red, clear), Offset(0f, h), Offset(0f, h - band)), Offset(0f, h - band), Size(w, band))
}

private fun DrawScope.drawCracks(hull: Float) {
    val frac = ((40f - hull) / 40f).coerceIn(0f, 1f)
    if (frac <= 0f) return
    val n = ceil(CRACKS.size * frac).toInt().coerceIn(1, CRACKS.size)
    val unit = min(size.width, size.height)
    val d = density
    for (c in 0 until n) {
        val cr = CRACKS[c]
        val bx = cr.ox * size.width
        val by = cr.oy * size.height
        var i = 0
        while (i + 3 < cr.segs.size) {
            val p0 = Offset(bx + cr.segs[i] * unit, by + cr.segs[i + 1] * unit)
            val p1 = Offset(bx + cr.segs[i + 2] * unit, by + cr.segs[i + 3] * unit)
            drawLine(Pal.Cyan, p0, p1, strokeWidth = 3.6f * d, alpha = 0.13f)
            drawLine(Color.White, p0, p1, strokeWidth = 1.2f * d, alpha = 0.5f)
            i += 4
        }
        drawCircle(Color.White, radius = 2.6f * d, center = Offset(bx, by), alpha = 0.35f)
    }
}

private fun DrawScope.drawBlackout(energy: Float, now: Float) {
    val dark = blackoutLevel(energy)
    if (dark <= 0f) return
    // escurece com uma oscilação suave (nunca pisca de preto a claro de uma vez)
    val flick = 0.85f + 0.15f * sin(now * 11f) * sin(now * 4.3f)
    drawRect(Color.Black, alpha = (0.58f * dark * flick).coerceIn(0f, 0.6f))
    // faixa de interferência varrendo a tela
    val bandH = 46f * density
    val y = ((now * 130f * density) % (size.height + bandH)) - bandH
    drawRect(Pal.Cyan, topLeft = Offset(0f, y), size = Size(size.width, bandH), alpha = 0.05f * dark)
}
