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

    fun impact(strong: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (now - lastImpact < 220L) return
        lastImpact = now
        beep(ToneGenerator.TONE_SUP_PIP, if (strong) 90 else 45)
        if (strong) buzz(35)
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
        try {
            tone?.startTone(type, ms)
        } catch (e: RuntimeException) {
            // sem som, sem problema
        }
    }

    private fun buzz(ms: Long) {
        try {
            vibrator?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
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
