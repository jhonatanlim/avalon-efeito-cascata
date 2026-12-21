package br.com.jhonatan.avalon.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser

/**
 * Ícones desenhados no Canvas (nada de arquivos de imagem). Os caminhos usam a grade 24x24,
 * os mesmos do protótipo HTML da Avalon.
 */
object Icons {
    private fun parse(d: String): Path = PathParser().parsePathString(d).toPath()

    val Rotate: Path = parse("M20.5 12a8.5 8.5 0 1 1-2.6-6.1")
    val RotateArrow: Path = parse("M21 2.8v4.4h-4.4")
    val Cloud: Path = parse("M7 15.5a4.6 4.6 0 1 1 .9-9.1A5.6 5.6 0 0 1 18.6 8 3.9 3.9 0 0 1 17.5 15.5Z")
    val Bolt: Path = parse("M12.6 13.5L10 18h2.6L11 21.5l4.4-5.6h-2.8l1.7-2.4Z")
    val Shield: Path = parse("M12 2.8L19.6 5.4v5.7c0 5-3.2 8.3-7.6 10.1C7.6 19.4 4.4 16.1 4.4 11.1V5.4Z")
    val Crack: Path = parse("M12 4.5L10.6 8l2.2 2.4-1.8 3 1.6 3.4")
    val Cluster: Path = parse("M12 12a2 2 0 1 1 2-2 4 4 0 1 1-4 4 6.5 6.5 0 1 1 6.5-6.5A9.5 9.5 0 1 1 7 20.5")
    val Flame: Path = parse(
        "M12 2.8c.8 3.4-.6 5-2.2 6.8C8.2 11.4 7 13 7 15.4A5 5 0 0 0 17 15.4c0-1.8-.8-3.2-1.8-4.6" +
            "-.5 1-1.2 1.7-2.2 2.1.3-3.5-.1-7-1-10.1Z"
    )
    val ArrowDown: Path = parse("M12 4v15M6 13l6 6 6-6")
    val Speaker: Path = parse("M4 9.5v5h3.5L12 18.5v-13L7.5 9.5Z")
    val Waves: Path = parse("M15.5 9a4.2 4.2 0 0 1 0 6M18 6.6a7.6 7.6 0 0 1 0 10.8")
    val Slash: Path = parse("M4 4l16 16")
}

/** Desenha [path] (grade 24x24) com o canto superior esquerdo em [at], ocupando [sizePx]. */
fun DrawScope.drawIcon(
    path: Path,
    color: Color,
    at: Offset,
    sizePx: Float,
    strokeUnits: Float = 1.9f,
    filled: Boolean = false,
    alpha: Float = 1f
) {
    val s = sizePx / 24f
    translate(left = at.x, top = at.y) {
        scale(scaleX = s, scaleY = s, pivot = Offset.Zero) {
            drawPath(
                path = path,
                color = color,
                alpha = alpha,
                style = if (filled) Fill else Stroke(
                    width = strokeUnits,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}
