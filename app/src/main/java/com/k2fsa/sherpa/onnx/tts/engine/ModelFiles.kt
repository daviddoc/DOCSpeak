package com.k2fsa.sherpa.onnx.tts.engine

import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsPocketModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import org.apache.commons.compress.archivers.ArchiveEntry
import org.apache.commons.compress.archivers.ArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.zip.ZipArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream

/** Reconoce, prepara y descomprime los modelos según los archivos que traen. */
object ModelFiles {
    private val SKIP = setOf("espeak-ng-data", "dict") // eSpeak ya viene en la app

    private fun files(dir: File) = dir.walkTopDown().onEnter { it.name !in SKIP }.filter { it.isFile }.toList()

    /** El archivo cuyo nombre empieza así; si hay varias versiones, la int8, que es más rápida. */
    private fun List<File>.start(prefix: String): String {
        val found = filter { it.name.startsWith(prefix) && it.extension in setOf("onnx", "json", "bin", "txt") }
        return (found.firstOrNull { ".int8." in it.name } ?: found.firstOrNull())?.absolutePath.orEmpty()
    }

    fun detect(dir: File): Kind? {
        val f = files(dir)
        val names = f.map { it.name }
        val onnx = names.any { it.endsWith(".onnx") }
        return when {
            names.any { it.startsWith("duration_predictor") } && "voice.bin" in names -> Kind.SUPERTONIC
            names.any { it.startsWith("lm_main") } && names.any { it.startsWith("lm_flow") } && "vocab.json" in names -> Kind.POCKET
            onnx && "voices.bin" in names && "tokens.txt" in names -> Kind.KOKORO
            onnx && names.any { it.endsWith(".onnx.json") || it.endsWith(".piper.json") } -> Kind.PIPER
            onnx && "tokens.txt" in names -> if (File(dir, NO_ESPEAK).exists()) Kind.COQUI else Kind.PIPER
            else -> null
        }
    }

    const val NO_ESPEAK = "sin-espeak"

    fun config(kind: Kind, dir: File, lang: String, espeak: () -> File): OfflineTtsModelConfig {
        val f = files(dir)
        val c = OfflineTtsModelConfig()
        when (kind) {
            Kind.PIPER, Kind.COQUI, Kind.HITZ -> c.vits = OfflineTtsVitsModelConfig(
                model = f.filter { it.extension == "onnx" }.maxByOrNull { it.length() }?.absolutePath.orEmpty(),
                tokens = f.start("tokens.txt"),
                dataDir = if (kind == Kind.PIPER) espeak().absolutePath else "",
            )
            Kind.KOKORO -> c.kokoro = OfflineTtsKokoroModelConfig(
                model = f.start("model"), voices = f.start("voices.bin"), tokens = f.start("tokens.txt"),
                dataDir = espeak().absolutePath, lang = Languages.espeak(lang),
                lexicon = f.filter { it.name.startsWith("lexicon-") }.joinToString(",") { it.absolutePath },
            )
            Kind.SUPERTONIC -> c.supertonic = OfflineTtsSupertonicModelConfig(
                durationPredictor = f.start("duration_predictor"), textEncoder = f.start("text_encoder"),
                vectorEstimator = f.start("vector_estimator"), vocoder = f.start("vocoder"),
                ttsJson = f.start("tts.json"), unicodeIndexer = f.start("unicode_indexer"), voiceStyle = f.start("voice.bin"),
            )
            Kind.POCKET -> c.pocket = OfflineTtsPocketModelConfig(
                lmFlow = f.start("lm_flow"), lmMain = f.start("lm_main"), encoder = f.start("encoder"),
                decoder = f.start("decoder"), textConditioner = f.start("text_conditioner"),
                vocabJson = f.start("vocab.json"), tokenScoresJson = f.start("token_scores.json"),
            )
        }
        return c
    }

    /** Las grabaciones que trae un paquete de Pocket para imitar su voz. */
    fun voices(dir: File): List<File> = files(dir).filter { it.extension.lowercase() == "wav" }.sortedBy { it.name }

    /** El idioma del modelo, si lo dice él mismo o su nombre. */
    fun language(dir: File, name: String): String? {
        val f = files(dir)
        try {
            f.firstOrNull { it.name.endsWith(".onnx.json") || it.name.endsWith(".piper.json") || it.name == "pocket.json" }?.let { file ->
                val j = JSONObject(file.readText())
                j.optJSONObject("language")?.optString("code")?.takeIf { it.isNotEmpty() }?.let { return it.replace('_', '-') }
                j.optString("language").takeIf { it.isNotEmpty() && '{' !in it }?.let { l ->
                    Languages.ENGLISH_NAMES[l.lowercase()]?.let { return it }
                }
                Languages.fromFileName(name)?.let { return it }
                j.optJSONObject("espeak")?.optString("voice")?.takeIf { it.isNotEmpty() }?.let { voice ->
                    return Languages.fromAndroid(voice.substringBefore('-').let { if (it == "cmn") "zh" else it })
                }
            }
        } catch (e: org.json.JSONException) {
            // sin datos: queda el nombre
        }
        return Languages.fromFileName(name)
    }

    // ---------------------------------------------------------------- Piper original

    /** Escribe tokens.txt y añade al .onnx los metadatos que espera sherpa-onnx. */
    fun preparePiper(dir: File) {
        val f = files(dir)
        if (f.any { it.name == "tokens.txt" }) return
        val onnx = f.first { it.extension == "onnx" }
        val j = JSONObject(f.first { it.name.endsWith(".json") }.readText())
        val letters = j.optString("phoneme_type").ifEmpty { "espeak" }
        if (letters != "espeak") throw IOException("Esta voz de Piper usa una pronunciación propia («$letters») que el motor no sabe leer.")
        val rate = j.getJSONObject("audio").getInt("sample_rate")
        val speakers = j.optInt("num_speakers", 1).coerceAtLeast(1)
        val voice = j.optJSONObject("espeak")?.optString("voice").orEmpty().ifEmpty { "es" }
        // Aunque ya traiga alguno (a Dii le falta «language»): si un dato se repite, vale el último.
        appendMetadata(
            onnx, listOf("model_type" to "vits", "comment" to "piper", "language" to voice, "voice" to voice,
                "has_espeak" to "1", "n_speakers" to "$speakers", "sample_rate" to "$rate")
        )
        val ids = j.getJSONObject("phoneme_id_map")
        val tokens = buildString {
            for (k in ids.keys()) {
                if (k.codePointCount(0, k.length) != 1) continue // sherpa-onnx solo admite símbolos de un carácter
                val id = ids.get(k)
                append(k).append(' ').append(if (id is org.json.JSONArray) id.getInt(0) else id).append('\n')
            }
        }
        File(onnx.parentFile, "tokens.txt").writeText(tokens)
    }

    /** En protobuf un campo repetido (metadata_props, el 14) puede añadirse al final sin tocar el resto. */
    internal fun appendMetadata(onnx: File, meta: List<Pair<String, String>>) {
        val all = ByteArrayOutputStream()
        fun varint(out: ByteArrayOutputStream, n: Int) {
            var v = n
            while (v > 0x7F) { out.write(v and 0x7F or 0x80); v = v ushr 7 }
            out.write(v)
        }
        fun field(out: ByteArrayOutputStream, number: Int, data: ByteArray) {
            varint(out, number shl 3 or 2); varint(out, data.size); out.write(data)
        }
        for ((k, v) in meta) {
            val entry = ByteArrayOutputStream()
            field(entry, 1, k.toByteArray()); field(entry, 2, v.toByteArray())
            field(all, 14, entry.toByteArray())
        }
        FileOutputStream(onnx, true).use { all.writeTo(it) }
    }

    // ---------------------------------------------------------------- Paquetes

    fun isArchive(name: String) = listOf(".tar.bz2", ".tbz2", ".tar.gz", ".tgz", ".tar", ".zip").any { name.lowercase().endsWith(it) }

    /** Descomprime sin guardar antes el paquete. Todo queda en [dir], sin salirse de ella. */
    fun extract(source: InputStream, name: String, dir: File, cancelled: () -> Boolean) {
        val input = source.buffered(256 * 1024) // bzip2 lee byte a byte: sin búfer tarda minutos
        val n = name.lowercase()
        val archive: ArchiveInputStream<out ArchiveEntry> = when {
            n.endsWith(".zip") -> ZipArchiveInputStream(input)
            n.endsWith("bz2") -> TarArchiveInputStream(BZip2CompressorInputStream(input, true))
            n.endsWith("gz") -> TarArchiveInputStream(GzipCompressorInputStream(input, true))
            else -> TarArchiveInputStream(input)
        }
        val base = dir.canonicalPath + File.separator
        var espeak = false
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val e = archive.nextEntry ?: break
            if (e.name.split('/').any { it in SKIP }) { espeak = espeak || "espeak-ng-data" in e.name; continue }
            if (e.isDirectory) continue
            val out = File(dir, e.name)
            if (!out.canonicalPath.startsWith(base)) throw IOException("Ruta no válida en el paquete")
            out.parentFile?.mkdirs()
            out.outputStream().use {
                while (true) {
                    if (cancelled()) throw IOException("Cancelada")
                    val r = archive.read(buffer)
                    if (r < 0) break
                    it.write(buffer, 0, r)
                }
            }
        }
        if (!espeak) File(dir, NO_ESPEAK).writeText("")
    }
}
