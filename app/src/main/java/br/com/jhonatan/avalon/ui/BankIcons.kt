package br.com.jhonatan.avalon.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import br.com.jhonatan.avalon.model.BatteryId
import br.com.jhonatan.avalon.model.UpgradeId

/**
 * Ícones das baterias e dos upgrades, no mesmo traço holográfico do protótipo
 * (grade 24x24, traço 1,8, pontas redondas). Cada ícone é uma lista de formas simples
 * desenhadas à mão no Canvas — sem arquivo de imagem.
 */
enum class BIcon {
    ION, PLASMA, QUANTUM, CAPACITOR, SOLAR,
    SHIELD_DOUBLE, SHIELD_REGEN, SHIELD_PLASMA, MATRIZ,
    CASCO, DRONES, SENSORES, PROPULSOR,
    FUSAO, DISSIPADOR, INJETOR, NUCLEO_QUANTICO,
    WRENCH, BOLT
}

private sealed class Shape {
    class Line(val path: Path, val w: Float = 1.8f) : Shape()
    class Solid(val path: Path) : Shape()
    class Rect(val x: Float, val y: Float, val w: Float, val h: Float, val r: Float) : Shape()
    class Circle(val cx: Float, val cy: Float, val r: Float, val filled: Boolean = false) : Shape()
    class Oval(
        val cx: Float, val cy: Float, val rx: Float, val ry: Float,
        val rot: Float = 0f, val dashed: Boolean = false, val w: Float = 1.8f
    ) : Shape()
}

object BankIcons {
    private fun parse(d: String): Path = PathParser().parsePathString(d).toPath()
    private fun line(d: String, w: Float = 1.8f): Shape = Shape.Line(parse(d), w)
    private fun solid(d: String): Shape = Shape.Solid(parse(d))
    private fun dot(cx: Float, cy: Float, r: Float): Shape = Shape.Circle(cx, cy, r, filled = true)

    private val BOLT_IN_BATT = "M12.9 8.6 L9.4 13.2 h2.3 l-1.3 3.9 l3.9 -4.9 h-2.4 l1 -3.6 Z"

    private fun shell(): List<Shape> = listOf(
        Shape.Rect(2.8f, 8f, 15.5f, 8.6f, 2f),
        line("M21.2 11 v2.6")
    )

    private val shapes: Map<BIcon, List<Shape>> = mapOf(
        BIcon.ION to shell() + line("M6.2 10.6 v3.4 M9.7 10.6 v3.4 M13.2 10.6 v3.4", 2.4f),
        BIcon.PLASMA to shell() + solid(BOLT_IN_BATT),
        BIcon.QUANTUM to listOf(
            Shape.Rect(2.8f, 8.4f, 15.5f, 8f, 2f),
            line("M21.2 11 v2.6"),
            dot(10.5f, 12.4f, 1.1f),
            Shape.Oval(10.5f, 12.4f, 4.8f, 1.9f),
            Shape.Oval(10.5f, 12.4f, 4.8f, 1.9f, rot = 60f)
        ),
        BIcon.CAPACITOR to listOf(
            line("M2.8 12 h5.4 M15.8 12 h5.4"),
            line("M8.2 4.6 v14.8 M15.8 4.6 v14.8", 2.3f),
            solid("M12.6 7.4 L10.2 12.4 h1.9 l-1 4.2 l3.2 -5.4 h-2 l0.3 -3.8 Z")
        ),
        BIcon.SOLAR to listOf(
            Shape.Circle(12f, 5.4f, 2.5f),
            line("M12 0.9 v1.6 M6.6 2.2 l1.1 1.1 M17.4 2.2 l-1.1 1.1 M4.6 5.4 h1.7 M17.7 5.4 h1.7"),
            Shape.Rect(4.6f, 13f, 13.4f, 7.6f, 1.8f),
            line("M20.8 15.6 v2.4"),
            line("M8.2 15.4 v2.8 M11.4 15.4 v2.8", 2.2f)
        ),
        BIcon.SHIELD_DOUBLE to listOf(
            line("M9.5 4.6 L15.2 7.9 v6.6 l-5.7 3.3 l-5.7 -3.3 V7.9 Z"),
            line("M14.5 6.2 L20.2 9.5 v6.6 l-5.7 3.3 l-5.7 -3.3 V9.5 Z")
        ),
        BIcon.SHIELD_REGEN to listOf(
            line("M12 2.9 L19.7 7.3 v9.4 L12 21.1 L4.3 16.7 V7.3 Z"),
            line("M15.6 9.3 A4.1 4.1 0 1 0 16.1 13.2"),
            line("M16.1 6.4 v3 h-3")
        ),
        BIcon.SHIELD_PLASMA to listOf(
            line("M12 2.9 L19.7 7.3 v9.4 L12 21.1 L4.3 16.7 V7.3 Z"),
            line("M7.2 10.4 c1.6 -1.7 3.2 1.7 4.8 0 s3.2 1.7 4.8 0"),
            line("M7.2 14.2 c1.6 -1.7 3.2 1.7 4.8 0 s3.2 1.7 4.8 0")
        ),
        BIcon.MATRIZ to listOf(
            line("M8 3.6 L11.8 5.8 v4.4 L8 12.4 L4.2 10.2 V5.8 Z"),
            line("M16 3.6 l3.8 2.2 v4.4 L16 12.4 l-3.8 -2.2 V5.8 Z"),
            line("M8 11.6 l3.8 2.2 v4.4 L8 20.4 l-3.8 -2.2 v-4.4 Z"),
            line("M16 11.6 l3.8 2.2 v4.4 L16 20.4 l-3.8 -2.2 v-4.4 Z")
        ),
        BIcon.CASCO to listOf(
            line("M12 3.2 L20.5 7.4 L12 11.6 L3.5 7.4 Z"),
            line("M3.5 12.4 L12 16.6 l8.5 -4.2"),
            line("M3.5 17.2 L12 21.4 l8.5 -4.2")
        ),
        BIcon.DRONES to listOf(
            Shape.Rect(9f, 10f, 6f, 4.6f, 1.6f),
            Shape.Circle(5f, 5.6f, 2.3f), Shape.Circle(19f, 5.6f, 2.3f),
            Shape.Circle(5f, 18.4f, 2.3f), Shape.Circle(19f, 18.4f, 2.3f),
            line("M6.6 7.2 L9.4 10 M17.4 7.2 L14.6 10 M6.6 16.8 L9.4 14.6 M17.4 16.8 L14.6 14.6"),
            dot(12f, 12.3f, 1f)
        ),
        BIcon.SENSORES to listOf(
            line("M4.5 19.5 a10.6 10.6 0 0 1 15 0"),
            line("M7.6 19.5 a6.2 6.2 0 0 1 8.8 0"),
            line("M12 19.5 L17.8 9.2"),
            dot(12f, 19.5f, 1.2f), dot(16.4f, 13.6f, 1.3f)
        ),
        BIcon.PROPULSOR to listOf(
            line("M9 2.8 h6 l1.6 7.4 H7.4 Z"),
            line("M12 21.4 c-2.3 -2.7 -3.1 -4.9 -2 -7.4 c0.7 1.3 1.4 1.9 2 2.1 c0.6 -0.2 1.3 -0.8 2 -2.1 c1.1 2.5 0.3 4.7 -2 7.4 Z")
        ),
        BIcon.FUSAO to listOf(
            dot(12f, 12f, 1.7f),
            Shape.Oval(12f, 12f, 9.2f, 3.7f),
            Shape.Oval(12f, 12f, 9.2f, 3.7f, rot = 60f),
            Shape.Oval(12f, 12f, 9.2f, 3.7f, rot = 120f)
        ),
        BIcon.DISSIPADOR to listOf(
            line("M3.6 20.4 h16.8"),
            line("M6.8 20.4 V7.2 M10.3 20.4 V4.4 M13.7 20.4 V4.4 M17.2 20.4 V7.2")
        ),
        BIcon.INJETOR to listOf(
            line("M4.2 17.4 a8.6 8.6 0 0 1 15.6 0"),
            line("M12 17.4 L16.6 10.2"),
            dot(12f, 17.4f, 1.4f),
            line("M6.4 12.6 l1.5 0.9 M12 8.8 v1.8 M17.6 12.6 l-1.5 0.9")
        ),
        BIcon.NUCLEO_QUANTICO to listOf(
            dot(12f, 12f, 2.3f),
            Shape.Oval(12f, 12f, 10f, 4.1f, rot = -18f),
            Shape.Oval(12f, 12f, 10f, 4.1f, rot = 52f, dashed = true),
            dot(20.6f, 8.9f, 1.5f), dot(5.4f, 16.8f, 1.2f), dot(16.9f, 18.6f, 1.1f)
        ),
        BIcon.WRENCH to listOf(
            line("M14.7 6.3 a4.5 4.5 0 0 0 -6 6 L3 18 l3 3 l5.7 -5.7 a4.5 4.5 0 0 0 6 -6 L14 13 l-3 -3 l3.7 -3.7 Z")
        ),
        BIcon.BOLT to listOf(
            line("M13.2 2.6 L5.4 13.4 h5 L9.2 21.4 l7.8 -10.8 h-5 l1.2 -8 Z")
        )
    )

    fun of(b: BatteryId): BIcon = when (b) {
        BatteryId.ION -> BIcon.ION
        BatteryId.PLASMA -> BIcon.PLASMA
        BatteryId.QUANTICA -> BIcon.QUANTUM
        BatteryId.CAPACITOR -> BIcon.CAPACITOR
        BatteryId.SOLAR -> BIcon.SOLAR
    }

    fun of(u: UpgradeId): BIcon = when (u) {
        UpgradeId.ESCUDO_DUPLO -> BIcon.SHIELD_DOUBLE
        UpgradeId.ESCUDO_REGEN -> BIcon.SHIELD_REGEN
        UpgradeId.ESCUDO_PLASMA -> BIcon.SHIELD_PLASMA
        UpgradeId.MATRIZ -> BIcon.MATRIZ
        UpgradeId.CASCO -> BIcon.CASCO
        UpgradeId.DRONES -> BIcon.DRONES
        UpgradeId.SENSORES -> BIcon.SENSORES
        UpgradeId.PROPULSOR -> BIcon.PROPULSOR
        UpgradeId.FUSAO -> BIcon.FUSAO
        UpgradeId.DISSIPADOR -> BIcon.DISSIPADOR
        UpgradeId.INJETOR -> BIcon.INJETOR
        UpgradeId.NUCLEO_QUANTICO -> BIcon.NUCLEO_QUANTICO
    }

    /** Desenha o ícone na grade 24x24 com o canto em [at], ocupando [sizePx]. */
    fun DrawScope.drawBankIcon(
        icon: BIcon,
        color: Color,
        at: Offset,
        sizePx: Float,
        alpha: Float = 1f,
        strokeScale: Float = 1f
    ) {
        val list = shapes[icon] ?: return
        val k = sizePx / 24f
        translate(left = at.x, top = at.y) {
            scale(scaleX = k, scaleY = k, pivot = Offset.Zero) {
                for (sh in list) drawShape(sh, color, alpha, strokeScale)
            }
        }
    }

    private fun strokeOf(w: Float, scaleK: Float, effect: PathEffect? = null) = Stroke(
        width = w * scaleK, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect
    )

    private fun DrawScope.drawShape(sh: Shape, color: Color, alpha: Float, sk: Float) {
        when (sh) {
            is Shape.Line -> drawPath(sh.path, color, alpha, strokeOf(sh.w, sk))
            is Shape.Solid -> drawPath(sh.path, color, alpha, Fill)
            is Shape.Rect -> drawRoundRect(
                color = color, topLeft = Offset(sh.x, sh.y), size = Size(sh.w, sh.h),
                cornerRadius = CornerRadius(sh.r, sh.r), alpha = alpha, style = strokeOf(1.8f, sk)
            )
            is Shape.Circle -> drawCircle(
                color = color, radius = sh.r, center = Offset(sh.cx, sh.cy), alpha = alpha,
                style = if (sh.filled) Fill else strokeOf(1.8f, sk)
            )
            is Shape.Oval -> rotate(degrees = sh.rot, pivot = Offset(sh.cx, sh.cy)) {
                drawOval(
                    color = color, topLeft = Offset(sh.cx - sh.rx, sh.cy - sh.ry),
                    size = Size(sh.rx * 2f, sh.ry * 2f), alpha = alpha,
                    style = strokeOf(sh.w, sk, if (sh.dashed) PathEffect.dashPathEffect(floatArrayOf(2.6f, 2.2f), 0f) else null)
                )
            }
        }
    }
}
