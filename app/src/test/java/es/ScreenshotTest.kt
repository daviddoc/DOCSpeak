package es

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.k2fsa.sherpa.onnx.tts.engine.*
import com.k2fsa.sherpa.onnx.tts.engine.ink.InkDesignTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Dibuja las pantallas con datos de mentira y guarda las capturas en app/build/capturas. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class ScreenshotTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun state(vararg installed: String, active: String? = installed.firstOrNull(), language: String = "es") = UiState(
        voices = Voices.catalog.filter { it.family == language }.map { VoiceRow(it, it.id in installed, it.id == active, null) },
        active = Voices.catalog.firstOrNull { it.id == active }, language = language,
        text = "Hola. Hoy es 25 de diciembre de 2026 y son las 10:30. ¿Qué te parece cómo leo?",
        version = "1.4",
    )

    private fun show(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        rule.setContent { InkDesignTheme(darkTheme = dark, fontFamily = DocFont, content = content) }
        shot(name)
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(image)) }
        val file = File("build/capturas/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun home() {
        show("1 principal claro") { HomeScreen(state("laura", "css10"), Actions()) }
        rule.onNodeWithText("Cargar la voz al encender").performScrollTo()
        shot("2 principal claro abajo")
    }

    @Test fun homeDark() = show("3 principal oscuro", dark = true) {
        HomeScreen(state("davefx").copy(isDefaultEngine = false, tone = 0.9f, playing = Player.TEXT), Actions())
    }

    @Test fun empty() = show("4 sin voces") { HomeScreen(state(), Actions()) }

    @Test fun catalog() {
        val chosen = mutableListOf<String>()
        val s = state("laura", "css10")
        val rows = s.voices.map {
            when (it.voice.id) {
                "davefx" -> it.copy(progress = Progress(31L shl 20, 61L shl 20))
                "sabina" -> it.copy(progress = Progress(0, 1, "La descarga se ha cortado"))
                else -> it
            }
        }
        show("5 voces oscuro", dark = true) {
            CatalogScreen(s.copy(voices = rows, playing = "alejandro"), Actions(onChoose = { chosen += it.id }))
        }
        rule.onNodeWithText("Coqui").performClick()
        assertEquals(listOf("css10"), chosen)
        rule.onNodeWithContentDescription("Borrar Coqui").performClick()
        rule.onNodeWithText("Cancelar").assertExists()
    }

    @Test fun engines() {
        show("7 otros motores") { CatalogScreen(state("laura", "supertonic"), Actions()) }
        rule.onNodeWithText("Importar un modelo").performScrollTo()
        shot("7 otros motores")
    }

    @Test fun english() {
        val s = state("piper_en-US_lessac_medium", language = "en")
        show("9 voces en ingles") { CatalogScreen(s.copy(sampleFailed = "piper_en-US_amy_medium"), Actions()) }
        rule.onNodeWithText("Importar un modelo").performScrollTo()
        shot("9b voces en ingles abajo")
    }

    @Test fun englishHome() = show("10 principal en ingles") {
        HomeScreen(state("piper_en-US_lessac_medium", language = "en").copy(myLanguages = listOf("es", "en", "fr"), text = SAMPLE_TEXTS["en"]!!), Actions())
    }

    @Test fun languageDialog() {
        show("11 idiomas") { LanguageScreen("en", {}) {} }
        rule.onNodeWithText("Inglés").assertExists()
    }

    @Test fun guide() {
        show("12 guia") { GuideScreen(Actions()) }
        rule.onNodeWithText("Archivos .pth", substring = true).performScrollTo()
        shot("12b guia abajo")
    }

    @Test fun languages() {
        assertEquals("en", Languages.fromAndroid("eng"))
        assertEquals("es", Languages.fromAndroid("spa"))
        assertEquals("no", Languages.fromAndroid("nob"))
        assertEquals("id", Languages.fromAndroid("ind"))
        assertEquals("he", Languages.fromAndroid("iw"))
        assertEquals("eng", Languages.iso3("en-GB"))
        assertEquals("en-US", Languages.fromFileName("vits-piper-en_US-amy-low.tar.bz2"))
        assertEquals("fr-FR", Languages.fromFileName("pocket-french-int8.tar.bz2"))
        assertEquals(null, Languages.fromFileName("kokoro-int8-multi-lang-v1_0.tar.bz2"))
        println("Idiomas: " + Languages.all.joinToString { it + "=" + Languages.name(it) + "/" + Languages.iso3(it) })
    }

    @Test fun catalogIsConsistent() {
        val c = Voices.catalog
        assertEquals("ids repetidos", c.size, c.map { it.id }.toSet().size)
        assertEquals("nombres repetidos para Android", emptyList<String>(), c.groupBy { it.systemName }.filter { it.value.size > 1 }.keys.toList())
        c.forEach { v -> assertEquals(v.id, true, (v.sample != null || v.sampleUrl != null) && Regex("[A-Za-z0-9_-]+").matches(v.folder)) }
    }

    @Test fun spanishRulesOnlyInSpanish() {
        val text = "El CFIE abre a las 10:30."
        val es = Voices.catalog.first { it.id == "pocket_f" }
        val en = Voices.catalog.first { it.id == "piper_en-US_lessac_medium" }
        assertEquals("El Cefie abre a las diez y treinta.", Engine.prepare(text, es, true))
        assertEquals(text, Engine.prepare(text, en, true))
    }

    @Test fun manyVoices() = show("8 supertonic") { HomeScreen(state("supertonic").copy(speaker = 3), Actions()) }

    @Test fun names() {
        assertEquals("Bruno ultimo", Downloads.pretty("es_ES-bruno-ultimo-medium.onnx"))
        assertEquals("Kokoro int8 multi lang v1 0", Downloads.pretty("kokoro-int8-multi-lang-v1_0.tar.bz2"))
    }

    @Test fun stretchKeepsPitch() {
        val x = FloatArray(24000) { kotlin.math.sin(2 * Math.PI * 200 * it / 24000).toFloat() }
        val y = Resampler.stretch(x, 1.5f, 24000)
        assertEquals(16000.0, y.size.toDouble(), 900.0)
        val crossings = (1 until y.size).count { y[it - 1] < 0 && y[it] >= 0 }
        assertEquals("sigue siendo 200 Hz", 200.0, crossings / (y.size / 24000.0), 10.0)
    }

    @Test @Config(qualifiers = "w800dp-h1280dp-240dpi")
    fun tablet() = show("6 tableta") { HomeScreen(state("laura"), Actions()) }

    @Test fun phonemes() = assertEquals("la níña þeró el líьŕo", SpanishPhonemizer.encode("La niña cerró el libro"))
}
