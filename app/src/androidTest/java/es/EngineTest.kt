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
    private fun voice(id: String) = Voices.byId(context, id)!!

    private fun download(id: String) {
        val v = voice(id)
        if (Voices.isInstalled(context, v)) return
        val done = CountDownLatch(1)
        Downloads.start(context, v) { done.countDown() }
        assertTrue("descarga de $id: ${Downloads.active[v.folder]}", done.await(300, TimeUnit.SECONDS))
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
        assertEquals("css10", Voices.active(context, "es")?.id)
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

    @Test fun e_otherEngines() {
        listOf("dii", "pocket_f", "supertonic", "kokoro_dora").forEach { id ->
            download(id)
            val v = voice(id)
            fun seconds(speed: Float): Double {
                Prefs(context).setSpeed(v, speed)
                var n = 0
                Engine.speak(context, "Son las diez y media de la mañana y todavía no ha llegado nadie a la plaza.", v, 1f, 1f) { n += it.size; true }
                return n.toDouble() / Engine.load(context, v).sampleRate()
            }
            val t = System.currentTimeMillis()
            val normal = seconds(1f)
            val ms = System.currentTimeMillis() - t
            val fast = seconds(1.6f)
            Prefs(context).setSpeed(v, 1f)
            Log.i(TAG, "$id: $normal s en $ms ms; a 1,6x $fast s")
            assertTrue("$id $normal", normal in 2.5..9.0)
            assertTrue("$id no acelera: $normal -> $fast", fast < normal * 0.82)
        }
    }

    @Test fun f_importsModels() {
        val dir = File(context.getExternalFilesDir(null), "imp").apply { mkdirs() }
        fun get(url: String, name: String) = File(dir, name).also { f -> java.net.URL(url).openStream().use { i -> f.outputStream().use { i.copyTo(it) } } }
        val hf = "https://huggingface.co/Dancenteno/voz-mateo-piper/resolve/main/es_ES-mateo-mejor_mos-medium.onnx"
        val pack = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-es_ES-carlfm-x_low.tar.bz2"
        val cases = listOf(
            listOf(get(hf, "es_ES-mateo-mejor_mos-medium.onnx"), get("$hf.json", "es_ES-mateo-mejor_mos-medium.onnx.json")),
            listOf(get(pack, "vits-piper-es_ES-carlfm-x_low.tar.bz2")),
        )
        for (files in cases) {
            val done = CountDownLatch(1)
            var id = ""
            Downloads.import(context, files.map { android.net.Uri.fromFile(it) }) { i, known -> id = i; assertTrue(known); done.countDown() }
            assertTrue("importar ${files[0].name}: ${Downloads.active[Downloads.IMPORT]}", done.await(90, TimeUnit.SECONDS))
            val v = voice(id)
            assertEquals("es", v.family)
            var n = 0
            Engine.speak(context, "Hola, esto es una prueba.", v, 1f, 1f) { n += it.size; true }
            Log.i(TAG, "importada ${v.name} (${v.detail}, ${v.megabytes} MB): $n muestras")
            assertTrue(n > 15000)
            Voices.delete(context, v)
        }
        // Un modelo sin metadatos cierra el proceso que lo carga: debe caer el de comprobación, no la app.
        val bare = File(dir, "malo.onnx")
        File(dir, "es_ES-mateo-mejor_mos-medium.onnx").renameTo(bare)
        val tokens = File(dir, "tokens.txt").apply { writeText("_ 0\na 1\n") }
        Downloads.import(context, listOf(bare, tokens).map { android.net.Uri.fromFile(it) }) { _, _ -> }
        val t0 = System.currentTimeMillis()
        while (Downloads.active[Downloads.IMPORT]?.failed != true && System.currentTimeMillis() - t0 < 60_000) Thread.sleep(50)
        assertEquals("El modelo está incompleto o no es compatible", Downloads.active[Downloads.IMPORT]?.error)
        // Algo que no es un modelo se rechaza con un motivo y no deja restos.
        val junk = File(dir, "nota.txt").apply { writeText("hola") }
        Downloads.import(context, listOf(android.net.Uri.fromFile(junk))) { _, _ -> }
        val t = System.currentTimeMillis()
        while (Downloads.active[Downloads.IMPORT]?.failed != true && System.currentTimeMillis() - t < 10_000) Thread.sleep(50)
        assertTrue(Downloads.active[Downloads.IMPORT]?.error.orEmpty().startsWith("No lo reconozco"))
        assertTrue(Voices.root(context).listFiles()!!.none { it.name.startsWith(Voices.IMPORTED) })
        dir.deleteRecursively()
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

    /** Pocket tiene que empezar a sonar mucho antes de haber terminado la frase. */
    @Test fun g_pocketStartsEarly() {
        val v = voice("pocket_f")
        download(v.id)
        Engine.speak(context, "Hola a todos.", v, 1f, 1f) { true } // la primera vez lee la grabación
        repeat(3) {
            val t = System.currentTimeMillis()
            var first = 0L
            var n = 0
            Engine.speak(context, "Nadie contestó, así que recogió sus cosas y se marchó despacio por la calle vacía.", v, 1f, 1f) { x ->
                if (first == 0L) first = System.currentTimeMillis() - t
                n += x.size; true
            }
            val total = System.currentTimeMillis() - t
            Log.i(TAG, "Pocket: empieza a los $first ms de $total ms, ${n / 24000.0} s de audio")
            if (it == 0) assertTrue("empieza a los $first de $total ms", first < total * 0.4)
        }
    }

    @Test fun h_otherLanguages() {
        listOf("piper_en-US_lessac_medium", "piper_ca-ES_upc_ona_medium", "piper_pt-PT_tugão_medium", "pocket_estelle", "supertonic", "kokoro_us").forEach(::download)
        Voices.choose(context, voice("piper_en-US_lessac_medium"))
        val out = File(context.getExternalFilesDir(null), "pruebas").apply { mkdirs() }
        fun save(name: String, id: String, text: String) {
            val v = voice(id)
            val all = ArrayList<FloatArray>()
            Engine.speak(context, text, v, 1f, 1f) { all += it; true }
            val seconds = all.sumOf { it.size }.toDouble() / Engine.load(context, v).sampleRate()
            Log.i(TAG, "$name: $seconds s · ${Engine.prepare(text, v, true)}")
            assertTrue("$name $seconds", seconds in 1.5..12.0)
            val wav = com.k2fsa.sherpa.onnx.GeneratedAudio(FloatArray(all.sumOf { it.size }).also { r -> var p = 0; all.forEach { a -> a.copyInto(r, p); p += a.size } }, Engine.load(context, v).sampleRate())
            wav.save(File(out, "$name.wav").path)
        }
        save("en piper", "piper_en-US_lessac_medium", "She bought 25 books in 1987, and paid 143 dollars for them.")
        save("ca piper", "piper_ca-ES_upc_ona_medium", SAMPLE_TEXTS["ca"]!!)
        save("pt piper", "piper_pt-PT_tugão_medium", SAMPLE_TEXTS["pt"]!!)
        save("fr pocket", "pocket_estelle", "Elle a acheté 25 livres en 1987, et elle a payé 143 euros.")
        save("de supertonic", "supertonic_de", "Sie kaufte 1987 genau 25 Bücher, und bezahlte 143 Euro dafür.")
        save("en kokoro", "kokoro_us", "She bought 25 books in 1987, and paid 143 dollars for them.")
        save("en kokoro gb", "kokoro_gb", "She bought 25 books in 1987, and paid 143 dollars for them.")
        save("es kokoro", "kokoro_dora", "Las reglas del español siguen aquí: son las 10:30.")
        assertEquals("three point five", Numbers.spell("3.5", "en-US"))
        assertEquals("1,234 -> " + Numbers.spell("1,234", "en-US"), "one thousand two hundred thirty-four", Numbers.spell("1,234", "en-US"))
        assertEquals("nineteen eighty-seven", Numbers.spell("1987", "en-US"))
        assertEquals("007 B12", Numbers.spell("007 B12", "en-US"))

        // A través de Android: al pedir inglés lee la voz inglesa; al pedir español, la española.
        val ready = CountDownLatch(1)
        val tts = TextToSpeech(context, { ready.countDown() }, context.packageName)
        assertTrue(ready.await(60, TimeUnit.SECONDS))
        assertEquals(TextToSpeech.LANG_COUNTRY_AVAILABLE, tts.isLanguageAvailable(java.util.Locale.US))
        assertEquals(TextToSpeech.LANG_NOT_SUPPORTED, tts.isLanguageAvailable(java.util.Locale("yo")))
        for ((locale, name) in listOf(java.util.Locale.US to "DOCSpeak en", java.util.Locale("es", "ES") to "DOCSpeak", java.util.Locale.GERMANY to "DOCSpeak de")) {
            assertTrue("$locale", tts.setLanguage(locale) >= TextToSpeech.LANG_AVAILABLE)
            assertEquals(name, tts.voice?.name)
            val end = CountDownLatch(1)
            var ok = false
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { ok = true; end.countDown() }
                @Deprecated("") override fun onError(id: String?) { end.countDown() }
            })
            val file = File(out, "android ${locale.language}.wav")
            tts.synthesizeToFile("Hotel, radio, piano, animal.", Bundle(), file, "x")
            assertTrue(end.await(120, TimeUnit.SECONDS))
            assertTrue("$name", ok && file.length() > 30_000)
        }
        Log.i(TAG, "Android ve ${tts.voices.size} voces en ${tts.voices.map { it.locale.language }.toSet().size} idiomas")
        tts.shutdown()
    }

    @Test fun i_importsPocketPack() {
        val dir = File(context.getExternalFilesDir(null), "imp").apply { mkdirs() }
        val f = File(dir, "pocket-french-int8.tar.bz2")
        java.net.URL("https://huggingface.co/Duf-1/pocket-tts-sherpa-onnx/resolve/main/${f.name}").openStream().use { i -> f.outputStream().use { i.copyTo(it) } }
        val done = CountDownLatch(1)
        var id = ""
        Downloads.import(context, listOf(android.net.Uri.fromFile(f))) { i, known -> id = i; assertTrue(known); done.countDown() }
        assertTrue("${Downloads.active[Downloads.IMPORT]}", done.await(300, TimeUnit.SECONDS))
        val v = voice(id)
        assertEquals("fr", v.family)
        assertEquals(2, v.speakers)
        for (n in 0..1) {
            Prefs(context).setSpeaker(v, n)
            var size = 0
            Engine.speak(context, SAMPLE_TEXTS["fr"]!!, v, 1f, 1f) { size += it.size; true }
            assertTrue("$size", size > 24000)
        }
        Voices.setLanguage(context, v, "es")
        assertEquals("es", voice(id).family)
        Voices.delete(context, v)
        dir.deleteRecursively()
    }
}
