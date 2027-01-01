package br.com.jhonatan.avalon.ai

import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.Base64

/**
 * Jeito de falar de cada humor na voz da nuvem. O texto de [style] vai como "estilo" da fala (a API nova);
 * [legacyPrefix] é o mesmo pedido escrito como frase, para o formato antigo da API.
 */
enum class VoiceStyle(val tag: String, val style: String, val legacyPrefix: String) {
    CALMA(
        "calma",
        "warm, calm and gentle; a natural, human, conversational voice with a slight smile; speaking Brazilian Portuguese",
        "Diga com uma voz calma, calorosa e natural, em português do Brasil: "
    ),
    TENSA(
        "tensa",
        "alert and focused; a little faster and firmer, but still warm and human, never robotic; speaking Brazilian Portuguese",
        "Diga com uma voz atenta e firme, um pouco mais rápida, mas ainda humana e calorosa, em português do Brasil: "
    ),
    ALIVIADA(
        "aliviada",
        "relieved and warm; a little slower, with a soft smile; speaking Brazilian Portuguese",
        "Diga com uma voz aliviada e acolhedora, um pouco mais devagar, em português do Brasil: "
    ),
    URGENTE(
        "urgente",
        "urgent but controlled; clear, quick and serious, still human; speaking Brazilian Portuguese",
        "Diga com urgência, mas com controle, de forma clara e firme, em português do Brasil: "
    );

    companion object {
        fun of(mood: Mood, priority: Priority): VoiceStyle = when {
            priority == Priority.CRITICAL -> URGENTE
            mood == Mood.TENSA -> TENSA
            mood == Mood.ALIVIADA -> ALIVIADA
            else -> CALMA
        }
    }
}

/** Uma fala fixa que vale a pena deixar pronta no aparelho (usada no "baixar falas"). */
class PackLine(val text: String, val style: VoiceStyle)

/** Por que uma voz da nuvem falhou (decide quanto tempo esperar antes de tentar de novo). */
enum class TtsError { NO_KEY, OFFLINE, TIMEOUT, AUTH, QUOTA, QUOTA_DAY, SERVER, NOT_FOUND, BAD_REQUEST, BAD_RESPONSE, THROTTLED }

sealed class TtsResult {
    /** Áudio PCM de 16 bits, mono, com a taxa de amostragem em [rate] (a API entrega 24000 Hz). */
    class Ok(val pcm: ByteArray, val rate: Int, val format: String) : TtsResult()

    class Fail(val kind: TtsError, val message: String, val retryAfterMs: Long = 0L) : TtsResult()
}

/**
 * Cliente do Gemini TTS (Kotlin/JVM puro, sem Android). Tenta o formato novo da API (Interactions) e,
 * se o servidor disser que ele não existe, o formato antigo (generateContent). Lembra qual funcionou.
 * Nunca escreve a chave em log nem na URL: ela vai no cabeçalho x-goog-api-key.
 */
class GeminiTts(
    private val baseUrl: String = "https://generativelanguage.googleapis.com",
    private val connectTimeoutMs: Int = 6_000,
    private val readTimeoutMs: Int = 25_000
) {
    @Volatile var apiKey: String = ""
    @Volatile var voice: String = "Aoede"

    /** 0 = formato novo (Interactions), 1 = formato antigo (generateContent). */
    @Volatile var mode: Int = 0
        private set

    /** Volta a usar o formato que já funcionou antes (guardado no aparelho), para não gastar um pedido à toa. */
    fun useMode(m: Int) { mode = if (m == 1) 1 else 0 }

    val modeName: String get() = if (mode == 0) "formato novo" else "formato antigo"

    fun synthesize(text: String, style: VoiceStyle): TtsResult {
        val key = apiKey.trim()
        if (key.isEmpty()) return TtsResult.Fail(TtsError.NO_KEY, "Nenhuma chave configurada.")
        val order = if (mode == 0) intArrayOf(0, 1) else intArrayOf(1, 0)
        var last: TtsResult.Fail? = null
        for (m in order) {
            val r = call(m, key, text, style)
            if (r is TtsResult.Ok) {
                mode = m
                return r
            }
            r as TtsResult.Fail
            last = r
            // só vale tentar o outro formato quando o servidor diz "isso não existe" ou "formato inválido"
            if (r.kind != TtsError.NOT_FOUND && r.kind != TtsError.BAD_REQUEST) return r
        }
        return last ?: TtsResult.Fail(TtsError.BAD_RESPONSE, "Sem resposta.")
    }

    private fun call(m: Int, key: String, text: String, style: VoiceStyle): TtsResult {
        val url: String
        val body: String
        if (m == 0) {
            url = "$baseUrl/v1beta/interactions"
            body = interactionsBody(MODEL_NEW, text, style, voice)
        } else {
            url = "$baseUrl/v1beta/models/$MODEL_OLD:generateContent"
            body = legacyBody(text, style, voice)
        }
        val raw = try {
            post(url, key, body)
        } catch (e: SocketTimeoutException) {
            return TtsResult.Fail(TtsError.TIMEOUT, "A internet demorou demais para responder.")
        } catch (e: IOException) {
            return TtsResult.Fail(TtsError.OFFLINE, "Sem conexão com a internet.")
        }
        if (raw.code !in 200..299) return classify(raw)
        val audio = extractAudio(raw.body)
            ?: return TtsResult.Fail(TtsError.BAD_RESPONSE, "A resposta não trouxe áudio (${raw.body.take(120)}).")
        return TtsResult.Ok(audio.pcm, audio.rate, if (m == 0) "novo" else "antigo")
    }

    private class Raw(val code: Int, val body: String, val retryAfterHeader: String?)

    private fun post(url: String, key: String, body: String): Raw {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = connectTimeoutMs
            c.readTimeout = readTimeoutMs
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.setRequestProperty("x-goog-api-key", key)
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else (c.errorStream ?: c.inputStream)
            val text = stream.use { String(it.readBytes(), Charsets.UTF_8) }
            return Raw(code, text, c.getHeaderField("Retry-After"))
        } finally {
            c.disconnect()
        }
    }

    private fun classify(r: Raw): TtsResult.Fail {
        val msg = errorMessage(r.body) ?: r.body.trim().take(160)
        val lower = msg.lowercase()
        val retry = retryDelayMs(r)
        return when {
            r.code == 401 || r.code == 403 -> TtsResult.Fail(TtsError.AUTH, "Chave recusada pelo Google: $msg")
            r.code == 400 && (lower.contains("api key") || lower.contains("api_key")) ->
                TtsResult.Fail(TtsError.AUTH, "Chave inválida: $msg")
            r.code == 429 && isDailyQuota(r.body, retry) ->
                TtsResult.Fail(TtsError.QUOTA_DAY, "Limite diário do Google atingido: $msg", retry)
            r.code == 429 -> TtsResult.Fail(TtsError.QUOTA, "Limite de uso do Google atingido: $msg", retry)
            r.code == 404 -> TtsResult.Fail(TtsError.NOT_FOUND, "Não encontrado: $msg")
            r.code in 400..499 -> TtsResult.Fail(TtsError.BAD_REQUEST, "Pedido recusado (${r.code}): $msg")
            else -> TtsResult.Fail(TtsError.SERVER, "Erro no servidor do Google (${r.code}): $msg")
        }
    }

    /** O 429 do Google diz qual cota estourou (…PerMinute… ou …PerDay…); esperar mais de 10 min também indica cota do dia. */
    private fun isDailyQuota(body: String, retryMs: Long): Boolean {
        val b = body.lowercase()
        return (b.contains("perday") && !b.contains("perminute")) || retryMs > 10 * 60_000L
    }

    private fun errorMessage(body: String): String? {
        val root = MiniJson.parse(body) as? Map<*, *> ?: return null
        val err = root["error"] as? Map<*, *> ?: return null
        return err["message"] as? String
    }

    private fun retryDelayMs(r: Raw): Long {
        r.retryAfterHeader?.trim()?.toLongOrNull()?.let { return it * 1000L }
        val m = Regex("\"retryDelay\"\\s*:\\s*\"(\\d+(?:\\.\\d+)?)s\"").find(r.body) ?: return 0L
        return (m.groupValues[1].toDouble() * 1000.0).toLong()
    }

    companion object {
        const val MODEL_NEW = "gemini-3.8-flash-tts"
        const val MODEL_OLD = "gemini-2.5-flash-preview-tts"

        /** Vozes que o jogo oferece (nome da API, como a voz soa segundo o Google). */
        val VOICES = listOf(
            "Aoede" to "leve",
            "Sulafat" to "calorosa",
            "Vindemiatrix" to "suave",
            "Achernar" to "macia"
        )

        fun interactionsBody(model: String, text: String, style: VoiceStyle, voice: String): String =
            "{\"model\":${MiniJson.quote(model)}," +
                "\"input\":[{\"type\":\"user_input\",\"content\":[{\"type\":\"text\",\"text\":${MiniJson.quote(text)}," +
                "\"annotations\":[{\"type\":\"speech_metadata\",\"style\":${MiniJson.quote(style.style)}}]}]}]," +
                "\"response_format\":{\"type\":\"audio\"}," +
                "\"generation_config\":{\"speech_config\":[{\"voice\":${MiniJson.quote(voice)}}]}}"

        fun legacyBody(text: String, style: VoiceStyle, voice: String): String =
            "{\"contents\":[{\"parts\":[{\"text\":${MiniJson.quote(style.legacyPrefix + text)}}]}]," +
                "\"generationConfig\":{\"responseModalities\":[\"AUDIO\"]," +
                "\"speechConfig\":{\"voiceConfig\":{\"prebuiltVoiceConfig\":{\"voiceName\":${MiniJson.quote(voice)}}}}}}"

        class Audio(val pcm: ByteArray, val rate: Int)

        /**
         * Procura o áudio em qualquer formato de resposta conhecido: um bloco {"type":"audio","data":...} (API nova,
         * WAV ou PCM cru) ou {"inlineData":{"mimeType":...,"data":...}} (API antiga, PCM cru). Usa o último achado.
         */
        fun extractAudio(json: String): Audio? {
            val root = MiniJson.parse(json) ?: return null
            var found: Pair<String, String>? = null // (mime, base64)

            fun walk(n: Any?) {
                when (n) {
                    is Map<*, *> -> {
                        val data = n["data"] as? String
                        val mime = (n["mime_type"] ?: n["mimeType"]) as? String ?: ""
                        val type = n["type"] as? String ?: ""
                        if (data != null && data.length > 64 && (type == "audio" || mime.startsWith("audio"))) {
                            found = mime to data
                        }
                        for (v in n.values) walk(v)
                    }
                    is List<*> -> for (v in n) walk(v)
                }
            }
            walk(root)
            val (mime, b64) = found ?: return null
            val bytes = try {
                Base64.getMimeDecoder().decode(b64)
            } catch (e: IllegalArgumentException) {
                return null
            }
            return decodeAudio(bytes, mime)
        }

        /** WAV (com cabeçalho RIFF) ou PCM cru de 16 bits; sempre devolve PCM mono de 16 bits. */
        fun decodeAudio(bytes: ByteArray, mime: String): Audio? {
            var rate = Regex("rate=(\\d+)").find(mime)?.groupValues?.get(1)?.toIntOrNull() ?: 24_000
            var channels = 1
            var pcm = bytes
            if (bytes.size > 44 && bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
                bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte()
            ) {
                var p = 12
                var dataStart = -1
                var dataLen = 0
                var bits = 16
                while (p + 8 <= bytes.size) {
                    val id = String(bytes, p, 4, Charsets.ISO_8859_1)
                    val size = le32(bytes, p + 4)
                    if (id == "fmt " && p + 8 + 16 <= bytes.size) {
                        channels = le16(bytes, p + 10)
                        rate = le32(bytes, p + 12)
                        bits = le16(bytes, p + 22)
                    } else if (id == "data") {
                        dataStart = p + 8
                        // em respostas em fluxo o tamanho pode vir 0 ou 0xFFFFFFFF: vale até o fim do arquivo
                        dataLen = if (size <= 0 || dataStart + size > bytes.size) bytes.size - dataStart else size
                        break
                    }
                    p += 8 + size + (size and 1)
                    if (size < 0) break
                }
                if (dataStart < 0 || bits != 16) return null
                pcm = bytes.copyOfRange(dataStart, dataStart + dataLen)
            }
            if (channels == 2) pcm = downmix(pcm)
            if (pcm.size < 2_400 || rate < 8_000 || rate > 48_000) return null
            if (pcm.size % 2 != 0) pcm = pcm.copyOf(pcm.size - 1)
            return Audio(pcm, rate)
        }

        private fun le16(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
        private fun le32(b: ByteArray, o: Int) = le16(b, o) or (le16(b, o + 2) shl 16)

        private fun downmix(st: ByteArray): ByteArray {
            val n = st.size / 4
            val out = ByteArray(n * 2)
            for (i in 0 until n) {
                val l = (le16(st, i * 4) shl 16) shr 16
                val r = (le16(st, i * 4 + 2) shl 16) shr 16
                val m = (l + r) / 2
                out[i * 2] = (m and 0xFF).toByte()
                out[i * 2 + 1] = ((m shr 8) and 0xFF).toByte()
            }
            return out
        }

        /** A voz do Gemini costuma sair baixa: puxa o pico para ~85% sem estourar (e nunca amplifica ruído). */
        fun normalize(pcm: ByteArray): ByteArray {
            var peak = 1
            var i = 0
            while (i + 1 < pcm.size) {
                val s = (le16(pcm, i) shl 16) shr 16
                val a = if (s < 0) -s else s
                if (a > peak) peak = a
                i += 2
            }
            if (peak < 400) return pcm
            val gain = (0.85f * 32767f / peak).coerceIn(0.5f, 6f)
            if (gain in 0.97f..1.03f) return pcm
            val out = ByteArray(pcm.size)
            i = 0
            while (i + 1 < pcm.size) {
                val s = (le16(pcm, i) shl 16) shr 16
                val v = (s * gain).toInt().coerceIn(-32768, 32767)
                out[i] = (v and 0xFF).toByte()
                out[i + 1] = ((v shr 8) and 0xFF).toByte()
                i += 2
            }
            return out
        }
    }
}
