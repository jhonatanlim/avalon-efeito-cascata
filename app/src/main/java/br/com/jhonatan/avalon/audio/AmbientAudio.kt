package br.com.jhonatan.avalon.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process

/**
 * Toca o [SynthCore] numa thread própria com AudioTrack (PCM 16 bits, mono).
 * A thread só existe enquanto o jogo está rolando; tudo é "melhor esforço": se o aparelho
 * não deixar criar o AudioTrack, o jogo segue normalmente (só com os bips).
 */
class AmbientAudio {

    private val core = SynthCore(SAMPLE_RATE)
    val params: AmbientParams get() = core.params

    /** false se o aparelho recusou o AudioTrack. */
    @Volatile var available = true
        private set

    private val lock = Any()
    private var generation = 0
    private var thread: Thread? = null

    /** Só aceita gatilhos (impactos, batimentos) enquanto está tocando, para não acumular rajadas. */
    @Volatile private var active = false

    fun setActive(active: Boolean) {
        synchronized(lock) {
            if (active) {
                if (thread?.isAlive == true || !available) return
                core.params.smallImpacts.set(0)
                core.params.bigImpacts.set(0)
                core.params.heartbeats.set(0)
                this.active = true
                val gen = ++generation
                thread = Thread({ loop(gen) }, "avalon-ambient").apply {
                    isDaemon = true
                    start()
                }
            } else {
                this.active = false
                if (thread != null) {
                    generation++ // a thread atual percebe e encerra sozinha
                    thread = null
                }
            }
        }
    }

    fun release() = setActive(false)

    fun impact(strong: Boolean) {
        if (!active) return
        if (strong) core.params.bigImpacts.incrementAndGet() else core.params.smallImpacts.incrementAndGet()
    }

    fun heartbeat() {
        if (!active) return
        core.params.heartbeats.incrementAndGet()
    }

    private fun isCurrent(gen: Int): Boolean = synchronized(lock) { gen == generation }

    private fun loop(gen: Int) {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        } catch (e: Exception) {
            // prioridade padrão
        }
        var track: AudioTrack? = null
        try {
            val minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            val bytes = maxOf(minBuf, CHUNK * 2 * 3)
            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            track.play()
            val f = FloatArray(CHUNK)
            val s = ShortArray(CHUNK)
            while (isCurrent(gen)) {
                synchronized(core) { core.render(f, CHUNK) }
                for (i in 0 until CHUNK) {
                    val v = f[i] * 32767f
                    s[i] = (if (v > 32767f) 32767f else if (v < -32768f) -32768f else v).toInt().toShort()
                }
                val written = track.write(s, 0, CHUNK)
                if (written < 0) break // erro do dispositivo
            }
        } catch (e: Throwable) {
            available = false
        } finally {
            try {
                track?.stop()
            } catch (e: Exception) {
                // ignora
            }
            try {
                track?.release()
            } catch (e: Exception) {
                // ignora
            }
        }
    }

    companion object {
        const val SAMPLE_RATE = 22050
        const val CHUNK = 512
    }
}
