package com.k2fsa.sherpa.onnx.tts.engine

import android.content.Context
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File

const val TAG = "DOCSpeak"

object Engine {
    /** Como mucho dos modelos en memoria. Al soltar uno, su finalizador libera la parte nativa. */
    private val cache = LinkedHashMap<String, OfflineTts>(4, 0.75f, true)

    @Synchronized
    fun load(context: Context, v: VoiceInfo): OfflineTts = cache[v.folder] ?: run {
        val config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = Voices.model(context, v).absolutePath,
                    tokens = Voices.tokens(context, v).absolutePath,
                    dataDir = if (v.kind == Kind.PIPER) espeakData(context).absolutePath else "",
                ),
                numThreads = Runtime.getRuntime().availableProcessors().div(2).coerceIn(2, 4),
                debug = false,
                provider = "cpu",
            )
        )
        OfflineTts(assetManager = null, config = config).also {
            cache[v.folder] = it
            if (cache.size > 2) cache.remove(cache.keys.first())
        }
    }

    @Synchronized
    fun forget(v: VoiceInfo) {
        cache.remove(v.folder)
    }

    /**
     * Lee [text] con la voz [v] y entrega el audio por trozos a [emit], que devuelve false para parar.
     * [rate] y [pitch] son lo que pide la app que lee, y se multiplican por los ajustes de la voz.
     */
    fun speak(context: Context, text: String, v: VoiceInfo, rate: Float, pitch: Float, emit: (FloatArray) -> Boolean) {
        val prefs = Prefs(context)
        val clean = if (prefs.normalize) SpanishNormalizer.normalize(text) else text
        if (!SpanishNormalizer.hasSpeech(clean)) return
        val tts = load(context, v)
        val tone = (prefs.tone(v) * pitch).coerceIn(0.5f, 2f)
        val speed = (prefs.speed(v) * rate).coerceIn(0.2f, 5f)
        val sink = Sink(tone, prefs.volume(v), emit)
        // El cambio de tono acelera o frena el audio: se compensa al generarlo.
        val genSpeed = speed / tone
        if (v.kind != Kind.HITZ) {
            tts.generateWithCallback(text = clean, sid = v.sid, speed = genSpeed, callback = sink::onSamples)
            return
        }
        for (clause in clean.split(CLAUSE)) {
            val phones = SpanishPhonemizer.encode(clause)
            if (phones.isBlank()) continue
            val end = clause.trimEnd().last()
            val full = end in ".?!"
            tts.generateWithCallback(
                text = "_" + phones + (if (full) "." else "") + "_",
                sid = 0, speed = genSpeed, callback = sink::onSamples,
            )
            if (sink.stopped) return
            val pause = (if (full) 0.22f else if (end in ",;:") 0.06f else 0.2f) / speed
            if (!emit(FloatArray((tts.sampleRate() * pause).toInt()))) return
        }
    }

    private val CLAUSE = Regex("(?<=[.,;:?!])\\s+|\\n+")

    /**
     * El puente nativo busca un método con la firma exacta ([F)Integer. Kotlin solo la genera
     * con una referencia a método (sink::onSamples), no con una lambda.
     */
    private class Sink(val tone: Float, val volume: Float, val emit: (FloatArray) -> Boolean) {
        @Volatile
        var stopped = false

        fun onSamples(samples: FloatArray): Int {
            if (stopped) return 0
            val out = Resampler.shift(samples, tone)
            if (volume != 1f) for (i in out.indices) out[i] *= volume
            if (!emit(out)) stopped = true
            return if (stopped) 0 else 1
        }
    }

    @Synchronized
    private fun espeakData(context: Context): File {
        val root = context.getExternalFilesDir(null)!!
        val dir = File(root, "espeak-ng-data")
        if (File(dir, "phontab").exists() && File(dir, "es_dict").exists()) return dir
        val tmp = File(root, "espeak.tmp").apply { deleteRecursively() }
        copyAssets(context, "espeak-ng-data", tmp)
        dir.deleteRecursively()
        check(tmp.renameTo(dir)) { "No se han podido preparar los datos de eSpeak" }
        return dir
    }

    private fun copyAssets(context: Context, path: String, to: File) {
        val children = context.assets.list(path).orEmpty()
        if (children.isEmpty()) {
            to.parentFile?.mkdirs()
            context.assets.open(path).use { i -> to.outputStream().use { i.copyTo(it) } }
        } else children.forEach { copyAssets(context, "$path/$it", File(to, it)) }
    }
}
