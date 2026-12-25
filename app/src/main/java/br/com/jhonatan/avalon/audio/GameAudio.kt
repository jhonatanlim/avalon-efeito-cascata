package br.com.jhonatan.avalon.audio

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Efeitos sonoros simples (ToneGenerator, sem arquivos de áudio) e vibração curta.
 * Tudo é "melhor esforço": se o aparelho não suportar, simplesmente não toca.
 */
class GameAudio(context: Context) {

    private var tone: ToneGenerator? = try {
        ToneGenerator(AudioManager.STREAM_MUSIC, 60)
    } catch (e: RuntimeException) {
        null
    }

    private val vibrator: Vibrator? = try {
        if (Build.VERSION.SDK_INT >= 31) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    } catch (e: Exception) {
        null
    }

    private var lastImpact = 0L
    private var lastAlert = 0L

    /** true = nenhum som (os bips). A vibração continua: ela é tato, não som. */
    @Volatile var silent = false

    /**
     * Impacto de meteoro: a vibração é proporcional ao tamanho. O bip só toca se o sintetizador
     * (que já faz o estrondo) não estiver disponível.
     */
    fun impact(strong: Boolean, synthCovers: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (now - lastImpact < (if (strong) 110L else 150L)) return
        lastImpact = now
        if (!synthCovers) beep(ToneGenerator.TONE_SUP_PIP, if (strong) 90 else 45)
        buzz(if (strong) 48L else 14L, if (strong) 230 else 70)
    }

    /** "Tum-tum" do coração da nave: escudo em estado crítico. */
    fun heartbeat() {
        try {
            vibrator?.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 45, 95, 38), intArrayOf(0, 210, 0, 140), -1)
            )
        } catch (e: Exception) {
            // sem vibração, sem problema
        }
    }

    /** Trepidação do reator crítico; [level] vai de 0 a 1. */
    fun rumble(level: Float) {
        buzz(55L, (70 + 130 * level.coerceIn(0f, 1f)).toInt())
    }

    fun alert() {
        val now = SystemClock.uptimeMillis()
        if (now - lastAlert < 1500L) return
        lastAlert = now
        beep(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 260)
        buzz(90)
    }

    fun repairDone() = beep(ToneGenerator.TONE_PROP_ACK, 220)

    fun repairFailed() = beep(ToneGenerator.TONE_PROP_NACK, 260)

    fun tap() = beep(ToneGenerator.TONE_PROP_BEEP, 60)

    fun vent() = beep(ToneGenerator.TONE_PROP_BEEP2, 140)

    fun boom() {
        beep(ToneGenerator.TONE_SUP_CONGESTION, 900)
        buzz(450)
    }

    private fun beep(type: Int, ms: Int) {
        if (silent) return
        try {
            tone?.startTone(type, ms)
        } catch (e: RuntimeException) {
            // sem som, sem problema
        }
    }

    private fun buzz(ms: Long, amplitude: Int = VibrationEffect.DEFAULT_AMPLITUDE) {
        try {
            vibrator?.vibrate(VibrationEffect.createOneShot(ms, amplitude))
        } catch (e: Exception) {
            // sem vibração, sem problema
        }
    }

    fun release() {
        try {
            tone?.release()
        } catch (e: RuntimeException) {
            // ignora
        }
        tone = null
    }
}
