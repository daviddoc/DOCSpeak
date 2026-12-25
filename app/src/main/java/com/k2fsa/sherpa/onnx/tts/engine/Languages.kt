package com.k2fsa.sherpa.onnx.tts.engine

import java.util.Locale

/**
 * Un idioma se escribe «en-US» (la voz) o «en» (la familia: lo que se elige en la app).
 * Android y las apps que leen usan a veces el código de tres letras («eng»).
 */
object Languages {
    const val SPANISH = "es"
    private val ES = Locale("es", "ES")

    fun family(tag: String): String = tag.substringBefore('-').lowercase().let { if (it == "nb" || it == "nn") "no" else it }

    fun locale(tag: String): Locale = Locale(tag.substringBefore('-'), tag.substringAfter('-', ""))

    /** «inglés», «inglés (Reino Unido)»… */
    fun name(tag: String): String {
        val l = Locale(family(tag), "").getDisplayLanguage(ES).replaceFirstChar { it.uppercase() }
        return if ('-' in tag) "$l (${country(tag)})" else l
    }

    fun country(tag: String): String = locale(tag).getDisplayCountry(ES)

    fun iso3(tag: String): String = try { Locale(family(tag), "").isO3Language } catch (e: Exception) { family(tag) }
    fun country3(tag: String): String = try { locale(tag).isO3Country } catch (e: Exception) { "" }

    private val known: Map<String, String> by lazy {
        Locale.getISOLanguages().associateBy { try { Locale(it, "").isO3Language } catch (e: Exception) { it } }
    }

    /** De «eng», «en» o «EN» a «en». Java aún devuelve los códigos antiguos de hebreo e indonesio. */
    fun fromAndroid(code: String?): String? {
        val c = code?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        val two = if (c.length == 3) known[c] ?: return null else c
        return family(when (two) { "iw" -> "he"; "in" -> "id"; "ji" -> "yi"; else -> two })
    }

    /** El idioma que dice el propio nombre de un modelo: vits-piper-en_US-amy, pocket-french… */
    fun fromFileName(name: String): String? {
        Regex("(?<![A-Za-z])([a-z]{2})[_-]([A-Z]{2})(?![A-Za-z])").find(name)?.let { m ->
            if (m.groupValues[1] in Locale.getISOLanguages()) return "${m.groupValues[1]}-${m.groupValues[2]}"
        }
        return ENGLISH_NAMES.entries.firstOrNull { it.key in name.lowercase() }?.value
    }

    val ENGLISH_NAMES = mapOf(
        "spanish" to "es-ES", "english" to "en-US", "french" to "fr-FR", "german" to "de-DE", "italian" to "it-IT", "portuguese" to "pt-PT",
    )

    /** Los que lee Supertonic. */
    val SUPERTONIC = ("en ko ja ar bg cs da de el es et fi fr hi hr hu id it lt lv nl pl pt ro ru sk sl sv tr uk vi").split(' ')

    /** Todos los que se pueden elegir al importar: los del catálogo y los de Supertonic, español el primero. */
    val all: List<String> by lazy {
        (Voices.catalog.map { family(it.lang) } + SUPERTONIC).distinct().sortedWith(compareBy({ it != SPANISH }, { plain(name(it)) }))
    }

    /** Sin tildes, para ordenar y buscar. */
    fun plain(s: String): String = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

    /** Nombre del idioma para eSpeak, que es quien pronuncia en Kokoro. */
    fun espeak(tag: String): String = when (tag) {
        "en-GB" -> "en-gb-x-rp"; "pt-BR" -> "pt-br"; "pt-PT", "pt" -> "pt"
        else -> when (val f = family(tag)) { "en" -> "en-us"; "zh" -> ""; "no" -> "nb"; else -> f }
    }
}
