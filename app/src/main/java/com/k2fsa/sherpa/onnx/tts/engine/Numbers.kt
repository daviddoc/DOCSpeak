package com.k2fsa.sherpa.onnx.tts.engine

import android.icu.text.DecimalFormatSymbols
import android.icu.text.MessageFormat
import android.icu.util.ULocale

/**
 * Pasa a letra los números en los idiomas que no son el español. Solo hace falta con Pocket y
 * Supertonic, que se atragantan con las cifras; Piper y Kokoro las leen bien por su cuenta.
 */
object Numbers {
    private val cache = HashMap<String, Format>()

    private class Format(tag: String) {
        private val plain = MessageFormat("{0,spellout}", ULocale(tag.replace('-', '_')))
        // «nineteen eighty-seven». Donde no hay regla para los años, Android usa la normal.
        private val year = MessageFormat("{0,spellout,%spellout-numbering-year}", ULocale(tag.replace('-', '_')))
        fun words(n: Number): String = plain.format(arrayOf<Any>(n))
        fun year(n: Number): String = year.format(arrayOf<Any>(n))
        val symbols: DecimalFormatSymbols = DecimalFormatSymbols.getInstance(ULocale(tag.replace('-', '_')))
        val decimal = symbols.decimalSeparator
        val number: Regex

        init {
            val g = "[" + Regex.escape(symbols.groupingSeparator.toString()) + "\\u00A0\\u202F]"
            number = Regex("(?<![\\p{L}\\d])(\\d{1,3}(?:$g\\d{3})+|\\d+)(?:" + Regex.escape(decimal.toString()) + "(\\d+))?(?![\\p{L}\\d])")
        }
    }

    @Synchronized
    fun spell(text: String, lang: String): String {
        if (text.none { it.isDigit() }) return text
        val f = try { cache.getOrPut(lang) { Format(lang) } } catch (e: Exception) { return text }
        return f.number.replace(text) { m ->
            val whole = m.groupValues[1]
            val digits = whole.filter { it.isDigit() }
            val n = digits.toLongOrNull()
            // Un teléfono o un código se lee mejor tal cual que como un número enorme.
            if (n == null || digits.length > 12 || digits.length > 1 && digits[0] == '0') return@replace m.value
            val fraction = m.groupValues[2]
            when {
                fraction.isNotEmpty() -> f.words("$digits.$fraction".toDouble())
                whole.length == 4 && n in 1100..1999 -> f.year(n)
                else -> f.words(n)
            }.replace("\u00AD", "") // el alemán trae guiones opcionales dentro de la palabra
        }
    }
}
