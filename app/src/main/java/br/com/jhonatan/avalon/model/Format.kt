package br.com.jhonatan.avalon.model

import java.util.Locale

private val PT_BR: Locale = Locale.forLanguageTag("pt-BR")

/** 125 s -> "02:05" */
fun clock(totalSeconds: Int): String {
    val s = if (totalSeconds < 0) 0 else totalSeconds
    val m = (s / 60).toString().padStart(2, '0')
    val r = (s % 60).toString().padStart(2, '0')
    return "$m:$r"
}

/** 12345 -> "12.345" (separador de milhar brasileiro) */
fun pts(n: Int): String = String.format(PT_BR, "%,d", n)
