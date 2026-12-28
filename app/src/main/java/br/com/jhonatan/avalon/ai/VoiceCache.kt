package br.com.jhonatan.avalon.ai

import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Um trecho de voz já pronto: PCM de 16 bits, mono, na taxa [rate]. */
class Clip(val pcm: ByteArray, val rate: Int) {
    val durationMs: Long get() = pcm.size / 2L * 1000L / rate
}

/**
 * Guarda no aparelho as falas já geradas, para tocar de novo na hora e sem internet.
 * Um arquivo por fala (nome = hash da voz + estilo + texto): 4 bytes com a taxa e depois o PCM.
 * Passou do limite, apaga as que ficaram mais tempo sem tocar. Kotlin/JVM puro.
 */
class VoiceCache(private val dir: File, private val maxBytes: Long = 120L * 1024 * 1024) {

    fun key(voice: String, style: VoiceStyle, text: String): String {
        val md = MessageDigest.getInstance("SHA-1")
        val raw = md.digest("$voice|${style.tag}|$text".toByteArray(Charsets.UTF_8))
        return raw.joinToString("") { "%02x".format(it) }
    }

    private fun file(key: String) = File(dir, "$key.pcm")

    fun has(key: String): Boolean = file(key).isFile

    fun get(key: String): Clip? {
        val f = file(key)
        if (!f.isFile) return null
        return try {
            val b = f.readBytes()
            if (b.size < 8) {
                f.delete()
                return null
            }
            val rate = ((b[0].toInt() and 0xFF) shl 24) or ((b[1].toInt() and 0xFF) shl 16) or
                ((b[2].toInt() and 0xFF) shl 8) or (b[3].toInt() and 0xFF)
            f.setLastModified(System.currentTimeMillis())
            Clip(b.copyOfRange(4, b.size), rate)
        } catch (e: IOException) {
            null
        }
    }

    fun put(key: String, clip: Clip) {
        try {
            dir.mkdirs()
            val out = ByteArray(4 + clip.pcm.size)
            out[0] = (clip.rate ushr 24).toByte()
            out[1] = (clip.rate ushr 16).toByte()
            out[2] = (clip.rate ushr 8).toByte()
            out[3] = clip.rate.toByte()
            System.arraycopy(clip.pcm, 0, out, 4, clip.pcm.size)
            val tmp = File(dir, "$key.tmp")
            tmp.writeBytes(out)
            if (!tmp.renameTo(file(key))) tmp.delete()
            trim()
        } catch (e: IOException) {
            // sem espaço ou sem permissão: a fala só não fica guardada
        }
    }

    fun delete(key: String) {
        file(key).delete()
    }

    fun sizeBytes(): Long = dir.listFiles()?.filter { it.name.endsWith(".pcm") }?.sumOf { it.length() } ?: 0L

    fun count(): Int = dir.listFiles()?.count { it.name.endsWith(".pcm") } ?: 0

    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun trim() {
        val files = dir.listFiles()?.filter { it.name.endsWith(".pcm") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= maxBytes * 9 / 10) break
            total -= f.length()
            f.delete()
        }
    }
}
