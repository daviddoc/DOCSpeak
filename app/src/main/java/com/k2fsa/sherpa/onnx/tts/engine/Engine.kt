package com.k2fsa.sherpa.onnx.tts.engine

import android.content.Context
import android.util.Log
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.WaveData
import com.k2fsa.sherpa.onnx.WaveReader
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread

const val TAG = "DOCSpeak"

object Engine {
    /** Como mucho dos modelos en memoria. Al soltar uno, su finalizador libera la parte nativa. */
    private val cache = LinkedHashMap<String, OfflineTts>(4, 0.75f, true)
    private val references = HashMap<String, WaveData>()
    private val END = FloatArray(0)

    @Synchronized
    fun load(context: Context, v: VoiceInfo): OfflineTts = cache[v.folder] ?: run {
        open(context, v.kind, Voices.dir(context, v), v.lang).also {
            cache[v.folder] = it
            if (cache.size > 2) cache.remove(cache.keys.first())
        }
    }

    fun open(context: Context, kind: Kind, dir: File, lang: String = "es-ES"): OfflineTts {
        val model = ModelFiles.config(kind, dir, lang) { espeakData(context) }
        model.numThreads = Runtime.getRuntime().availableProcessors().div(2).coerceIn(2, 4)
        return OfflineTts(assetManager = null, config = OfflineTtsConfig(model = model))
    }

    @Synchronized
    fun forget(v: VoiceInfo) {
        cache.remove(v.folder)
        warmed.removeAll { it.startsWith(v.folder + "/") }
        pace.remove(v.folder)
        references.keys.removeAll { it.startsWith(v.folder + "/") }
    }

    private val warmed = Collections.synchronizedSet(HashSet<String>())

    /**
     * Carga la voz. En Pocket, además, le hace leer la grabación que imita: tarda cerca de un segundo
     * y solo se hace una vez, así que conviene quitárselo a la primera frase.
     */
    fun warm(context: Context, v: VoiceInfo) {
        val tts = load(context, v)
        if (v.kind != Kind.POCKET || !warmed.add("${v.folder}/${voiceNumber(context, v)}/${v.id}")) return
        val app = context.applicationContext
        thread(name = "preparar") {
            try {
                tts.generateWithConfigAndCallback("Hola.", pocketConfig(app, v), Once()::onSamples)
            } catch (e: Throwable) {
                Log.w(TAG, "No se ha podido preparar ${v.id}", e)
            }
        }
    }

    /** Para en cuanto llega el primer trozo. */
    private class Once {
        fun onSamples(@Suppress("UNUSED_PARAMETER") samples: FloatArray): Int = 0
    }

    private fun voiceNumber(context: Context, v: VoiceInfo) =
        if (v.speakers > 1) Prefs(context).speaker(v).coerceIn(0, v.speakers - 1) else 0

    /**
     * Lee [text] con la voz [v] y entrega el audio por trozos a [emit], que devuelve false para parar.
     * [rate] y [pitch] son lo que pide la app que lee, y se multiplican por los ajustes de la voz.
     *
     * El audio se genera en otro hilo: mientras suena un trozo ya se está preparando el siguiente.
     */
    fun speak(context: Context, text: String, v: VoiceInfo, rate: Float, pitch: Float, emit: (FloatArray) -> Boolean) {
        val prefs = Prefs(context)
        val clean = prepare(text, v, prefs.normalize)
        if (!SpanishNormalizer.hasSpeech(clean)) return
        val tts = load(context, v)
        val tone = (prefs.tone(v) * pitch).coerceIn(0.5f, 2f)
        val speed = (prefs.speed(v) * rate).coerceIn(0.2f, 5f)
        // El cambio de tono acelera o frena el audio: se compensa al generarlo.
        val genSpeed = speed / tone
        val sid = v.sid + voiceNumber(context, v)

        val queue = LinkedBlockingQueue<FloatArray>()
        val sink = Sink(tone, prefs.volume(v)) { queue.put(it) }
        var failure: Throwable? = null
        val worker = thread(name = "voz") {
            try {
                when (v.kind) {
                    Kind.PIPER, Kind.COQUI ->
                        tts.generateWithCallback(text = clean, sid = sid, speed = genSpeed, callback = sink::onSamples)
                    Kind.KOKORO -> tts.generateWithConfigAndCallback(
                        clean, GenerationConfig(sid = sid, speed = genSpeed, extra = mapOf("lang" to Languages.espeak(v.lang)).filterValues { it.isNotEmpty() }), sink::onSamples,
                    )
                    Kind.SUPERTONIC -> tts.generateWithConfigAndCallback(
                        clean, GenerationConfig(sid = sid, speed = genSpeed, numSteps = 5, extra = mapOf("lang" to v.family)), sink::onSamples,
                    )
                    Kind.POCKET -> pocket(context, tts, clean, v, genSpeed, speed, sink)
                    Kind.HITZ -> hitz(tts, clean, genSpeed, speed, sink)
                }
            } catch (e: Throwable) {
                failure = e
            } finally {
                queue.put(END)
            }
        }
        try {
            // Un móvil justo de fuerza genera más despacio de lo que suena: entonces se espera un poco al
            // principio, lo necesario para no cortarse a media frase.
            var hold = if (v.kind == Kind.POCKET) (headStart(clean, v, speed) * tts.sampleRate()).toInt() else 0
            val waiting = ArrayList<FloatArray>()
            while (true) {
                val x = queue.take()
                if (hold > 0) {
                    if (x !== END) { waiting.add(x); hold -= x.size }
                    if (hold > 0 && x !== END) continue
                    hold = 0
                    if (!waiting.all(emit)) break
                    if (x === END) break
                } else if (x === END || !emit(x)) break
            }
        } finally {
            sink.stopped = true
        }
        worker.join()
        failure?.let { throw it }
    }

    /** El texto tal y como lo necesita cada voz. Las reglas del español solo se aplican a las voces en español. */
    internal fun prepare(text: String, v: VoiceInfo, normalize: Boolean): String {
        val t = when {
            v.family == Languages.SPANISH -> if (normalize) SpanishNormalizer.normalize(text) else text
            v.kind == Kind.POCKET || v.kind == Kind.SUPERTONIC -> Numbers.spell(text, v.lang)
            else -> text
        }
        return if (v.kind == Kind.POCKET) t.replace(QUOTES, "").replace('’', '\'').replace(PAUSES, ", ") else t
    }

    // Lo que Pocket no sabe leer, según quien lo ha preparado para sherpa-onnx.
    private val QUOTES = Regex("[\"“”„«»()\\[\\]]")
    private val PAUSES = Regex("\\s*[;–—]\\s*|\\s*:\\s+")

    /** Segundos de cálculo por segundo de audio, medidos en este móvil para cada modelo. */
    private val pace = ConcurrentHashMap<String, Double>()

    private fun headStart(text: String, v: VoiceInfo, speed: Float): Double {
        val p = (pace[v.folder] ?: return 0.0) * speed * 1.1
        if (p <= 1) return 0.0
        val length = text.split(SENTENCE).maxOf { it.length } / 14.0 / speed
        return (length * (1 - 1 / p)).coerceIn(0.0, 6.0)
    }

    private fun pocketConfig(context: Context, v: VoiceInfo): GenerationConfig {
        val voice = reference(context, v)
        return GenerationConfig(
            referenceAudio = voice.samples, referenceSampleRate = voice.sampleRate, numSteps = 2,
            extra = mapOf("temperature" to "0.3", "seed" to "7", "first_chunk_size" to "3", "chunk_size" to "10"),
        )
    }

    /** Frase a frase, y cada una suena mientras se genera. Pocket no sabe cambiar de velocidad: se estira al vuelo. */
    private fun pocket(context: Context, tts: OfflineTts, text: String, v: VoiceInfo, genSpeed: Float, speed: Float, sink: Sink) {
        val config = pocketConfig(context, v)
        val rate = tts.sampleRate()
        for (part in text.split(SENTENCE)) {
            var s = part.trim().trimEnd(',', ' ')
            if (!SpanishNormalizer.hasSpeech(s)) continue
            s = s.replaceFirstChar { it.uppercase() }
            if (s.last() !in ".?!…。？！") s += "."
            val live = Live(sink, Stream.Trimmer(rate), Stream.Stretcher(genSpeed, rate))
            val from = System.nanoTime()
            tts.generateWithConfigAndCallback(s, config, live::onSamples)
            if (sink.stopped) return
            // Las frases muy cortas engañan: casi todo es tiempo fijo.
            if (live.received > rate) {
                val now = (System.nanoTime() - from) / 1e9 / (live.received.toDouble() / rate)
                pace[v.folder] = pace[v.folder]?.let { it * 0.7 + now * 0.3 } ?: now
            }
            live.end()
            if (!sink.silence(rate, 0.22f / speed)) return
        }
    }

    private class Live(val sink: Sink, val trimmer: Stream.Trimmer, val stretcher: Stream.Stretcher) {
        var received = 0L

        fun onSamples(samples: FloatArray): Int {
            received += samples.size
            return sink.onSamples(stretcher.add(trimmer.add(samples)))
        }

        fun end() {
            sink.onSamples(stretcher.add(trimmer.end()))
            sink.onSamples(stretcher.end())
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
    private fun reference(context: Context, v: VoiceInfo): WaveData {
        val file = v.referenceFile?.let { File(Voices.dir(context, v), it) } ?: ModelFiles.voices(Voices.dir(context, v)).getOrNull(voiceNumber(context, v))
        if (v.reference == null && file != null) return references.getOrPut("${v.folder}/$file") {
            // Los paquetes anidan sus archivos en una carpeta con su propio nombre.
            val real = if (file.exists()) file else ModelFiles.voices(Voices.dir(context, v)).first { it.name == file.name }
            WaveReader.readWave(real.absolutePath)
        }
        val id = v.reference ?: R.raw.ref_f
        return references.getOrPut("$id") {
            val b = ByteBuffer.wrap(context.resources.openRawResource(id).use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            WaveData(FloatArray(b.remaining()) { b.get(it) / 32768f }, 24000)
        }
    }

    /**
     * El puente nativo busca un método con la firma exacta ([F)Integer. Kotlin solo la genera
     * con una referencia a método (sink::onSamples), no con una lambda.
     */
    private class Sink(val tone: Float, val volume: Float, val put: (FloatArray) -> Unit) {
        @Volatile
        var stopped = false

        fun onSamples(samples: FloatArray): Int {
            if (stopped) return 0
            val out = Resampler.shift(samples, tone)
            if (volume != 1f) for (i in out.indices) out[i] *= volume
            // El búfer nativo se reutiliza al volver: lo que se encola tiene que ser una copia.
            if (out.isNotEmpty()) put(if (out === samples) samples.copyOf() else out)
            return if (stopped) 0 else 1
        }

        fun silence(rate: Int, seconds: Float): Boolean {
            if (!stopped) put(FloatArray((rate * seconds).toInt().coerceAtLeast(1)))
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
