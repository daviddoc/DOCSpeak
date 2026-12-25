package com.k2fsa.sherpa.onnx.tts.engine

import android.content.Context
import org.json.JSONObject
import java.io.File

/** Familia del modelo: decide cómo se carga y cómo hay que darle el texto. */
enum class Kind { PIPER, COQUI, HITZ, KOKORO, SUPERTONIC, POCKET }

sealed interface Source {
    /** Modelo ya preparado para sherpa-onnx. */
    data class Ready(val model: String, val tokens: String) : Source

    /** Voz de Piper tal como la publica su autor: se prepara en el móvil. */
    data class RawPiper(val model: String, val json: String) : Source

    /** Paquete .tar.bz2 con todo dentro. */
    data class Archive(val url: String) : Source

    data object Imported : Source
}

/**
 * Una voz. Varias pueden compartir [folder] (un mismo modelo con distinto [sid] o distinta
 * referencia): se descargan y se borran juntas.
 */
data class VoiceInfo(
    val id: String,
    val name: String,
    val detail: String,
    val megabytes: Int,
    val folder: String,
    val kind: Kind,
    val source: Source,
    val sample: Int? = null,
    val sid: Int = 0,
    /** Más de uno: en los ajustes de la voz se elige el número. */
    val speakers: Int = 1,
    /** Pocket copia la voz y el acento de esta grabación (PCM de 16 bits, mono, 24 kHz). */
    val reference: Int? = null,
    val lang: String = "es-ES",
    /** Lo mismo, pero con un .wav que viene en el paquete del modelo. */
    val referenceFile: String? = null,
    /** Muestra que se oye por internet, sin descargar la voz. */
    val sampleUrl: String? = null,
) {
    val family get() = Languages.family(lang)

    /** Supertonic y Kokoro van aparte: un modelo grande con muchas voces, y acento propio. */
    val generic get() = kind == Kind.SUPERTONIC || kind == Kind.KOKORO

    /** Cómo la ven Android y las apps que leen. No puede repetirse entre idiomas. */
    val systemName get() = if (family == Languages.SPANISH) name else "$name ($lang)"
}

object Voices {
    private const val HF = "https://huggingface.co/"
    private const val OWN = "https://github.com/daviddoc/DOCSpeak/releases/download/voces/"
    private const val K2 = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/"

    private fun own(id: String) = Source.Ready("$OWN$id.onnx", "$OWN$id.tokens.txt")
    private fun csu(repo: String, file: String) =
        Source.Ready("${HF}csukuangfj/$repo/resolve/main/$file", "${HF}csukuangfj/$repo/resolve/main/tokens.txt")
    private fun raw(repo: String, model: String, json: String = "$model.json") =
        Source.RawPiper("$HF$repo/resolve/main/$model", "$HF$repo/resolve/main/$json")

    private val sharvard = csu("vits-piper-es_ES-sharvard-medium", "es_ES-sharvard-medium.onnx")
    private val pocket = pocket("spanish")
    private val kokoro = Source.Archive("${K2}kokoro-int8-multi-lang-v1_0.tar.bz2")
    private val supertonic = Source.Archive("${K2}sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2")

    private fun pocket(language: String) = Source.Archive("${HF}Duf-1/pocket-tts-sherpa-onnx/resolve/main/pocket-$language-int8.tar.bz2")

    private val spanish: List<VoiceInfo> = listOf(
        VoiceInfo("pocket_f", "Pocket mujer", "Mujer · Acento de España", 81, "pocket", Kind.POCKET, pocket, R.raw.pocket_f, reference = R.raw.ref_f),
        VoiceInfo("pocket_m", "Pocket hombre", "Hombre · Acento de España", 81, "pocket", Kind.POCKET, pocket, R.raw.pocket_m, reference = R.raw.ref_m),
        VoiceInfo("pocket_laura", "Pocket Laura", "Mujer · Acento de España", 81, "pocket", Kind.POCKET, pocket, R.raw.pocket_laura, reference = R.raw.ref_laura),
        VoiceInfo("laura", "Laura", "Mujer · Voz real, de HiTZ", 108, "laura", Kind.HITZ, own("laura"), R.raw.laura),
        VoiceInfo("alejandro", "Alejandro", "Hombre · Voz real, de HiTZ", 108, "alejandro", Kind.HITZ, own("alejandro"), R.raw.alejandro),
        VoiceInfo("dii", "Dii", "Mujer · Sintética", 60, "dii", Kind.PIPER,
            raw("OpenVoiceOS/phoonnx_es-ES_dii_espeak", "dii_es-ES.onnx", "dii_es-ES.piper.json"), R.raw.dii),
        VoiceInfo("bruno", "Bruno", "Hombre · Sintética, muy limpia", 60, "bruno", Kind.PIPER,
            raw("Dancenteno/voz-bruno-piper", "es_ES-bruno-ultimo-medium.onnx"), R.raw.bruno),
        VoiceInfo("carlfm", "Carlfm", "Hombre · Voz real, calidad alta", 109, "carlfm", Kind.PIPER,
            raw("friyin/vits-piper-es_ES-carlfm-high", "es_ES-carlfm-high.onnx"), R.raw.carlfm),
        VoiceInfo("sabina", "Sabina", "Mujer · Grave y pausada", 61, "sabina", Kind.PIPER, own("sabina"), R.raw.sabina),
        VoiceInfo("css10", "Coqui", "Hombre · La de siempre", 68, "css10", Kind.COQUI, csu("vits-coqui-es-css10", "model.onnx"), R.raw.css10),
        VoiceInfo("davefx", "Davefx", "Hombre · Clara y ligera", 60, "davefx", Kind.PIPER,
            csu("vits-piper-es_ES-davefx-medium", "es_ES-davefx-medium.onnx"), R.raw.davefx),
        VoiceInfo("sharvard_f", "Sharvard mujer", "Mujer · Neutra", 73, "sharvard", Kind.PIPER, sharvard, R.raw.sharvard_f, sid = 1),
        VoiceInfo("sharvard_m", "Sharvard hombre", "Hombre · Neutra", 73, "sharvard", Kind.PIPER, sharvard, R.raw.sharvard_m, sid = 0),
        VoiceInfo("supertonic", "Supertonic", "Diez voces · Acento latino", 123, "supertonic", Kind.SUPERTONIC, supertonic, R.raw.supertonic, speakers = 10),
        VoiceInfo("kokoro_dora", "Kokoro Dora", "Mujer · Acento latino, lenta", 126, "kokoro", Kind.KOKORO, kokoro, R.raw.kokoro_dora, sid = 28),
        VoiceInfo("kokoro_alex", "Kokoro Alex", "Hombre · Acento latino, lenta", 126, "kokoro", Kind.KOKORO, kokoro, R.raw.kokoro_alex, sid = 29),
    )

    // ---- Otros idiomas

    private fun pocketFile(name: String, detail: String, sample: Int, lang: String, language: String, mb: Int) = VoiceInfo(
        "pocket_${name.lowercase()}", "Pocket $name", detail, mb, "pocket_${Languages.family(lang)}", Kind.POCKET, pocket(language), sample,
        lang = lang, referenceFile = "voices/${name.lowercase()}.wav",
    )

    private val foreign: List<VoiceInfo> = listOf(
        pocketFile("Alba", "Mujer · Muy natural", R.raw.pocket_alba, "en-GB", "english", 84),
        pocketFile("Estelle", "Mujer · Muy natural", R.raw.pocket_estelle, "fr-FR", "french", 82),
        pocketFile("Fabien", "Hombre · Muy natural", R.raw.pocket_fabien, "fr-FR", "french", 82),
        pocketFile("Juergen", "Hombre · Muy natural", R.raw.pocket_juergen, "de-DE", "german", 81),
        VoiceInfo("kokoro_us", "Kokoro", "20 voces · Estados Unidos, lenta", 126, "kokoro", Kind.KOKORO, kokoro, R.raw.kokoro_us, sid = 0, speakers = 20, lang = "en-US"),
        VoiceInfo("kokoro_gb", "Kokoro", "8 voces · Reino Unido, lenta", 126, "kokoro", Kind.KOKORO, kokoro, R.raw.kokoro_gb, sid = 20, speakers = 8, lang = "en-GB"),
    )

    private val supertonicForeign: List<VoiceInfo> = listOf(
        "en" to R.raw.super_en, "ko" to R.raw.super_ko, "ja" to R.raw.super_ja, "ar" to R.raw.super_ar, "bg" to R.raw.super_bg,
        "cs" to R.raw.super_cs, "da" to R.raw.super_da, "de" to R.raw.super_de, "el" to R.raw.super_el, "et" to R.raw.super_et,
        "fi" to R.raw.super_fi, "fr" to R.raw.super_fr, "hi" to R.raw.super_hi, "hr" to R.raw.super_hr, "hu" to R.raw.super_hu,
        "id" to R.raw.super_id, "it" to R.raw.super_it, "lt" to R.raw.super_lt, "lv" to R.raw.super_lv, "nl" to R.raw.super_nl,
        "pl" to R.raw.super_pl, "pt" to R.raw.super_pt, "ro" to R.raw.super_ro, "ru" to R.raw.super_ru, "sk" to R.raw.super_sk,
        "sl" to R.raw.super_sl, "sv" to R.raw.super_sv, "tr" to R.raw.super_tr, "uk" to R.raw.super_uk, "vi" to R.raw.super_vi,
    ).map { (lang, sample) ->
        VoiceInfo("supertonic_$lang", "Supertonic", "Diez voces · Rápida", 123, "supertonic", Kind.SUPERTONIC, supertonic, sample, speakers = 10, lang = lang)
    }

    /** El catálogo oficial de Piper, menos el español. */
    private val piper: List<VoiceInfo> = run {
        val rows = PIPER_VOICES.trim().lines().map { it.split('|') }
        val repeated = rows.groupingBy { it[0] to it[1] }.eachCount()
        rows.map { row ->
            val (lang, name, quality, speakers, mb) = row
            val folder = row[5]
            val file = row[6]
            val level = mapOf("high" to "alta", "medium" to "media", "low" to "baja", "x_low" to "muy baja")[quality]
            val label = name.replace('_', ' ').replaceFirstChar { it.uppercase() }
            VoiceInfo(
                "piper_${lang}_${name}_$quality", if (repeated[lang to name]!! > 1 && quality != "medium") "$label, $level" else label,
                listOfNotNull(Languages.country(lang), "Calidad $level", if (speakers != "1") "$speakers voces" else null).joinToString(" · "),
                mb.toInt(), "piper-$lang-$name-$quality".replace(Regex("[^A-Za-z0-9_-]"), "_"), Kind.PIPER,
                Source.RawPiper("$PIPER_BASE$folder/$file", "$PIPER_BASE$folder/$file.json"),
                speakers = speakers.toInt(), lang = lang, sampleUrl = "$PIPER_BASE$folder/samples/speaker_0.mp3",
            )
        }
    }

    val catalog: List<VoiceInfo> = spanish + foreign + piper + supertonicForeign

    fun root(context: Context) = File(context.getExternalFilesDir(null), "voces")
    fun dir(context: Context, v: VoiceInfo) = File(root(context), v.folder)

    /** El catálogo y, detrás, los modelos que ha añadido el usuario. */
    fun all(context: Context): List<VoiceInfo> = catalog + imported(context)

    private fun imported(context: Context): List<VoiceInfo> =
        root(context).listFiles { f -> f.name.startsWith(IMPORTED) }.orEmpty().sortedBy { it.name }.mapNotNull { dir ->
            try {
                val j = JSONObject(File(dir, INFO).readText())
                val lang = j.optString("lang").ifEmpty { "es-ES" }
                VoiceInfo(
                    dir.name, j.getString("name"), j.getString("detail"), j.getInt("mb"), dir.name,
                    Kind.valueOf(j.getString("kind")), Source.Imported, speakers = j.getInt("speakers"),
                    // En español, la voz de España; en los demás idiomas, la que traiga el paquete.
                    reference = if (j.getString("kind") == Kind.POCKET.name && Languages.family(lang) == Languages.SPANISH) R.raw.ref_f else null,
                    referenceFile = j.optString("ref").ifEmpty { null }, lang = lang,
                )
            } catch (e: Exception) {
                null // importación a medias
            }
        }

    /** Cambia el idioma de un modelo importado. */
    fun setLanguage(context: Context, v: VoiceInfo, lang: String) {
        val file = File(dir(context, v), INFO)
        file.writeText(JSONObject(file.readText()).put("lang", lang).toString())
        Engine.forget(v)
    }

    fun byId(context: Context, id: String?): VoiceInfo? = all(context).firstOrNull { it.id == id }

    fun isInstalled(context: Context, v: VoiceInfo): Boolean {
        val dir = dir(context, v)
        return when (v.source) {
            is Source.Imported -> File(dir, INFO).exists()
            is Source.Archive -> File(dir, DONE).exists()
            else -> File(dir, "model.onnx").exists() && File(dir, "tokens.txt").exists()
        }
    }

    fun installed(context: Context): List<VoiceInfo> {
        // Una sola lectura de la carpeta: el catálogo pasa de doscientas voces.
        val folders = root(context).list().orEmpty().toSet()
        return all(context).filter { it.folder in folders && isInstalled(context, it) }
    }

    /** La voz elegida para ese idioma; si se ha borrado, la primera que haya en él. */
    fun active(context: Context, family: String): VoiceInfo? = active(installed(context), Prefs(context), family)

    fun active(installed: List<VoiceInfo>, prefs: Prefs, family: String): VoiceInfo? {
        val mine = installed.filter { it.family == family }
        val chosen = prefs.activeVoice(family)
        return mine.firstOrNull { it.id == chosen } ?: mine.firstOrNull()
    }

    /** La del idioma que se está viendo en la app o, si no hay, cualquiera. */
    fun current(context: Context): VoiceInfo? {
        val installed = installed(context)
        val prefs = Prefs(context)
        return active(installed, prefs, prefs.language) ?: installed.firstOrNull()?.let { active(installed, prefs, it.family) }
    }

    fun choose(context: Context, v: VoiceInfo) = Prefs(context).run { setActiveVoice(v.family, v.id); language = v.family }

    fun delete(context: Context, v: VoiceInfo) {
        Engine.forget(v)
        dir(context, v).deleteRecursively()
    }

    /** Borra descargas de voces que ya no están en el catálogo (Alba: retirada porque sesea). */
    fun removeRetired(context: Context) {
        val valid = catalog.map { it.folder }.toSet()
        root(context).listFiles()?.forEach { if (it.name !in valid && !it.name.startsWith(IMPORTED)) it.deleteRecursively() }
    }

    const val IMPORTED = "imp-"
    const val INFO = "info.json"
    const val DONE = "completo"
}
