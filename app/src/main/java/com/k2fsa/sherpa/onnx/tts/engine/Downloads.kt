package com.k2fsa.sherpa.onnx.tts.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import org.json.JSONObject
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

data class Progress(val done: Long, val total: Long, val error: String? = null) {
    val failed get() = error != null
}

/** Descargas e importaciones. Viven fuera de la pantalla: siguen si se gira el móvil o se cambia de app. */
object Downloads {
    /** Por carpeta: las voces que comparten modelo comparten descarga. */
    val active = mutableStateMapOf<String, Progress>()
    const val IMPORT = "importar"
    private val cancelled = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    fun start(context: Context, v: VoiceInfo, onDone: () -> Unit) {
        val app = context.applicationContext
        run(v.folder, v.megabytes * 1_048_576L, Voices.dir(app, v), onDone) { dir ->
            fun progress(d: Long, t: Long) { active[v.folder] = Progress(d, t) }
            when (val s = v.source) {
                is Source.Ready -> {
                    fetch(s.tokens, File(dir, "tokens.txt"), v.folder) { _, _ -> }
                    fetch(s.model, File(dir, "model.onnx"), v.folder, ::progress)
                }
                is Source.RawPiper -> {
                    fetch(s.json, File(dir, "voz.onnx.json"), v.folder) { _, _ -> }
                    // «model.onnx» aparece al final, ya preparado: es la señal de que está instalada.
                    val part = File(dir, "parte.onnx")
                    fetch(s.model, part, v.folder, ::progress)
                    ModelFiles.preparePiper(dir)
                    if (!part.renameTo(File(dir, "model.onnx"))) throw IOException("No se ha podido guardar")
                }
                is Source.Archive -> {
                    open(s.url) { input, total ->
                        ModelFiles.extract(Counted(input) { progress(it, total) }, s.url, dir) { v.folder in cancelled }
                    }
                    if (ModelFiles.detect(dir) != v.kind) throw IOException("El paquete está incompleto")
                    File(dir, Voices.DONE).writeText("")
                }
                Source.Imported -> Unit
            }
        }
    }

    /** Añade un modelo del móvil: un paquete (.tar.bz2, .zip…) o los archivos sueltos de una voz de Piper. */
    fun import(context: Context, uris: List<Uri>, onDone: (id: String, languageKnown: Boolean) -> Unit) {
        val app = context.applicationContext
        val names = uris.map { name(app, it) }
        val id = Voices.IMPORTED + System.currentTimeMillis()
        val dir = File(Voices.root(app), id)
        var lang: String? = null
        run(IMPORT, 0, dir, { onDone(id, lang != null) }) {
            var read = 0L
            uris.forEachIndexed { i, uri ->
                val input = app.contentResolver.openInputStream(uri) ?: throw IOException("No se puede abrir ${names[i]}")
                val before = read
                input.use {
                    val counted = Counted(it) { n -> read = before + n; active[IMPORT] = Progress(read, 0) }
                    if (ModelFiles.isArchive(names[i])) ModelFiles.extract(counted, names[i], dir) { IMPORT in cancelled }
                    else File(dir, File(names[i]).name).outputStream().use { out -> counted.copyTo(out, 64 * 1024) }
                }
            }
            val kind = ModelFiles.detect(dir)
                ?: throw IOException("No lo reconozco. Vale un paquete de sherpa-onnx o, para Piper, el .onnx y su .onnx.json a la vez.")
            if (kind == Kind.PIPER) ModelFiles.preparePiper(dir)
            val copies = if (kind == Kind.POCKET) ModelFiles.voices(dir).size else 0
            val speakers = maxOf(ModelCheck.speakers(app, kind, dir), copies)
            val main = names.firstOrNull { ModelFiles.isArchive(it) } ?: names.first { it.endsWith(".onnx") }
            val label = pretty(main)
            // Kokoro y Supertonic hablan muchos idiomas: siempre se pregunta cuál.
            if (kind != Kind.KOKORO && kind != Kind.SUPERTONIC) lang = ModelFiles.language(dir, main)
            val engine = mapOf(Kind.PIPER to "Piper", Kind.COQUI to "Coqui", Kind.KOKORO to "Kokoro", Kind.SUPERTONIC to "Supertonic", Kind.POCKET to "Pocket")[kind]
            val taken = Voices.all(app).map { it.name }.toSet()
            val unique = generateSequence(1) { it + 1 }.map { if (it == 1) label else "$label $it" }.first { it !in taken && it != TtsService.DEFAULT }
            File(dir, Voices.INFO).writeText(
                JSONObject().put("name", unique).put("lang", lang ?: "es-ES").put("kind", kind.name).put("speakers", speakers)
                    .put("detail", if (speakers > 1) "$engine importado · $speakers voces" else "$engine importado")
                    .put("mb", (dir.walk().filter { it.isFile }.sumOf { it.length() } / 1_048_576).toInt()).toString()
            )
        }
    }

    internal fun pretty(file: String): String = file.substringBefore(".onnx").substringBefore(".tar").removeSuffix(".zip")
        .replace(Regex("^(sherpa-onnx-|vits-piper-|vits-)"), "").replace(Regex("^[a-z]{2}_[A-Z]{2}-"), "")
        .replace(Regex("-(medium|high|low|x_low|int8)$"), "").replace(Regex("[-_]+"), " ").trim().take(28)
        .ifEmpty { "Modelo" }.replaceFirstChar { it.uppercase() }

    private fun name(context: Context, uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "modelo"

    private fun run(key: String, total: Long, dir: File, onDone: () -> Unit, job: (File) -> Unit) {
        if (active[key]?.failed == false) return
        cancelled.remove(key)
        active[key] = Progress(0, total)
        thread(name = "descarga-$key") {
            try {
                dir.mkdirs()
                job(dir)
                active.remove(key)
                onDone()
            } catch (e: Throwable) {
                Log.w(TAG, "Descarga de $key", e)
                dir.deleteRecursively()
                if (key in cancelled) active.remove(key) else active[key] = Progress(0, 1, e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun cancel(key: String) {
        cancelled.add(key)
        if (active[key]?.failed == true) active.remove(key)
    }

    /** Si falla la conexión, lo intenta tres veces antes de rendirse. */
    private fun connect(url: String): HttpURLConnection {
        for (attempt in 1..3) {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            try {
                val code = c.responseCode
                if (code == 200) return c
                c.disconnect()
                if (code < 500) throw NotFound("El servidor responde $code")
            } catch (e: NotFound) {
                throw e
            } catch (e: IOException) {
                c.disconnect()
                Log.w(TAG, "Intento $attempt: $url", e)
            }
            if (attempt < 3) Thread.sleep(2500)
        }
        throw IOException("No hay conexión con el servidor")
    }

    private class NotFound(message: String) : IOException(message)

    private fun open(url: String, use: (InputStream, Long) -> Unit) {
        val c = connect(url)
        try {
            c.inputStream.use { use(it, c.contentLengthLong) }
        } finally {
            c.disconnect()
        }
    }

    private fun fetch(url: String, to: File, key: String, onProgress: (Long, Long) -> Unit) = open(url) { input, total ->
        val tmp = File(to.path + ".tmp")
        var done = 0L
        val counted = Counted(input) { done = it; onProgress(it, total) }
        tmp.outputStream().use { out ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                if (key in cancelled) throw IOException("Cancelada")
                val n = counted.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
            }
        }
        if (total > 0 && tmp.length() != total) throw IOException("La descarga se ha cortado")
        if (!tmp.renameTo(to)) throw IOException("No se ha podido guardar")
    }

    /** Avisa de lo leído cada medio mega. */
    private class Counted(input: InputStream, val report: (Long) -> Unit) : FilterInputStream(input) {
        private var count = 0L
        private var shown = 0L

        private fun add(n: Int): Int {
            if (n > 0) count += n
            if (count - shown > 512 * 1024) { shown = count; report(count) }
            return n
        }

        override fun read(): Int = super.read().also { if (it >= 0) add(1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = add(`in`.read(b, off, len))
    }
}
