package br.com.jhonatan.avalon.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import br.com.jhonatan.avalon.engine.Balance
import br.com.jhonatan.avalon.engine.GameWorld
import br.com.jhonatan.avalon.engine.MaintPoint
import br.com.jhonatan.avalon.model.SystemId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Desenha o holograma 3D da Avalon (wireframe projetado à mão num Canvas 2D).
 *
 * Feito para celular simples: nenhum objeto é criado por quadro além de Stroke/Brush
 * pequenos; os caminhos (Path) e os vetores de projeção são reutilizados; as partículas
 * têm teto fixo. A nave gira ao redor do próprio eixo ("rolagem"): uma volta completa
 * = uma rotação do jogo = uma chuva de meteoros.
 */
class HologramRenderer {

    // ---- alvos de toque (preenchidos durante o desenho, lidos pelo toque do jogador)
    private val hitX = FloatArray(8)
    private val hitY = FloatArray(8)
    private val hitId = IntArray(8)
    private var hitCount = 0
    private var hitRadius = 40f

    /** Devolve o id do ponto de manutenção tocado, ou -1. */
    fun hitTest(x: Float, y: Float): Int {
        var best = -1
        var bestD = hitRadius * hitRadius
        for (i in 0 until hitCount) {
            val dx = hitX[i] - x
            val dy = hitY[i] - y
            val d = dx * dx + dy * dy
            if (d <= bestD) {
                bestD = d
                best = hitId[i]
            }
        }
        return best
    }

    // ---- câmera do jogador (giro, zoom e deslocamento com o dedo)
    val cam = HoloCamera()

    // ---- posição na tela de cada sistema (para tocar e ver o estado) e seleção atual
    private val sysX = FloatArray(SystemId.values().size)
    private val sysY = FloatArray(SystemId.values().size)
    private val podX = FloatArray(Balance.POD_COUNT)
    private val podY = FloatArray(Balance.POD_COUNT)

    /** Sistema destacado com um anel (código de [systemAt]; -1 = nenhum). */
    var selected = -1

    /**
     * Qual sistema está sob o dedo? Devolve o ordinal do SystemId, ou 100 + n para a cápsula n; -1 se
     * nenhum. Os pontos vermelhos de conserto têm prioridade e são testados antes, por [hitTest].
     */
    fun systemAt(x: Float, y: Float): Int {
        var best = -1
        var bestD = 30f * dens * 30f * dens
        for (s in SystemId.values()) {
            if (s == SystemId.CAPSULAS) continue
            val dx = sysX[s.ordinal] - x
            val dy = sysY[s.ordinal] - y
            val d = dx * dx + dy * dy
            if (d <= bestD) { bestD = d; best = s.ordinal }
        }
        for (i in 0 until Balance.POD_COUNT) {
            val dx = podX[i] - x
            val dy = podY[i] - y
            val d = dx * dx + dy * dy
            if (d <= bestD) { bestD = d; best = 100 + i }
        }
        return best
    }

    // ---- objetos reutilizados
    private val path = Path()
    private val sev = IntArray(SystemId.values().size)

    /** Estrelas em 3 camadas de profundidade: x, y, fase da cintilação, camada (0 longe, 2 perto). */
    private val starData = FloatArray(STARS * 4).also { a ->
        val r = Random(11)
        for (i in 0 until STARS) {
            a[i * 4] = r.nextFloat()
            a[i * 4 + 1] = r.nextFloat()
            a[i * 4 + 2] = r.nextFloat() * 6.28f
            a[i * 4 + 3] = if (i < 30) 0f else if (i < 48) 1f else 2f
        }
    }

    // ---- câmera / projeção (recalculadas a cada quadro)
    private var cx = 0f
    private var cy = 0f
    private var unit = 1f
    private var cYaw = 1f
    private var sYaw = 0f
    private var cTilt = 1f
    private var sTilt = 0f
    private var cRoll = 1f
    private var sRoll = 0f
    private var boom = 0f
    private var fade = 1f
    private var heatP = 0f
    private var dens = 1f

    // ---- saída da projeção
    private var ox = 0f
    private var oy = 0f
    private var os = 1f

    // ---- âncora (espaço da nave) de um ponto de manutenção
    private var ax = 0f
    private var ay = 0f
    private var az = 0f

    private fun proj(x0: Float, y0: Float, z0: Float) {
        var x = x0
        var y = y0
        var z = z0
        if (boom > 0f) {
            val d = sqrt(x * x + y * y + z * z) + 0.001f
            val push = boom * boom * 0.85f * (0.4f + d)
            x += x / d * push
            y += y / d * push + boom * 0.12f * sin(x0 * 9f)
            z += z / d * push
        }
        val y1 = y * cRoll - z * sRoll
        val z1 = y * sRoll + z * cRoll
        val x2 = x * cYaw + z1 * sYaw
        val z2 = -x * sYaw + z1 * cYaw
        val x3 = x2 * cTilt - y1 * sTilt
        val y3 = x2 * sTilt + y1 * cTilt
        val s = 1f / (1f + z2 * 0.16f)
        ox = cx + x3 * unit * s
        oy = cy - y3 * unit * s
        os = s
    }

    private fun depth(s: Float): Float = 0.62f + 0.38f * ((s - 0.86f) / 0.33f).coerceIn(0f, 1f)

    // ================================================================== desenho

    fun draw(scope: DrawScope, w: GameWorld, roll: Float, now: Float, density: Float) {
        scope.render(w, roll, now, density)
    }

    private fun DrawScope.render(w: GameWorld, roll: Float, now: Float, density: Float) {
        val width = size.width
        val height = size.height
        dens = density
        hitCount = 0
        hitRadius = 34f * density
        boom = w.boom
        fade = 1f - boom * 0.75f
        heatP = ((w.heat - 35f) / 60f).coerceIn(0f, 1f)

        for (i in sev.indices) sev[i] = 0
        for (k in 0 until w.failures.size) {
            val p = w.failures[k]
            sev[p.system.ordinal] = p.severity
        }

        // tremor: impactos e a própria explosão
        var shake = 0f
        for (i in 0 until w.impacts.size) {
            val fx = w.impacts[i]
            val k = 1f - fx.age / 1.1f
            if (k > 0f) shake = max(shake, (if (fx.through) 4.5f else 1.6f) * k)
        }
        if (boom > 0f) shake = max(shake, 9f * (1f - boom))
        val shx = (Random.nextFloat() - 0.5f) * 2f * shake * density
        val shy = (Random.nextFloat() - 0.5f) * 2f * shake * density

        cam.clampPan(width, height)
        cx = width * HoloCamera.CENTER_X + cam.panX + shx
        cy = height * HoloCamera.CENTER_Y + cam.panY + shy
        unit = min(width * 0.80f, height * 1.60f) / 2.1f * cam.zoom

        val yaw = 0.44f + sin(now * 0.22f) * 0.13f + cam.yaw
        val tilt = -0.30f + sin(now * 0.17f) * 0.04f + cam.tilt
        cYaw = cos(yaw); sYaw = sin(yaw)
        cTilt = cos(tilt); sTilt = sin(tilt)
        cRoll = cos(roll); sRoll = sin(roll)

        drawBackdrop(width, height, now, roll)
        if (w.clusterEnv > 0.01f) drawCluster(w, now)
        drawShip(w, now)
        drawHeatGlow(now)
        drawDome(w, now)
        drawMeteors(w, now)
        drawImpacts(w)
        drawPods(w, now)
        recordAnchors()
        drawSelection(now)
        drawMarkers(w, now)
        if (w.ventFx > 0f) drawVent(w)
        if (boom > 0f) drawExplosion()
    }

    // ------------------------------------------------------------------ fundo (HUD)

    private fun DrawScope.drawBackdrop(width: Float, height: Float, now: Float, roll: Float) {
        // estrelas em 3 camadas: as de perto andam mais que as de longe (paralaxe). Elas derivam devagar,
        // balançam com a rotação da nave e acompanham o giro e o deslocamento que o jogador faz.
        val rs = sin(roll)
        for (i in 0 until STARS) {
            val layer = starData[i * 4 + 3]
            val f = 0.35f + 0.65f * layer / 2f // 0,35 longe ... 1,0 perto
            val sx = starData[i * 4] + now * 0.0035f * f + rs * 0.012f * f - cam.yaw * 0.07f * f + cam.panX / width * 0.04f * f
            val sy = starData[i * 4 + 1] + now * 0.0008f * f - cam.tilt * 0.08f * f + cam.panY / height * 0.04f * f
            val px = (sx - floor(sx)) * width
            val py = (sy - floor(sy)) * height
            val tw = 0.35f + 0.35f * sin(now * (1.0f + 0.5f * layer) + starData[i * 4 + 2])
            drawCircle(
                color = if (layer >= 2f) Pal.Ink else Color.White,
                radius = (0.6f + layer * 0.55f) * dens,
                center = Offset(px, py),
                alpha = tw * (0.55f + 0.2f * layer)
            )
        }
        val hudR = min(width, height) * 0.46f
        val c = Offset(width * 0.52f, height * 0.45f)
        drawCircle(
            color = Pal.Cyan, radius = hudR, center = c, alpha = 0.14f,
            style = Stroke(width = 1f * dens)
        )
        drawCircle(
            color = Pal.Cyan, radius = hudR * 0.86f, center = c, alpha = 0.26f,
            style = Stroke(
                width = 1f * dens,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f * dens, 9f * dens), now * -14f * dens)
            )
        )
        // marcas de graduação
        for (i in 0 until 36) {
            val a = i / 36f * Balance.TWO_PI + now * 0.04f
            val r2 = hudR - (if (i % 9 == 0) 13f else 6f) * dens
            drawLine(
                color = Pal.Cyan,
                start = Offset(c.x + cos(a) * hudR, c.y + sin(a) * hudR),
                end = Offset(c.x + cos(a) * r2, c.y + sin(a) * r2),
                strokeWidth = 1f * dens,
                alpha = if (i % 9 == 0) 0.5f else 0.22f
            )
        }
        // varredura do scanner
        val sweep = (now * 0.45f) % Balance.TWO_PI
        drawArc(
            color = Pal.Cyan, startAngle = sweep * 180f / PI.toFloat(), sweepAngle = 28f,
            useCenter = true, topLeft = Offset(c.x - hudR * 0.86f, c.y - hudR * 0.86f),
            size = Size(hudR * 1.72f, hudR * 1.72f), alpha = 0.06f, style = Fill
        )
        // base do projetor: elipses no chão
        val baseY = height * 0.93f
        for (i in 0 until 3) {
            drawOval(
                color = Pal.Cyan,
                topLeft = Offset(c.x - (hudR * (0.34f + i * 0.14f)), baseY - hudR * (0.045f + i * 0.02f)),
                size = Size(hudR * (0.68f + i * 0.28f), hudR * (0.09f + i * 0.04f)),
                alpha = 0.5f - i * 0.15f,
                style = Stroke(width = 1.2f * dens)
            )
        }
    }

    // ------------------------------------------------------------------ cores e polilinhas

    private fun sysColor(s: SystemId): Color = when (sev[s.ordinal]) {
        0 -> Pal.Cyan
        1 -> Pal.Amber
        2 -> Pal.Orange
        else -> Pal.Red
    }

    private fun sysAlpha(s: SystemId, now: Float): Float =
        if (sev[s.ordinal] == 0) 1f else 0.72f + 0.28f * sin(now * 9f + s.ordinal)

    /** Calor se espalhando a partir do reator (popa) em direção à proa. */
    private fun heated(base: Color, wx: Float, wy: Float, wz: Float): Color {
        if (heatP <= 0.02f) return base
        val dx = wx - 0.83f
        val d = sqrt(dx * dx + wy * wy + wz * wz)
        val front = heatP * 2.3f
        val k = ((front - d) / 0.38f).coerceIn(0f, 1f) * (0.35f + 0.65f * heatP)
        return if (k < 0.02f) base else lerp(base, Pal.Red, k * 0.88f)
    }

    private fun DrawScope.strokePath(c: Color, alpha: Float, widthDp: Float, sOut: Float) {
        val a = (alpha * fade * depth(sOut)).coerceIn(0f, 1f)
        drawPath(path = path, color = c.copy(alpha = a), style = Stroke(width = widthDp * dens, cap = StrokeCap.Round))
    }

    /** Anel num plano perpendicular ao eixo da nave. */
    private fun DrawScope.ring(
        x: Float, r: Float, n: Int, base: Color, alpha: Float, widthDp: Float,
        tint: Boolean = true, dash: PathEffect? = null
    ) {
        path.reset()
        for (i in 0..n) {
            val a = i * Balance.TWO_PI / n
            proj(x, cos(a) * r, sin(a) * r)
            if (i == 0) path.moveTo(ox, oy) else path.lineTo(ox, oy)
        }
        val c = if (tint) heated(base, x, 0f, 0f) else base
        val a = (alpha * fade).coerceIn(0f, 1f)
        drawPath(
            path = path, color = c.copy(alpha = a),
            style = Stroke(width = widthDp * dens, cap = StrokeCap.Round, pathEffect = dash)
        )
    }

    private fun hullR(x: Float): Float = when {
        x < -0.62f -> 0.035f + 0.05f * (x + 0.80f) / 0.18f
        x > 0.52f -> 0.075f + 0.085f * (x - 0.52f) / 0.14f
        else -> 0.075f + 0.012f * sin((x + 0.62f) / 1.14f * PI.toFloat())
    }

    private fun armEnv(x: Float): Float =
        0.15f + 0.14f * sin(PI.toFloat() * (x + 0.58f) / 1.12f).coerceAtLeast(0f).pow(0.75f)

    // ------------------------------------------------------------------ a nave

    private fun DrawScope.drawShip(w: GameWorld, now: Float) {
        val energia = sysColor(SystemId.ENERGIA)
        val eA = sysAlpha(SystemId.ENERGIA, now)

        // anéis do casco central
        var hx = -0.80f
        while (hx <= 0.661f) {
            ring(hx, hullR(hx), 26, energia, 0.40f * eA, 0.8f)
            hx += 0.10f
        }
        // longarinas, em 4 trechos para o calor "andar" pela nave
        for (la in 0 until 8) {
            val ang = la / 8f * Balance.TWO_PI
            for (chunk in 0 until 4) {
                val x0 = -0.80f + chunk * 0.365f
                path.reset()
                var first = true
                var x = x0
                while (x <= x0 + 0.365f + 0.001f) {
                    val r = hullR(x)
                    proj(x, cos(ang) * r, sin(ang) * r)
                    if (first) { path.moveTo(ox, oy); first = false } else path.lineTo(ox, oy)
                    x += 0.073f
                }
                val c = heated(energia, x0 + 0.18f, cos(ang) * 0.08f, sin(ang) * 0.08f)
                strokePath(c, 0.36f * eA, 0.8f, os)
            }
        }
        // espinha dorsal com brilho
        for (side in 0 until 2) {
            val off = if (side == 0) -0.035f else 0.035f
            path.reset()
            var x = -0.94f
            var first = true
            while (x <= 0.921f) {
                proj(x, off, 0f)
                if (first) { path.moveTo(ox, oy); first = false } else path.lineTo(ox, oy)
                x += 0.1f
            }
            drawPath(path, energia.copy(alpha = 0.12f * fade * eA), style = Stroke(width = 5f * dens, cap = StrokeCap.Round))
            drawPath(path, energia.copy(alpha = 0.9f * fade * eA), style = Stroke(width = 1.4f * dens, cap = StrokeCap.Round))
        }
        // pulsos de energia correndo pela espinha
        if (boom <= 0f) {
            val speed = 0.12f * (0.3f + w.energy / 100f)
            for (i in 0 until 5) {
                val px = -0.9f + ((now * speed + i / 5f) % 1f) * 1.8f
                proj(px, 0f, 0f)
                drawCircle(
                    color = heated(energia, px, 0f, 0f), radius = 2.1f * dens * os,
                    center = Offset(ox, oy), alpha = 0.9f * eA
                )
            }
        }

        drawCommandSphere(now)
        drawArms(w, now)
        drawGravityRings(now)
        drawReactor(now)
    }

    private fun DrawScope.drawCommandSphere(now: Float) {
        val nav = sysColor(SystemId.NAVEGACAO)
        val nA = sysAlpha(SystemId.NAVEGACAO, now)
        val comm = sysColor(SystemId.COMUNICACOES)
        val cA = sysAlpha(SystemId.COMUNICACOES, now)
        ring(-0.70f, 0.105f, 28, nav, 0.9f * nA, 1.3f)
        ring(-0.74f, 0.075f, 22, nav, 0.45f * nA, 0.8f)
        ring(-0.66f, 0.075f, 22, nav, 0.45f * nA, 0.8f)
        // meridianos
        for (m in 0 until 2) {
            path.reset()
            for (i in 0..28) {
                val a = i / 28f * Balance.TWO_PI
                val px = -0.70f + cos(a) * 0.105f
                val py = sin(a) * 0.105f
                if (m == 0) proj(px, py, 0f) else proj(px, 0f, py)
                if (i == 0) path.moveTo(ox, oy) else path.lineTo(ox, oy)
            }
            strokePath(nav, 0.45f * nA, 0.8f, os)
        }
        // mastro da antena de comunicações
        proj(-0.70f, 0.10f, 0f)
        val bx = ox
        val by = oy
        proj(-0.70f, 0.24f, 0f)
        drawLine(
            color = comm, start = Offset(bx, by), end = Offset(ox, oy),
            strokeWidth = 1.2f * dens, alpha = 0.85f * cA * fade
        )
        drawCircle(
            color = comm, radius = 2.4f * dens, center = Offset(ox, oy),
            alpha = (0.6f + 0.4f * sin(now * 6f)) * cA * fade
        )
        proj(-0.76f, 0.20f, 0f)
        val lx = ox
        val ly = oy
        proj(-0.64f, 0.20f, 0f)
        drawLine(color = comm, start = Offset(lx, ly), end = Offset(ox, oy), strokeWidth = 1f * dens, alpha = 0.7f * cA * fade)

        // domo do suporte de vida (grande salão no meio da nave)
        val vida = sysColor(SystemId.SUPORTE_VIDA)
        path.reset()
        for (i in 0..20) {
            val a = i / 20f * PI.toFloat()
            proj(-0.06f + cos(a) * 0.11f, 0.10f + sin(a) * 0.085f, 0f)
            if (i == 0) path.moveTo(ox, oy) else path.lineTo(ox, oy)
        }
        strokePath(vida, 0.75f * sysAlpha(SystemId.SUPORTE_VIDA, now), 1.1f, os)
    }

    private fun DrawScope.drawArms(w: GameWorld, now: Float) {
        val vida = sysColor(SystemId.SUPORTE_VIDA)
        val vA = sysAlpha(SystemId.SUPORTE_VIDA, now)
        for (arm in 0 until 3) {
            val phase = arm * Balance.TWO_PI / 3f
            // fita (corpo da hélice)
            path.reset()
            var x = -0.58f
            var first = true
            while (x <= 0.541f) {
                val env = armEnv(x) + 0.045f
                val ang = phase + (x + 0.58f) * 3.7f
                proj(x, cos(ang) * env, sin(ang) * env)
                if (first) { path.moveTo(ox, oy); first = false } else path.lineTo(ox, oy)
                x += 0.056f
            }
            x = 0.54f
            while (x >= -0.579f) {
                val env = armEnv(x) - 0.045f
                val ang = phase + (x + 0.58f) * 3.7f
                proj(x, cos(ang) * env, sin(ang) * env)
                path.lineTo(ox, oy)
                x -= 0.056f
            }
            path.close()
            drawPath(path, heated(vida, 0f, 0f, 0f).copy(alpha = 0.13f * fade * vA), style = Fill)

            // trilhos longitudinais (3 trechos para o calor andar)
            for (rail in 0 until 2) {
                val off = if (rail == 0) 0f else 0.045f
                for (chunk in 0 until 3) {
                    val x0 = -0.58f + chunk * 0.373f
                    path.reset()
                    var xx = x0
                    var f = true
                    while (xx <= x0 + 0.373f + 0.001f) {
                        val env = armEnv(xx) + off
                        val ang = phase + (xx + 0.58f) * 3.7f
                        proj(xx, cos(ang) * env, sin(ang) * env)
                        if (f) { path.moveTo(ox, oy); f = false } else path.lineTo(ox, oy)
                        xx += 0.056f
                    }
                    val c = heated(vida, x0 + 0.18f, 0f, 0f)
                    strokePath(c, (if (rail == 0) 0.95f else 0.6f) * vA, if (rail == 0) 1.5f else 1f, os)
                }
            }
            // janelas acesas: apagam conforme a energia cai
            var wx = -0.54f
            var idx = 0
            while (wx <= 0.521f) {
                val env = armEnv(wx)
                val ang = phase + 0.21f + (wx + 0.58f) * 3.7f
                val seed = sin(wx * 127.1f + arm * 311.7f) * 0.5f + 0.5f
                if (seed < (w.energy / 100f) * 0.92f) {
                    proj(wx, cos(ang) * env * 0.97f, sin(ang) * env * 0.97f)
                    drawCircle(
                        color = heated(vida, wx, 0f, 0f), radius = 1.3f * dens * os,
                        center = Offset(ox, oy), alpha = 0.9f * fade * depth(os)
                    )
                }
                wx += 0.07f
                idx++
            }
            // suporte da espinha até a hélice
            for (sxi in 0 until 3) {
                val sx = -0.4f + sxi * 0.35f
                val env = armEnv(sx)
                val ang = phase + (sx + 0.58f) * 3.7f
                proj(sx, 0f, 0f)
                val bx = ox
                val by = oy
                proj(sx, cos(ang) * env, sin(ang) * env)
                drawLine(
                    color = Pal.Cyan, start = Offset(bx, by), end = Offset(ox, oy),
                    strokeWidth = 0.7f * dens, alpha = 0.28f * fade
                )
            }
        }
    }

    private fun DrawScope.drawGravityRings(now: Float) {
        val g = sysColor(SystemId.GRAVIDADE)
        val gA = sysAlpha(SystemId.GRAVIDADE, now)
        val slow = sev[SystemId.GRAVIDADE.ordinal] > 0
        val phase = now * (if (slow) 10f else 28f) * dens
        for (i in 0 until 3) {
            val rx = -0.34f + i * 0.34f
            val r = armEnv(rx) + 0.04f
            ring(
                rx, r, 32, g, 0.75f * gA, 1.2f, tint = false,
                dash = PathEffect.dashPathEffect(floatArrayOf(7f * dens, 5f * dens), -phase)
            )
        }
    }

    private fun DrawScope.drawReactor(now: Float) {
        val r = sysColor(SystemId.REATOR)
        val rA = sysAlpha(SystemId.REATOR, now)
        ring(0.66f, 0.16f, 26, r, 0.9f * rA, 1.4f)
        ring(0.78f, 0.20f, 26, r, 0.95f * rA, 1.6f)
        ring(0.90f, 0.14f, 26, r, 0.9f * rA, 1.4f)
        ring(1.00f, 0.085f, 20, r, 0.8f * rA, 1.2f)
        for (fi in 0 until 6) {
            val fa = fi / 6f * Balance.TWO_PI
            proj(0.66f, cos(fa) * 0.16f, sin(fa) * 0.16f)
            val x1 = ox
            val y1 = oy
            proj(0.90f, cos(fa) * 0.14f, sin(fa) * 0.14f)
            drawLine(
                color = r, start = Offset(x1, y1), end = Offset(ox, oy),
                strokeWidth = 0.9f * dens, alpha = 0.55f * rA * fade
            )
            proj(0.80f, cos(fa) * 0.20f, sin(fa) * 0.20f)
            val x2 = ox
            val y2 = oy
            proj(0.86f, cos(fa) * 0.31f, sin(fa) * 0.31f)
            drawLine(
                color = r, start = Offset(x2, y2), end = Offset(ox, oy),
                strokeWidth = 1.1f * dens, alpha = 0.6f * rA * fade
            )
        }
    }

    /** Brilho vermelho do núcleo e zonas de calor se espalhando pelo casco. */
    private fun DrawScope.drawHeatGlow(now: Float) {
        if (heatP <= 0.03f) return
        val pulse = 0.8f + 0.2f * sin(now * (4f + heatP * 8f))
        for (k in 0 until 4) {
            val wx = 0.83f - k * 0.55f * heatP
            proj(wx, 0f, 0f)
            val rad = unit * (0.10f + 0.07f * k) * (0.5f + heatP)
            val a = 0.30f * heatP * (1f - k * 0.2f) * pulse * fade
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Pal.Red.copy(alpha = a), Color.Transparent),
                    center = Offset(ox, oy), radius = rad
                ),
                radius = rad, center = Offset(ox, oy)
            )
        }
    }

    // ------------------------------------------------------------------ escudo (domo na proa)

    private fun DrawScope.drawDome(w: GameWorld, now: Float) {
        val pct = w.shield
        val col = Pal.shield(pct)
        val str = (pct / 100f).coerceIn(0f, 1f)
        val flicker = if (pct < 30f) 0.5f + 0.5f * Random.nextFloat() else 1f
        val broken = if (sev[SystemId.ESCUDO.ordinal] > 0) 0.78f + 0.22f * sin(now * 14f) else 1f
        val a = (0.16f + 0.7f * str) * flicker * broken
        val r = 0.45f
        val x0 = -1.02f

        proj(x0 - 0.07f, 0f, 0f)
        val rad = r * unit * 1.25f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(col.copy(alpha = 0.20f * str * fade), Color.Transparent),
                center = Offset(ox, oy), radius = rad
            ),
            radius = rad, center = Offset(ox, oy)
        )
        for (k in 1..3) {
            val rr = r * k / 3f
            val xx = x0 - 0.13f * (1f - (rr / r) * (rr / r))
            ring(xx, rr, 28, col, a * (0.5f + 0.17f * k), if (k == 3) 1.8f else 1f, tint = false)
        }
        for (s in 0 until 6) {
            val ang = s / 6f * Balance.TWO_PI + now * 0.15f
            proj(x0 - 0.13f, 0f, 0f)
            val sx = ox
            val sy = oy
            proj(x0, cos(ang) * r, sin(ang) * r)
            drawLine(
                color = col, start = Offset(sx, sy), end = Offset(ox, oy),
                strokeWidth = 0.9f * dens, alpha = a * 0.45f * fade
            )
        }
    }

    // ------------------------------------------------------------------ meteoros e impactos

    private fun domeX(dx: Float, dy: Float): Float = -1.02f - 0.13f * (1f - (dx * dx + dy * dy)).coerceAtLeast(0f)

    private fun DrawScope.drawMeteors(w: GameWorld, now: Float) {
        val r = 0.45f
        val col = Pal.storm(w.showerLevel)
        for (i in 0 until w.meteors.size) {
            val m = w.meteors[i]
            if (m.delay > 0f || m.resolved) continue
            val ix = domeX(m.dx, m.dy)
            val iy = m.dx * r
            val iz = m.dy * r
            val sx = ix - 2.6f
            val sy = iy * 2.4f + 0.55f
            val sz = iz * 2.4f + 0.9f
            val p = m.progress.coerceIn(0f, 1f)
            val q = max(0f, p - 0.16f)
            proj(sx + (ix - sx) * q, sy + (iy - sy) * q, sz + (iz - sz) * q)
            val tx = ox
            val ty = oy
            proj(sx + (ix - sx) * p, sy + (iy - sy) * p, sz + (iz - sz) * p)
            val sizePx = (1.3f + m.size * 1.2f) * dens
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, col),
                    start = Offset(tx, ty), end = Offset(ox, oy)
                ),
                start = Offset(tx, ty), end = Offset(ox, oy),
                strokeWidth = sizePx, cap = StrokeCap.Round, alpha = fade
            )
            drawCircle(color = Color.White, radius = sizePx * 0.75f, center = Offset(ox, oy), alpha = 0.95f * fade)
            // fagulhas de trás (poucas, para poupar o celular)
            drawCircle(color = col, radius = sizePx * 0.5f, center = Offset(tx + (ox - tx) * 0.35f, ty + (oy - ty) * 0.35f + 2f * dens), alpha = 0.6f * fade)
        }
    }

    private fun DrawScope.drawImpacts(w: GameWorld) {
        val r = 0.45f
        for (i in 0 until w.impacts.size) {
            val fx = w.impacts[i]
            val t = (fx.age / 1.1f).coerceIn(0f, 1f)
            val ix = domeX(fx.dx, fx.dy)
            val iy = fx.dx * r
            val iz = fx.dy * r
            val rr = 0.04f + 0.30f * t
            val col = if (fx.through) Pal.Red else Color(0xFFBFFBFF)
            path.reset()
            for (k in 0..14) {
                val a = k / 14f * Balance.TWO_PI
                proj(ix, iy + cos(a) * rr, iz + sin(a) * rr)
                if (k == 0) path.moveTo(ox, oy) else path.lineTo(ox, oy)
            }
            drawPath(
                path, col.copy(alpha = ((1f - t) * 0.9f).coerceIn(0f, 1f)),
                style = Stroke(width = (2.2f - 1.4f * t) * dens)
            )
            if (t < 0.25f) {
                proj(ix, iy, iz)
                drawCircle(
                    color = if (fx.through) Pal.Orange else Color.White,
                    radius = (5f + 12f * (1f - t / 0.25f)) * dens,
                    center = Offset(ox, oy), alpha = 0.55f * (1f - t / 0.25f)
                )
            }
        }
    }

    // ------------------------------------------------------------------ aglomerado energético

    private fun DrawScope.drawCluster(w: GameWorld, now: Float) {
        val env = w.clusterEnv
        val center = Offset(cx, cy)
        val big = unit * 1.55f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Pal.Violet.copy(alpha = 0.34f * env),
                    Pal.Violet.copy(alpha = 0.16f * env),
                    Color.Transparent
                ),
                center = center, radius = big
            ),
            radius = big, center = center
        )
        // tentáculos sugando energia do casco
        for (i in 0 until 8) {
            val a = i / 8f * Balance.TWO_PI + now * 0.3f
            val wob = sin(now * 2.2f + i * 1.7f)
            val sx = cx + cos(a) * big * 0.95f
            val sy = cy + sin(a) * big * 0.95f
            val hullX = -0.6f + 1.2f * (i / 8f)
            proj(hullX, 0f, 0.05f)
            val ex = ox
            val ey = oy
            val mx = (sx + ex) / 2f + cos(a + 1.57f) * big * 0.22f * wob
            val my = (sy + ey) / 2f + sin(a + 1.57f) * big * 0.22f * wob
            path.reset()
            path.moveTo(sx, sy)
            path.quadraticBezierTo(mx, my, ex, ey)
            drawPath(path, Pal.Violet.copy(alpha = 0.55f * env), style = Stroke(width = (3.2f + 1.2f * wob) * dens, cap = StrokeCap.Round))
            drawPath(path, Pal.Red.copy(alpha = 0.55f * env), style = Stroke(width = 1.1f * dens, cap = StrokeCap.Round))
        }
        // partículas de energia sendo sugadas
        for (i in 0 until 26) {
            val a = i * 2.399f
            val u = ((now * 0.35f + i * 0.137f) % 1f)
            val rr = big * (1f - u) * (0.55f + 0.45f * ((i * 7) % 5) / 4f)
            drawCircle(
                color = if (i % 3 == 0) Color.White else Pal.VioletLight,
                radius = (1.2f + (i % 2)) * dens,
                center = Offset(cx + cos(a + now * 0.2f) * rr, cy + sin(a + now * 0.2f) * rr),
                alpha = env * (0.25f + 0.6f * u)
            )
        }
    }

    // ------------------------------------------------------------------ pontos de manutenção

    private fun podPos(i: Int) {
        val arm = POD_ARM[i]
        val x = POD_X[i]
        val env = armEnv(x)
        val ang = arm * Balance.TWO_PI / 3f + (x + 0.58f) * 3.7f
        ax = x
        ay = cos(ang) * env
        az = sin(ang) * env
    }

    private fun setAnchor(p: MaintPoint) = anchor(p.system, p.pod)

    private fun anchor(system: SystemId, pod: Int) {
        when (system) {
            SystemId.ENERGIA -> { ax = -0.15f; ay = 0.07f; az = 0f }
            SystemId.GRAVIDADE -> { ax = 0f; ay = 0.38f; az = 0f }
            SystemId.SUPORTE_VIDA -> { ax = -0.20f; ay = 0.23f; az = 0f }
            SystemId.NAVEGACAO -> { ax = -0.70f; ay = 0.14f; az = 0f }
            SystemId.REATOR -> { ax = 0.78f; ay = 0f; az = 0.23f }
            SystemId.ESCUDO -> { ax = -1.12f; ay = 0f; az = 0f }
            SystemId.COMUNICACOES -> { ax = -0.70f; ay = 0.26f; az = 0f }
            SystemId.CAPSULAS -> podPos(pod)
        }
    }

    /** Guarda onde cada sistema está na tela agora (para o toque que mostra o estado). */
    private fun recordAnchors() {
        for (s in SystemId.values()) {
            if (s == SystemId.CAPSULAS) continue
            anchor(s, 0)
            proj(ax, ay, az)
            sysX[s.ordinal] = ox
            sysY[s.ordinal] = oy
        }
        for (i in 0 until Balance.POD_COUNT) {
            podPos(i)
            proj(ax, ay, az)
            podX[i] = ox
            podY[i] = oy
        }
    }

    /** Anel girando em volta do sistema que o jogador tocou. */
    private fun DrawScope.drawSelection(now: Float) {
        val s = selected
        if (s < 0) return
        val x: Float
        val y: Float
        if (s >= 100) {
            val i = (s - 100).coerceIn(0, Balance.POD_COUNT - 1)
            x = podX[i]; y = podY[i]
        } else {
            x = sysX[s.coerceIn(0, sysX.size - 1)]; y = sysY[s.coerceIn(0, sysY.size - 1)]
        }
        val r = (13f + 2f * sin(now * 6f)) * dens
        drawCircle(
            color = Pal.Cyan, radius = r, center = Offset(x, y), alpha = 0.9f * fade,
            style = Stroke(
                width = 1.6f * dens,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f * dens, 4f * dens), now * 30f * dens)
            )
        )
        drawCircle(color = Pal.Cyan, radius = r * 1.7f, center = Offset(x, y), alpha = 0.10f * fade)
    }

    /** As 6 cápsulas de hibernação: ciano normal, verde depois de restauradas. */
    private fun DrawScope.drawPods(w: GameWorld, now: Float) {
        for (i in 0 until Balance.POD_COUNT) {
            val failing = w.failureOf(SystemId.CAPSULAS)?.pod == i
            if (failing) continue
            podPos(i)
            proj(ax, ay, az)
            val ok = w.podRestored[i]
            val c = if (ok) Pal.Green else Pal.Cyan
            drawCircle(color = c, radius = (if (ok) 3.4f else 2.4f) * dens * os, center = Offset(ox, oy), alpha = 0.95f * fade * depth(os))
            if (ok) {
                drawCircle(
                    color = c, radius = 8f * dens * os, center = Offset(ox, oy), alpha = 0.9f * fade,
                    style = Stroke(width = 1.6f * dens)
                )
            } else {
                drawCircle(
                    color = c, radius = 6.5f * dens * os, center = Offset(ox, oy), alpha = 0.4f * fade,
                    style = Stroke(width = 1f * dens)
                )
            }
        }
    }

    /** Pontos VERMELHOS pulsantes: tocar abre o minigame de reparo. */
    private fun DrawScope.drawMarkers(w: GameWorld, now: Float) {
        for (k in 0 until w.failures.size) {
            val p = w.failures[k]
            setAnchor(p)
            proj(ax, ay, az)
            val px = ox
            val py = oy
            if (hitCount < hitX.size) {
                hitX[hitCount] = px
                hitY[hitCount] = py
                hitId[hitCount] = p.id
                hitCount++
            }
            val pulse = 0.5f + 0.5f * sin(now * 10f + k)
            val r = (9f + 4f * pulse) * dens
            val c = Offset(px, py)
            drawCircle(color = Pal.Red, radius = r * 2.0f, center = c, alpha = (0.10f + 0.14f * pulse) * fade)
            drawCircle(
                color = Pal.Red, radius = r, center = c, alpha = (0.55f + 0.45f * pulse) * fade,
                style = Stroke(width = 1.8f * dens)
            )
            drawCircle(color = Pal.Red, radius = 3.8f * dens, center = c, alpha = fade)
            // gravidade da falha: 1 a 3 pontinhos brancos
            for (s in 0 until p.severity) {
                drawCircle(
                    color = Color.White, radius = 1.5f * dens,
                    center = Offset(px + (s - (p.severity - 1) / 2f) * 5f * dens, py + r + 6f * dens),
                    alpha = 0.9f * fade
                )
            }
        }
    }

    // ------------------------------------------------------------------ efeitos

    private fun hash(k: Int): Float {
        val s = sin(k * 12.9898f) * 43758.547f
        return abs(s - kotlin.math.floor(s))
    }

    /** Jato de ventilação saindo do reator. */
    private fun DrawScope.drawVent(w: GameWorld) {
        val fx = w.ventFx
        for (k in 0 until 14) {
            val u = ((1f - fx) * 1.3f + k * 0.07f) % 1f
            val spread = u * 0.30f
            proj(1.0f + u * 0.9f, (hash(k) - 0.5f) * 2f * spread, (hash(k + 40) - 0.5f) * 2f * spread)
            drawCircle(
                color = Color(0xFFBFEFFF), radius = (2.5f + 5f * u) * dens,
                center = Offset(ox, oy), alpha = ((1f - u) * min(1f, fx * 1.6f) * 0.8f).coerceIn(0f, 1f)
            )
        }
    }

    private fun DrawScope.drawExplosion() {
        val c = Offset(cx, cy)
        if (boom < 0.5f) {
            val k = 1f - boom / 0.5f
            val rad = unit * (0.3f + 2.4f * boom)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.9f * k), Pal.Orange.copy(alpha = 0.6f * k), Color.Transparent),
                    center = c, radius = rad
                ),
                radius = rad, center = c
            )
        }
        for (i in 0 until 36) {
            val a = i * 2.399f
            val sp = 0.4f + hash(i) * 1.1f
            val d = boom * sp * unit * 2.2f
            drawCircle(
                color = if (i % 2 == 0) Pal.Orange else Pal.Red,
                radius = (1.5f + hash(i + 50) * 2.5f) * dens,
                center = Offset(c.x + cos(a) * d, c.y + sin(a) * d),
                alpha = (1f - boom).coerceIn(0f, 1f)
            )
        }
    }

    private companion object {
        const val STARS = 56
        val POD_ARM = intArrayOf(0, 1, 2, 0, 1, 2)
        val POD_X = floatArrayOf(-0.40f, -0.22f, -0.02f, 0.18f, 0.34f, 0.48f)
    }
}
