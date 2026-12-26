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
import kotlin.math.abs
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
        drawFlare(state.flare, now)
        drawAlertEdges(state, now)
        drawGlitch(state.glitch, now)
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

/**
 * Interferência do holograma (desenhada só em cima do palco): linhas de varredura finas, uma faixa de luz que
 * desce devagar e, quando a nave sofre (tremor forte, escudo ou casco muito baixos), fendas de imagem em degraus.
 */
fun DrawScope.drawInterference(shield: Float, hull: Float, shake: Float, now: Float) {
    val d = density
    val step = 3.6f * d
    var y = 0f
    while (y < size.height) {
        drawRect(Pal.Cyan, topLeft = Offset(0f, y), size = Size(size.width, 1f * d), alpha = 0.04f)
        y += step
    }
    // faixa de varredura (cerca de 4,5 s por passagem)
    val bandH = 30f * d
    val by = ((now / 4.5f) % 1f) * (size.height + bandH) - bandH
    drawRect(Pal.Cyan, topLeft = Offset(0f, by), size = Size(size.width, bandH), alpha = 0.05f)
    drawRect(Pal.Cyan, topLeft = Offset(0f, by + bandH * 0.45f), size = Size(size.width, 1.6f * d), alpha = 0.10f)

    var k = 0f
    if (shake > 0.25f) k = maxOf(k, (shake - 0.25f) * 1.3f)
    if (shield < 28f) k = maxOf(k, (28f - shield) / 28f * 0.7f)
    if (hull < 30f) k = maxOf(k, (30f - hull) / 30f * 0.5f)
    k = k.coerceIn(0f, 1f)
    if (k < 0.05f) return
    val seed = (now * 9f).toInt()
    val n = 2 + (k * 5f).toInt()
    for (i in 0 until n) {
        val q = seed * 41 + i * 11
        val sy = (noise1(q) * 0.5f + 0.5f) * size.height
        val sh = (1.5f + 6f * abs(noise1(q + 3))) * d
        val x0 = (noise1(q + 5) * 0.5f + 0.5f) * size.width * 0.4f
        val wd = size.width * (0.3f + 0.7f * (noise1(q + 9) * 0.5f + 0.5f))
        drawRect(Pal.Cyan, topLeft = Offset(x0, sy), size = Size(wd, sh), alpha = 0.07f + 0.13f * k)
        drawRect(Pal.Red, topLeft = Offset(x0 + 4f * d, sy + 1f * d), size = Size(wd, sh), alpha = 0.04f + 0.07f * k)
    }
}

/** Erupção solar: um clarão âmbar que vem do alto da tela, entra e sai devagar e pulsa de leve. */
private fun DrawScope.drawFlare(left: Float, now: Float) {
    if (left <= 0f) return
    val rise = ((Balance.FLARE_SECONDS - left) / 1.8f).coerceIn(0f, 1f)
    val fall = (left / 1.8f).coerceIn(0f, 1f)
    val k = min(rise, fall)
    val pulse = 0.5f + 0.5f * sin(now * 2.6f)
    val a = k * (0.10f + 0.08f * pulse)
    drawRect(
        Brush.verticalGradient(
            listOf(Color(1f, 0.62f, 0.15f, a * 1.6f), Color(1f, 0.45f, 0.1f, a * 0.5f), Color(1f, 0.45f, 0.1f, 0f)),
            startY = 0f, endY = size.height * 0.75f
        ),
        Offset.Zero, Size(size.width, size.height * 0.75f)
    )
}

/** Falha de sensores: fendas de imagem que mudam de lugar cerca de 8 vezes por segundo. */
private fun DrawScope.drawGlitch(left: Float, now: Float) {
    if (left <= 0f) return
    val k = min((Balance.GLITCH_SECONDS - left) / 0.4f, left / 0.6f).coerceIn(0f, 1f)
    val seed = (now * 8f).toInt()
    val d = density
    for (i in 0 until 6) {
        val n = seed * 31 + i * 7
        val y = (noise1(n) * 0.5f + 0.5f) * size.height
        val h = (2f + 9f * kotlin.math.abs(noise1(n + 3))) * d
        val x0 = (noise1(n + 5) * 0.5f + 0.5f) * size.width * 0.5f
        val wd = size.width * (0.35f + 0.65f * (noise1(n + 9) * 0.5f + 0.5f))
        val c = if (i % 3 == 0) Pal.Red else Pal.Cyan
        drawRect(c, topLeft = Offset(x0, y), size = Size(wd, h), alpha = (0.07f + 0.10f * kotlin.math.abs(noise1(n + 11))) * k)
    }
    // "chuvisco" fino por cima
    for (i in 0 until 26) {
        val n = seed * 53 + i * 13
        drawRect(
            Color.White,
            topLeft = Offset((noise1(n) * 0.5f + 0.5f) * size.width, (noise1(n + 1) * 0.5f + 0.5f) * size.height),
            size = Size(3f * d, 1.4f * d), alpha = 0.22f * k
        )
    }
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
