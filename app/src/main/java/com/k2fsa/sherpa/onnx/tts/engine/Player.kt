package com.k2fsa.sherpa.onnx.tts.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.concurrent.thread

/** Lo que suena dentro de la app: el texto de prueba o la muestra de una voz. */
object Player {
    const val TEXT = "texto"

    /** [TEXT], el id de la voz cuya muestra suena, o null. */
    var playing by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** Id de la voz cuya muestra no se ha podido oír (sin conexión, casi siempre). */
    var sampleFailed by mutableStateOf<String?>(null)
        private set

    @Volatile
    private var turn = 0
    private var media: MediaPlayer? = null

    fun stop() {
        turn++
        media?.release()
        media = null
        playing = null
    }

    fun sample(context: Context, v: VoiceInfo) {
        stop()
        val mine = turn
        sampleFailed = null
        if (v.sample != null) {
            media = MediaPlayer.create(context.applicationContext, v.sample)?.apply {
                setOnCompletionListener { if (mine == turn) stop() }
                start()
            }
            if (media != null) playing = v.id
            return
        }
        // Las de Piper están en internet: se oyen sin descargar la voz.
        playing = v.id
        val failed = { if (mine == turn) { stop(); sampleFailed = v.id } }
        try {
            media = MediaPlayer().apply {
                setDataSource(v.sampleUrl ?: return failed())
                setOnPreparedListener { if (mine == turn) start() }
                setOnCompletionListener { if (mine == turn) stop() }
                setOnErrorListener { _, _, _ -> failed(); true }
                prepareAsync()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Muestra de ${v.id}", e)
            failed()
        }
    }

    fun text(context: Context, text: String, v: VoiceInfo) {
        stop()
        error = null
        playing = TEXT
        val mine = turn
        val app = context.applicationContext
        thread(name = "prueba") {
            var track: AudioTrack? = null
            try {
                val rate = Engine.load(app, v).sampleRate()
                track = newTrack(rate).also { it.play() }
                Engine.speak(app, text, v, 1f, 1f) { x ->
                    for (i in x.indices) x[i] = x[i].coerceIn(-1f, 1f)
                    var off = 0
                    while (off < x.size && mine == turn) {
                        val n = track.write(x, off, minOf(2048, x.size - off), AudioTrack.WRITE_BLOCKING)
                        if (n <= 0) break
                        off += n
                    }
                    mine == turn
                }
                // Lo último escrito aún está sonando (medio segundo de búfer como mucho).
                track.stop()
                var waited = 0
                while (mine == turn && waited < 700) { Thread.sleep(50); waited += 50 }
            } catch (e: Throwable) {
                Log.e(TAG, "Prueba con ${v.id}", e)
                error = e.message ?: e.javaClass.simpleName
            } finally {
                track?.release()
                Handler(Looper.getMainLooper()).post { if (mine == turn) playing = null }
            }
        }
    }

    /** Medio segundo o el mínimo del móvil. Siempre múltiplo de 4, lo que ocupa una muestra: si no, Android lo rechaza. */
    internal fun bufferBytes(min: Int, rate: Int): Int = (maxOf(min, rate * 2) + 3) / 4 * 4

    private fun newTrack(rate: Int): AudioTrack {
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
            )
            .setAudioFormat(
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
            )
            .setBufferSizeInBytes(bufferBytes(min, rate)).build()
    }
}
