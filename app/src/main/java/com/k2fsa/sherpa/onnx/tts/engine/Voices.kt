package com.k2fsa.sherpa.onnx.tts.engine

import android.content.Context
import java.io.File

/** Cómo hay que darle el texto a cada familia de voces. */
enum class Kind { PIPER, COQUI, HITZ }

/**
 * Una voz del catálogo. Dos voces pueden compartir [folder] (Sharvard mujer y hombre son
 * el mismo archivo con distinto [sid]): se descargan y se borran juntas.
 */
data class VoiceInfo(
    val id: String,
    val name: String,
    val gender: String,
    val style: String,
    val megabytes: Int,
    val folder: String,
    val kind: Kind,
    val modelUrl: String,
    val tokensUrl: String,
    val sample: Int,
    val sid: Int = 0,
)

object Voices {
    private const val K2 = "https://huggingface.co/csukuangfj/"
    private const val OWN = "https://github.com/daviddoc/DOCSpeak/releases/download/voces/"

    private fun own(id: String) = "$OWN$id.onnx" to "$OWN$id.tokens.txt"
    private fun k2(repo: String, file: String) =
        "$K2$repo/resolve/main/$file" to "$K2$repo/resolve/main/tokens.txt"

    private fun voice(
        id: String, name: String, gender: String, style: String, mb: Int, kind: Kind,
        urls: Pair<String, String>, sample: Int, folder: String = id, sid: Int = 0,
    ) = VoiceInfo(id, name, gender, style, mb, folder, kind, urls.first, urls.second, sample, sid)

    val all: List<VoiceInfo> = listOf(
        voice("laura", "Laura", "Mujer", "Voz real, de HiTZ", 108, Kind.HITZ, own("laura"), R.raw.laura),
        voice("alejandro", "Alejandro", "Hombre", "Voz real, de HiTZ", 108, Kind.HITZ, own("alejandro"), R.raw.alejandro),
        voice("sabina", "Sabina", "Mujer", "Grave y pausada", 61, Kind.PIPER, own("sabina"), R.raw.sabina),
        voice("css10", "Coqui", "Hombre", "La de siempre", 68, Kind.COQUI, k2("vits-coqui-es-css10", "model.onnx"), R.raw.css10),
        voice("davefx", "Davefx", "Hombre", "Clara y ligera", 60, Kind.PIPER,
            k2("vits-piper-es_ES-davefx-medium", "es_ES-davefx-medium.onnx"), R.raw.davefx),
        voice("sharvard_f", "Sharvard mujer", "Mujer", "Neutra", 73, Kind.PIPER,
            k2("vits-piper-es_ES-sharvard-medium", "es_ES-sharvard-medium.onnx"), R.raw.sharvard_f, "sharvard", 1),
        voice("sharvard_m", "Sharvard hombre", "Hombre", "Neutra", 73, Kind.PIPER,
            k2("vits-piper-es_ES-sharvard-medium", "es_ES-sharvard-medium.onnx"), R.raw.sharvard_m, "sharvard", 0),
    )

    fun byId(id: String?): VoiceInfo? = all.firstOrNull { it.id == id }

    fun dir(context: Context, v: VoiceInfo) = File(context.getExternalFilesDir(null), "voces/${v.folder}")
    fun model(context: Context, v: VoiceInfo) = File(dir(context, v), "model.onnx")
    fun tokens(context: Context, v: VoiceInfo) = File(dir(context, v), "tokens.txt")

    fun isInstalled(context: Context, v: VoiceInfo) = model(context, v).exists() && tokens(context, v).exists()
    fun installed(context: Context) = all.filter { isInstalled(context, it) }

    /** La voz elegida; si se ha borrado, la primera que haya. */
    fun active(context: Context): VoiceInfo? {
        val chosen = byId(Prefs(context).activeVoice)
        if (chosen != null && isInstalled(context, chosen)) return chosen
        return installed(context).firstOrNull()
    }

    /** Borra las voces descargadas que ya no están en el catálogo (Alba: salió de la 1.2 porque sesea). */
    fun removeRetired(context: Context) {
        val valid = all.map { it.folder }.toSet()
        File(context.getExternalFilesDir(null), "voces").listFiles()?.forEach { if (it.name !in valid) it.deleteRecursively() }
    }

    fun delete(context: Context, v: VoiceInfo) {
        Engine.forget(v)
        dir(context, v).deleteRecursively()
    }
}
