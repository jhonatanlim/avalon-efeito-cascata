package br.com.jhonatan.avalon.ui

import kotlin.math.abs

/**
 * A "câmera" do holograma, controlada pelo dedo do jogador:
 *  - arrastar (sem zoom) gira a nave (yaw/tilt);
 *  - pinça amplia e reduz (0,8x a 2,5x) em volta do ponto entre os dedos;
 *  - com zoom alto, arrastar move a imagem;
 *  - toque duplo (ou o botão VISTA) volta tudo ao normal.
 * São campos simples: o Canvas lê a cada quadro, sem recompor a tela.
 */
class HoloCamera {
    var zoom = 1f
    var panX = 0f
    var panY = 0f
    var yaw = 0f
    var tilt = 0f

    val altered: Boolean
        get() = abs(zoom - 1f) > 0.02f || abs(panX) > 1f || abs(panY) > 1f || abs(yaw) > 0.03f || abs(tilt) > 0.03f

    fun reset() {
        zoom = 1f
        panX = 0f
        panY = 0f
        yaw = 0f
        tilt = 0f
    }

    /** Mantém a imagem dentro da tela: sem zoom não há como arrastá-la para fora. */
    fun clampPan(w: Float, h: Float) {
        val mx = maxOf(0f, zoom - 1f) * w * 0.5f
        val my = maxOf(0f, zoom - 1f) * h * 0.5f
        panX = panX.coerceIn(-mx, mx)
        panY = panY.coerceIn(-my, my)
    }

    /**
     * Um passo do gesto: [cx],[cy] é o ponto entre os dedos, [dx],[dy] o quanto ele andou e
     * [zoomChange] o fator de pinça deste passo (1 = sem pinça). [w],[h] é o tamanho da área.
     */
    fun gesture(cx: Float, cy: Float, dx: Float, dy: Float, zoomChange: Float, w: Float, h: Float) {
        val z0 = zoom
        val z1 = (z0 * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
        if (z1 != z0) {
            // o ponto sob os dedos fica parado enquanto a imagem cresce ou encolhe
            val bx = w * CENTER_X
            val by = h * CENTER_Y
            val k = z1 / z0
            panX = (cx - bx) - ((cx - bx) - panX) * k
            panY = (cy - by) - ((cy - by) - panY) * k
            zoom = z1
        }
        if (zoomChange == 1f && zoom <= ORBIT_MAX_ZOOM) {
            yaw = (yaw + dx * 0.006f).coerceIn(-MAX_YAW, MAX_YAW)
            tilt = (tilt - dy * 0.004f).coerceIn(-MAX_TILT, MAX_TILT)
        } else {
            panX += dx
            panY += dy
        }
        clampPan(w, h)
    }

    companion object {
        const val MIN_ZOOM = 0.8f
        const val MAX_ZOOM = 2.5f
        const val ORBIT_MAX_ZOOM = 1.35f
        const val MAX_YAW = 1.1f
        const val MAX_TILT = 0.6f
        const val CENTER_X = 0.52f
        const val CENTER_Y = 0.45f
    }
}
