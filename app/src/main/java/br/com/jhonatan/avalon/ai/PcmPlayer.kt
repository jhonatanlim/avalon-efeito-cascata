package br.com.jhonatan.avalon.ai

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.PlaybackParams
import android.os.Handler
import android.os.Looper

/**
 * Toca um [Clip] (PCM 16 bits mono) com AudioTrack. Uma fala por vez; chamar [play] de novo ou [stop] corta a
 * atual. [onDone] só é chamado se a fala terminou sozinha (nunca depois de um [stop]). Tudo na thread principal.
 */
class PcmPlayer {

    private val main = Handler(Looper.getMainLooper())
    private var track: AudioTrack? = null
    private var token = 0

    fun play(clip: Clip, speed: Float, pitch: Float, onDone: () -> Unit): Boolean {
        stop()
        val my = ++token
        val frames = clip.pcm.size / 2
        val t = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(clip.rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(clip.pcm.size)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        } catch (e: IllegalArgumentException) {
            return false
        } catch (e: UnsupportedOperationException) {
            return false
        }
        if (t.state != AudioTrack.STATE_INITIALIZED) {
            t.release()
            return false
        }
        t.write(clip.pcm, 0, clip.pcm.size)
        var s = speed
        try {
            t.playbackParams = PlaybackParams().setSpeed(speed).setPitch(pitch)
        } catch (e: IllegalArgumentException) {
            s = 1f // aparelho que não aceita mudar a velocidade: toca normal
        }
        track = t
        val finish = Runnable {
            if (token == my) {
                release()
                onDone()
            }
        }
        // o fim é detectado por tempo (duração / velocidade + folga): mais confiável que marcadores de posição
        val ms = (clip.durationMs / s.coerceAtLeast(0.5f)).toLong() + 350L
        try {
            t.play()
        } catch (e: IllegalStateException) {
            release()
            return false
        }
        main.postDelayed(finish, ms)
        return true
    }

    val isPlaying: Boolean get() = track != null

    fun stop() {
        token++
        main.removeCallbacksAndMessages(null)
        release()
    }

    private fun release() {
        val t = track ?: return
        track = null
        try {
            t.stop()
        } catch (e: IllegalStateException) {
            // já parado
        }
        t.release()
    }
}
