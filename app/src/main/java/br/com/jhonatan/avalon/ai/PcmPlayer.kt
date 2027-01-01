package br.com.jhonatan.avalon.ai

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Handler
import android.os.Looper
import java.io.File

/**
 * Toca um [Clip] (PCM 16 bits mono). Uma fala por vez; chamar [play] de novo ou [stop] corta a atual. [onDone] só é
 * chamado se a fala terminou sozinha (nunca depois de um [stop]). Tudo na thread principal.
 *
 * Primeiro tenta o AudioTrack em modo estático; se o aparelho recusar, tenta o MediaPlayer com um WAV temporário.
 * Se os dois falharem, [lastError] diz o porquê (aparece na tela "VOZ DA IA").
 */
class PcmPlayer(context: Context) {

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var track: AudioTrack? = null
    private var media: MediaPlayer? = null
    private var token = 0

    /** Por que a última tentativa de tocar falhou (vazio se deu certo). */
    var lastError: String = ""
        private set

    fun play(clip: Clip, speed: Float, pitch: Float, onDone: () -> Unit): Boolean {
        stop()
        val my = ++token
        lastError = ""
        val e1 = playTrack(clip, speed, pitch, my, onDone) ?: return true
        val e2 = playMedia(clip, speed, pitch, my, onDone) ?: return true
        lastError = "AudioTrack: $e1 | MediaPlayer: $e2"
        return false
    }

    private fun attrs(): AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    /** Devolve null se tocou, ou o motivo da falha. */
    private fun playTrack(clip: Clip, speed: Float, pitch: Float, my: Int, onDone: () -> Unit): String? {
        var t: AudioTrack? = null
        try {
            val size = clip.pcm.size
            if (size < 2) return "áudio vazio"
            t = AudioTrack.Builder()
                .setAudioAttributes(attrs())
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(clip.rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(size)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            // Em modo estático o estado logo depois de criar é STATE_NO_STATIC_DATA (2): "iniciou bem, mas ainda
            // não recebeu os dados". Só vira STATE_INITIALIZED (1) depois do write().
            if (t.state == AudioTrack.STATE_UNINITIALIZED) {
                t.release()
                return "não iniciou (${clip.rate} Hz)"
            }
            val written = t.write(clip.pcm, 0, size)
            if (written != size) {
                t.release()
                return "escreveu $written de $size bytes"
            }
            if (t.state != AudioTrack.STATE_INITIALIZED) {
                val st = t.state
                t.release()
                return "estado $st depois de escrever"
            }
            var s = speed
            try {
                t.playbackParams = PlaybackParams().setSpeed(speed).setPitch(pitch)
            } catch (e: Exception) {
                s = 1f // aparelho que não aceita mudar a velocidade: toca normal
            }
            t.play()
            track = t
            // o fim é detectado por tempo (duração / velocidade + folga): mais confiável que marcadores de posição
            val ms = (clip.durationMs / s.coerceAtLeast(0.5f)).toLong() + 350L
            main.postDelayed({
                if (token == my) {
                    releaseAll()
                    onDone()
                }
            }, ms)
            return null
        } catch (e: Exception) {
            try { t?.release() } catch (_: Exception) { }
            track = null
            return "${e.javaClass.simpleName}: ${e.message}"
        }
    }

    private fun playMedia(clip: Clip, speed: Float, pitch: Float, my: Int, onDone: () -> Unit): String? {
        var mp: MediaPlayer? = null
        try {
            val f = File(app.cacheDir, "voz_tmp.wav")
            f.writeBytes(Wav.encode(clip.pcm, clip.rate))
            mp = MediaPlayer()
            mp.setAudioAttributes(attrs())
            mp.setDataSource(f.absolutePath)
            mp.setOnCompletionListener {
                if (token == my) {
                    releaseAll()
                    onDone()
                }
            }
            mp.setOnErrorListener { _, _, _ ->
                if (token == my) {
                    releaseAll()
                    onDone()
                }
                true
            }
            mp.prepare()
            media = mp
            try {
                mp.playbackParams = PlaybackParams().setSpeed(speed).setPitch(pitch)
            } catch (e: Exception) {
                // sem mudar a velocidade: toca normal
            }
            mp.start()
            return null
        } catch (e: Exception) {
            try { mp?.release() } catch (_: Exception) { }
            media = null
            return "${e.javaClass.simpleName}: ${e.message}"
        }
    }

    val isPlaying: Boolean get() = track != null || media != null

    fun stop() {
        token++
        main.removeCallbacksAndMessages(null)
        releaseAll()
    }

    private fun releaseAll() {
        val t = track
        track = null
        if (t != null) {
            try { t.stop() } catch (_: Exception) { }
            try { t.release() } catch (_: Exception) { }
        }
        val m = media
        media = null
        if (m != null) {
            try { m.stop() } catch (_: Exception) { }
            try { m.release() } catch (_: Exception) { }
        }
    }
}
