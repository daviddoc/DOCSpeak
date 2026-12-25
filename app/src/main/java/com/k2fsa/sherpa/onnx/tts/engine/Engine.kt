package com.k2fsa.sherpa.onnx.tts.engine

import android.content.Context
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

const val TAG = "DOCSpeak"

object Engine {
    /** Como mucho dos modelos en memoria. Al soltar uno, su finalizador libera la parte nativa. */
    private val cache = LinkedHashMap<String, OfflineTts>(4, 0.75f, true)
    private val references = HashMap<Int, FloatArray>()

    @Synchronized
    fun load(context: Context, v: VoiceInfo): OfflineTts = cache[v.folder] ?: run {
        open(context, v.kind, Voices.dir(context, v)).also {
            cache[v.folder] = it
            if (cache.size > 2) cache.remove(cache.keys.first())
        }
    }

    fun open(context: Context, kind: Kind, dir: File): OfflineTts {
        val model = ModelFiles.config(kind, dir) { espeakData(context) }
        model.numThreads = Runtime.getRuntime().availableProcessors().div(2).coerceIn(2, 4)
        return OfflineTts(assetManager = null, config = OfflineTtsConfig(model = model))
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
        val sid = if (v.speakers > 1) prefs.speaker(v).coerceIn(0, v.speakers - 1) else v.sid
        when (v.kind) {
            Kind.PIPER, Kind.COQUI, Kind.KOKORO ->
                tts.generateWithCallback(text = clean, sid = sid, speed = genSpeed, callback = sink::onSamples)
            Kind.SUPERTONIC -> tts.generateWithConfigAndCallback(
                clean, GenerationConfig(sid = sid, speed = genSpeed, numSteps = 5, extra = mapOf("lang" to "es")), sink::onSamples,
            )
            Kind.POCKET -> pocket(context, tts, clean, v, genSpeed, speed, sink)
            Kind.HITZ -> hitz(tts, clean, genSpeed, speed, sink)
        }
    }

    /** Frase a frase: Pocket no sabe cambiar de velocidad, así que se estira cada una ya terminada. */
    private fun pocket(context: Context, tts: OfflineTts, text: String, v: VoiceInfo, genSpeed: Float, speed: Float, sink: Sink) {
        val config = GenerationConfig(
            referenceAudio = reference(context, v.reference ?: R.raw.ref_f), referenceSampleRate = 24000, numSteps = 2,
            extra = mapOf("temperature" to "0.3", "seed" to "7"),
        )
        for (part in text.split(SENTENCE)) {
            var s = part.trim()
            if (!SpanishNormalizer.hasSpeech(s)) continue
            s = s.replaceFirstChar { it.uppercase() }
            if (s.last() !in ".?!") s += "."
            val audio = tts.generateWithConfig(s, config).samples
            if (sink.onSamples(Resampler.stretch(audio, genSpeed, tts.sampleRate())) == 0) return
            if (!sink.silence(tts.sampleRate(), 0.18f / speed)) return
        }
    }

    private fun hitz(tts: OfflineTts, text: String, genSpeed: Float, speed: Float, sink: Sink) {
        for (clause in text.split(CLAUSE)) {
            val phones = SpanishPhonemizer.encode(clause)
            if (phones.isBlank()) continue
            val end = clause.trimEnd().last()
            val full = end in ".?!"
            tts.generateWithCallback(
                text = "_" + phones + (if (full) "." else "") + "_",
                sid = 0, speed = genSpeed, callback = sink::onSamples,
            )
            if (sink.stopped) return
            if (!sink.silence(tts.sampleRate(), (if (full) 0.22f else if (end in ",;:") 0.06f else 0.2f) / speed)) return
        }
    }

    private val CLAUSE = Regex("(?<=[.,;:?!])\\s+|\\n+")
    private val SENTENCE = Regex("(?<=[.?!])\\s+|\\n+")

    @Synchronized
    private fun reference(context: Context, id: Int): FloatArray = references.getOrPut(id) {
        val b = ByteBuffer.wrap(context.resources.openRawResource(id).use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        FloatArray(b.remaining()) { b.get(it) / 32768f }
    }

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

        fun silence(rate: Int, seconds: Float): Boolean {
            if (!stopped && !emit(FloatArray((rate * seconds).toInt()))) stopped = true
            return !stopped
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
