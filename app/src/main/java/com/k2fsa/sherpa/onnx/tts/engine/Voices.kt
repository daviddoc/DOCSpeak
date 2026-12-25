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
) {
    /** Voz de España del catálogo, y no de otro motor ni importada. */
    val fromSpain get() = source !is Source.Imported && kind in setOf(Kind.PIPER, Kind.COQUI, Kind.HITZ)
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
    private val pocket = Source.Archive("${HF}Duf-1/pocket-tts-sherpa-onnx/resolve/main/pocket-spanish-int8.tar.bz2")
    private val kokoro = Source.Archive("${K2}kokoro-int8-multi-lang-v1_0.tar.bz2")
    private val supertonic = Source.Archive("${K2}sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2")

    val catalog: List<VoiceInfo> = listOf(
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

        VoiceInfo("pocket_f", "Pocket mujer", "Acento de España · Lenta", 81, "pocket", Kind.POCKET, pocket, R.raw.pocket_f, reference = R.raw.ref_f),
        VoiceInfo("pocket_laura", "Pocket Laura", "Acento de España · Lenta", 81, "pocket", Kind.POCKET, pocket, R.raw.pocket_laura, reference = R.raw.ref_laura),
        VoiceInfo("pocket_m", "Pocket hombre", "Acento de España · Lenta", 81, "pocket", Kind.POCKET, pocket, R.raw.pocket_m, reference = R.raw.ref_m),
        VoiceInfo("supertonic", "Supertonic", "Diez voces · Acento latino", 123, "supertonic", Kind.SUPERTONIC, supertonic, R.raw.supertonic, speakers = 10),
        VoiceInfo("kokoro_dora", "Kokoro Dora", "Mujer · Acento latino, lenta", 126, "kokoro", Kind.KOKORO, kokoro, R.raw.kokoro_dora, sid = 28),
        VoiceInfo("kokoro_alex", "Kokoro Alex", "Hombre · Acento latino, lenta", 126, "kokoro", Kind.KOKORO, kokoro, R.raw.kokoro_alex, sid = 29),
    )

    fun root(context: Context) = File(context.getExternalFilesDir(null), "voces")
    fun dir(context: Context, v: VoiceInfo) = File(root(context), v.folder)

    /** El catálogo y, detrás, los modelos que ha añadido el usuario. */
    fun all(context: Context): List<VoiceInfo> = catalog + imported(context)

    private fun imported(context: Context): List<VoiceInfo> =
        root(context).listFiles { f -> f.name.startsWith(IMPORTED) }.orEmpty().sortedBy { it.name }.mapNotNull { dir ->
            try {
                val j = JSONObject(File(dir, INFO).readText())
                VoiceInfo(
                    dir.name, j.getString("name"), j.getString("detail"), j.getInt("mb"), dir.name,
                    Kind.valueOf(j.getString("kind")), Source.Imported, speakers = j.getInt("speakers"),
                    reference = if (j.getString("kind") == Kind.POCKET.name) R.raw.ref_f else null,
                )
            } catch (e: Exception) {
                null // importación a medias
            }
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

    fun installed(context: Context) = all(context).filter { isInstalled(context, it) }

    /** La voz elegida; si se ha borrado, la primera que haya. */
    fun active(context: Context): VoiceInfo? {
        val installed = installed(context)
        val chosen = Prefs(context).activeVoice
        return installed.firstOrNull { it.id == chosen } ?: installed.firstOrNull()
    }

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
