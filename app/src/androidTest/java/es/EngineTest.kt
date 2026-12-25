package es

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.k2fsa.sherpa.onnx.tts.engine.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Descarga voces de verdad y lee a través de Android, igual que lo haría Readest. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class EngineTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun voice(id: String) = Voices.byId(id)!!

    private fun download(id: String) {
        val v = voice(id)
        if (Voices.isInstalled(context, v)) return
        val done = CountDownLatch(1)
        Downloads.start(context, v) { done.countDown() }
        assertTrue("descarga de $id: ${Downloads.active[v.folder]}", done.await(240, TimeUnit.SECONDS))
    }

    @Test fun a_migrates11() {
        download("css10")
        val new = Voices.dir(context, voice("css10"))
        val old = File(context.getExternalFilesDir(null), "spa")
        assertTrue(new.renameTo(old))
        context.openOrCreateDatabase("Languages.db", Context.MODE_PRIVATE, null).use {
            it.execSQL("CREATE TABLE Languages (ID INTEGER PRIMARY KEY, ModelName TEXT, Language TEXT, Country TEXT, SpeakerID INTEGER, Speed FLOAT, ModelType TEXT, Volume FLOAT)")
            it.execSQL("INSERT INTO Languages VALUES (1,'es-css10','spa','',0,1.3,'vits-coqui',1.0)")
        }
        Prefs.migrate(context)
        assertEquals("css10", Voices.active(context)?.id)
        assertEquals(1.3f, Prefs(context).speed(voice("css10")), 0.01f)
        Prefs(context).setSpeed(voice("css10"), 1f)
    }

    @Test fun b_readsThroughAndroid() {
        listOf("laura", "davefx", "sharvard_f").forEach(::download)
        val ready = CountDownLatch(1)
        var status = -1
        val tts = TextToSpeech(context, { status = it; ready.countDown() }, context.packageName)
        assertTrue(ready.await(60, TimeUnit.SECONDS))
        assertEquals(TextToSpeech.SUCCESS, status)
        val names = tts.voices.map { it.name }
        Log.i(TAG, "Voces que ve Android: $names")
        assertTrue("$names", names.containsAll(listOf("DOCSpeak", "Laura", "Coqui", "Davefx", "Sharvard mujer", "Sharvard hombre")))

        val out = File(context.getExternalFilesDir(null), "pruebas").apply { mkdirs() }
        val text = "El CFIE abre el 24/12/2026 a las 10:30 h y cuesta 3,50 €. ¿Vienes?"
        for (name in listOf("DOCSpeak", "Laura", "Davefx", "Sharvard mujer")) {
            assertEquals(TextToSpeech.SUCCESS, tts.setVoice(tts.voices.first { it.name == name }))
            val file = File(out, "$name.wav")
            val end = CountDownLatch(1)
            var ok = false
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { ok = true; end.countDown() }
                @Deprecated("") override fun onError(id: String?) { end.countDown() }
            })
            val t = System.currentTimeMillis()
            assertEquals(TextToSpeech.SUCCESS, tts.synthesizeToFile(text, Bundle(), file, name))
            assertTrue("$name no termina", end.await(180, TimeUnit.SECONDS))
            val seconds = (file.length() - 44) / 2 / 22050.0
            Log.i(TAG, "$name: ok=$ok, $seconds s de audio en ${System.currentTimeMillis() - t} ms")
            assertTrue("$name: ok=$ok, $seconds s", ok && seconds in 4.0..14.0)
        }
        tts.shutdown()
    }

 /** El botón «Escuchar» de la app, que no pasa por el servicio de Android. */
    @Test fun d_playsInsideTheApp() {
        for (rate in listOf(16000, 22050, 44100)) for (min in listOf(1, 3528, 14112, 90001))
            assertEquals(0, Player.bufferBytes(min, rate) % 4)
        val main = InstrumentationRegistry.getInstrumentation()
        val t = System.currentTimeMillis()
        main.runOnMainSync { Player.text(context, "Uno, dos, tres, cuatro y cinco.", voice("davefx")) }
        while (Player.playing != null && System.currentTimeMillis() - t < 60_000) Thread.sleep(50)
        Log.i(TAG, "Escuchar: ${System.currentTimeMillis() - t} ms, error=${Player.error}")
        assertEquals(null, Player.error)
        assertTrue("ha sonado", System.currentTimeMillis() - t > 1200)
    }

    @Test fun c_toneAndSpeed() {
        val v = voice("davefx")
        fun length(): Int { var n = 0; Engine.speak(context, "Uno, dos y tres.", v, 1f, 1f) { n += it.size; true }; return n }
        val normal = length()
        Prefs(context).setTone(v, 0.9f)
        val low = length()
        Prefs(context).setTone(v, 1f)
        Log.i(TAG, "duración normal $normal, grave $low")
        assertEquals("el tono no debe cambiar la velocidad", 1.0, low.toDouble() / normal, 0.15)
        var chunks = 0
        Engine.speak(context, "Una frase. Otra frase. Y otra más.", v, 1f, 1f) { chunks++; false }
        assertEquals("al parar no debe seguir", 1, chunks)
    }
}
