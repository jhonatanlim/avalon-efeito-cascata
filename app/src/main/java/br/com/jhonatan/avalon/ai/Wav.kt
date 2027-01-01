package br.com.jhonatan.avalon.ai

/** Monta um arquivo WAV (PCM 16 bits mono) a partir do áudio cru; usado como reserva no tocador. */
object Wav {
    fun encode(pcm: ByteArray, rate: Int): ByteArray {
        val out = ByteArray(44 + pcm.size)
        fun put(o: Int, s: String) { for (i in s.indices) out[o + i] = s[i].code.toByte() }
        fun le32(o: Int, v: Int) { for (i in 0..3) out[o + i] = ((v shr (8 * i)) and 0xFF).toByte() }
        fun le16(o: Int, v: Int) { out[o] = (v and 0xFF).toByte(); out[o + 1] = ((v shr 8) and 0xFF).toByte() }
        put(0, "RIFF"); le32(4, 36 + pcm.size); put(8, "WAVE")
        put(12, "fmt "); le32(16, 16); le16(20, 1); le16(22, 1); le32(24, rate); le32(28, rate * 2); le16(32, 2); le16(34, 16)
        put(36, "data"); le32(40, pcm.size)
        System.arraycopy(pcm, 0, out, 44, pcm.size)
        return out
    }
}
