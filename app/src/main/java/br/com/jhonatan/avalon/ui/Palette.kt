package br.com.jhonatan.avalon.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** Paleta do jogo: fundo espacial, ciano holográfico, verde = seguro, âmbar/laranja = atenção, vermelho = crítico, violeta = aglomerado. */
object Pal {
    val Bg = Color(0xFF01060D)
    val Panel = Color(0xFF041A2A)
    val Cyan = Color(0xFF6FF3FF)
    val CyanDim = Color(0xFF2B9DB8)
    val Ink = Color(0xFFD9F7FF)
    val Muted = Color(0xFF7FB8C9)
    val Amber = Color(0xFFFFB340)
    val Orange = Color(0xFFFF7A2F)
    val Red = Color(0xFFFF3B4E)
    val Green = Color(0xFF3DFFB0)
    val Violet = Color(0xFFA855F7)
    val VioletLight = Color(0xFFC084FF)

    private val shieldAt = floatArrayOf(0f, 18f, 38f, 58f, 78f, 92f, 100f)
    private val shieldCol = arrayOf(
        Color(0xFFFF3B4E), Color(0xFFFF5A2F), Color(0xFFFF7A2F), Color(0xFFFFB340),
        Color(0xFFFFD23F), Color(0xFFA6F750), Color(0xFF3DFFB0)
    )

    /** Escudo: verde cheio, depois amarelo, laranja e vermelho conforme cai (0..100). */
    fun shield(pct: Float): Color = ramp(pct, shieldAt, shieldCol)

    private val heatAt = floatArrayOf(0f, 35f, 52f, 70f, 88f)
    private val heatCol = arrayOf(
        Color(0xFF3DFFB0), Color(0xFFB8F34D), Color(0xFFFFD23F), Color(0xFFFF7A2F), Color(0xFFFF3B4E)
    )

    /** Botão RESFRIAR: verde (seguro), amarelo, laranja e vermelho (crítico) conforme o núcleo esquenta (0..100). */
    fun ventButton(heat: Float): Color = ramp(heat, heatAt, heatCol)

    /** Tempestade de meteoros: amarela, laranja, laranja forte e vermelha conforme a força. */
    fun storm(level: Int): Color = when {
        level <= 1 -> Color(0xFFFFD23F)
        level == 2 -> Color(0xFFFF9A2F)
        level == 3 -> Color(0xFFFF6A1F)
        else -> Red
    }

    /** Cor de uma barra de "quanto mais, melhor" (energia, casco): ciano/verde cheio, vermelho vazio. */
    fun level(pct: Float): Color = ramp(pct, shieldAt, shieldCol)

    fun mix(a: Color, b: Color, k: Float): Color = lerp(a, b, k.coerceIn(0f, 1f))

    private fun ramp(v: Float, at: FloatArray, col: Array<Color>): Color {
        if (v <= at[0]) return col[0]
        for (i in 1 until at.size) {
            if (v <= at[i]) {
                val k = (v - at[i - 1]) / (at[i] - at[i - 1])
                return lerp(col[i - 1], col[i], k)
            }
        }
        return col[col.size - 1]
    }
}
