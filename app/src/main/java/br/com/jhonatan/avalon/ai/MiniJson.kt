package br.com.jhonatan.avalon.ai

/**
 * Leitor de JSON minúsculo (Kotlin puro, sem Android) só para ler as respostas da API de voz.
 * Objeto -> Map<String, Any?>, lista -> List<Any?>, texto -> String, número -> Double, true/false -> Boolean,
 * null -> null. Devolve null se o texto não for um JSON válido.
 */
object MiniJson {

    fun parse(text: String): Any? = try {
        val p = Parser(text)
        p.skipWs()
        val v = p.value()
        p.skipWs()
        if (p.atEnd()) v else null
    } catch (e: IllegalStateException) {
        null
    } catch (e: IndexOutOfBoundsException) {
        null
    } catch (e: NumberFormatException) {
        null
    }

    /** Coloca [s] entre aspas, com as barras e caracteres de controle protegidos, pronto para virar JSON. */
    fun quote(s: String): String {
        val sb = StringBuilder(s.length + 2)
        sb.append('"')
        for (ch in s) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch < ' ') sb.append("\\u%04x".format(ch.code)) else sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private class Parser(private val s: String) {
        private var i = 0

        fun atEnd() = i >= s.length

        fun skipWs() {
            while (i < s.length && (s[i] == ' ' || s[i] == '\n' || s[i] == '\r' || s[i] == '\t')) i++
        }

        fun value(): Any? {
            skipWs()
            if (i >= s.length) error("fim inesperado")
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> if (c == '-' || c in '0'..'9') num() else error("caractere inesperado '$c'")
            }
        }

        private fun lit(word: String, v: Any?): Any? {
            if (!s.startsWith(word, i)) error("literal inválido")
            i += word.length
            return v
        }

        private fun num(): Double {
            val st = i
            if (s[i] == '-') i++
            while (i < s.length && (s[i] in '0'..'9' || s[i] == '.' || s[i] == 'e' || s[i] == 'E' || s[i] == '+' || s[i] == '-')) i++
            return s.substring(st, i).toDouble()
        }

        private fun str(): String {
            i++ // aspas de abertura
            val sb = StringBuilder()
            while (true) {
                if (i >= s.length) error("texto sem fim")
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        val e = s[i++]
                        when (e) {
                            'n' -> sb.append('\n')
                            't' -> sb.append('\t')
                            'r' -> sb.append('\r')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000c')
                            'u' -> {
                                sb.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> sb.append(e) // \" \\ \/
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun arr(): List<Any?> {
            i++
            val out = ArrayList<Any?>()
            skipWs()
            if (i < s.length && s[i] == ']') { i++; return out }
            while (true) {
                out.add(value())
                skipWs()
                if (i >= s.length) error("lista sem fim")
                val c = s[i++]
                if (c == ']') return out
                if (c != ',') error("esperava vírgula")
            }
        }

        private fun obj(): Map<String, Any?> {
            i++
            val out = LinkedHashMap<String, Any?>()
            skipWs()
            if (i < s.length && s[i] == '}') { i++; return out }
            while (true) {
                skipWs()
                if (i >= s.length || s[i] != '"') error("esperava nome")
                val k = str()
                skipWs()
                if (i >= s.length || s[i++] != ':') error("esperava dois-pontos")
                out[k] = value()
                skipWs()
                if (i >= s.length) error("objeto sem fim")
                val c = s[i++]
                if (c == '}') return out
                if (c != ',') error("esperava vírgula")
            }
        }
    }
}
