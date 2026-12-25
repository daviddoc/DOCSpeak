package com.k2fsa.sherpa.onnx.tts.engine

import android.content.Context
import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

data class Progress(val done: Long, val total: Long, val failed: Boolean = false)

/** Descargas de voces. Viven fuera de la pantalla: siguen si se gira el móvil o se cambia de app. */
object Downloads {
    /** Por carpeta: Sharvard mujer y hombre comparten descarga. */
    val active = mutableStateMapOf<String, Progress>()
    private val cancelled = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    fun start(context: Context, v: VoiceInfo, onDone: () -> Unit) {
        val app = context.applicationContext
        if (active[v.folder]?.failed == false) return
        cancelled.remove(v.folder)
        active[v.folder] = Progress(0, v.megabytes * 1_048_576L)
        thread(name = "descarga-${v.folder}") {
            val dir = Voices.dir(app, v).apply { mkdirs() }
            try {
                fetch(v.tokensUrl, File(dir, "tokens.txt"), v) { _, _ -> }
                fetch(v.modelUrl, File(dir, "model.onnx"), v) { d, t -> active[v.folder] = Progress(d, t) }
                active.remove(v.folder)
                onDone()
            } catch (e: Exception) {
                Log.w(TAG, "Descarga de ${v.folder}", e)
                dir.deleteRecursively()
                if (v.folder in cancelled) active.remove(v.folder) else active[v.folder] = Progress(0, 1, failed = true)
            }
        }
    }

    fun cancel(v: VoiceInfo) {
        cancelled.add(v.folder)
        if (active[v.folder]?.failed == true) active.remove(v.folder)
    }

    private fun fetch(url: String, to: File, v: VoiceInfo, onProgress: (Long, Long) -> Unit) {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}: $url")
            val total = c.contentLengthLong
            val tmp = File(to.path + ".tmp")
            var done = 0L
            var shown = 0L
            c.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (v.folder in cancelled) throw IOException("Cancelada")
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        if (done - shown > 512 * 1024) {
                            shown = done
                            onProgress(done, total)
                        }
                    }
                }
            }
            if (total > 0 && done != total) throw IOException("Incompleta: $done de $total")
            if (!tmp.renameTo(to)) throw IOException("No se ha podido guardar ${to.name}")
        } finally {
            c.disconnect()
        }
    }
}
