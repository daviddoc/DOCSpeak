package com.k2fsa.sherpa.onnx.tts.engine

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.k2fsa.sherpa.onnx.tts.engine.ink.InkDesignTheme

val DocFont = FontFamily(Font(R.font.publicsans))

class MainActivity : ComponentActivity() {
    /** Sube cada vez que cambia algo guardado, para releerlo. */
    private var revision by mutableIntStateOf(0)
    private var askLanguage by mutableStateOf<String?>(null)
    private var isDefaultEngine by mutableStateOf(true)

    /** El selector de archivos de Android. Para Piper hay que marcar dos: el .onnx y el .onnx.json. */
    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) Downloads.import(this, uris) { id, known ->
            runOnUiThread {
                Voices.byId(this, id)?.let { Voices.choose(this, it) }
                if (!known) askLanguage = id
                revision++
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Prefs.migrate(this)
        Voices.removeRetired(this)
        setContent {
            InkDesignTheme(fontFamily = DocFont) {
                var catalog by rememberSaveable { mutableStateOf(false) }
                var guide by rememberSaveable { mutableStateOf(false) }
                // Mientras no se escriba nada, el texto de prueba va en el idioma de la voz.
                var typed by rememberSaveable { mutableStateOf<String?>(null) }
                BackHandler(enabled = catalog) { Player.stop(); if (guide) guide = false else catalog = false }
                val state = readState(revision, typed)
                val actions = actions(
                    onText = { typed = it }, onCatalog = { Player.stop(); catalog = it }, onGuide = { Player.stop(); guide = it },
                )
                if (catalog && guide) GuideScreen(actions) else if (catalog) CatalogScreen(state, actions) else HomeScreen(state, actions)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        isDefaultEngine = Settings.Secure.getString(contentResolver, "tts_default_synth") == packageName
        revision++
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) Player.stop()
    }

    private fun sampleText(family: String): String =
        if (family == Languages.SPANISH) getString(R.string.sample_text) else SAMPLE_TEXTS[family].orEmpty()

    private fun readState(revision: Int, typed: String?): UiState {
        check(revision >= 0) // leer «revision» es lo que hace que Compose repita esta lectura
        val prefs = Prefs(this)
        val installed = Voices.installed(this)
        val ids = installed.map { it.id }.toSet()
        val active = Voices.current(this)
        val here = Voices.active(installed, prefs, prefs.language)
        return UiState(
            voices = Voices.all(this).filter { it.family == prefs.language }.map { v ->
                VoiceRow(v, v.id in ids, v.id == here?.id, Downloads.active[v.folder])
            },
            active = active,
            language = prefs.language,
            // Solo los idiomas en los que se ha elegido voz: Supertonic, él solo, ya trae 31.
            myLanguages = Languages.all.filter { l -> l == active?.family || prefs.activeVoice(l) in ids },
            sampleFailed = Player.sampleFailed,
            askLanguage = askLanguage?.let { Voices.byId(this, it) },
            speed = active?.let(prefs::speed) ?: 1f,
            tone = active?.let(prefs::tone) ?: 1f,
            speaker = active?.let(prefs::speaker) ?: 0,
            importing = Downloads.active[Downloads.IMPORT],
            volume = active?.let(prefs::volume) ?: 1f,
            normalize = prefs.normalize,
            obeyReader = prefs.obeyReader,
            preload = prefs.preload,
            isDefaultEngine = isDefaultEngine,
            text = typed ?: sampleText(active?.family ?: Languages.SPANISH),
            playing = Player.playing,
            error = Player.error,
            version = BuildConfig.VERSION_NAME,
        )
    }

    private fun actions(onText: (String) -> Unit, onCatalog: (Boolean) -> Unit, onGuide: (Boolean) -> Unit): Actions {
        val prefs = Prefs(this)
        fun change(block: () -> Unit) { block(); revision++ }
        return Actions(
            onText = onText,
            onCatalog = onCatalog,
            onListen = { text -> Voices.current(this)?.let { Player.text(this, text, it) } },
            onStop = Player::stop,
            onSample = { Player.sample(this, it) },
            onChoose = { v -> change { Voices.choose(this, v) } },
            onDownload = { v ->
                Downloads.start(this, v) {
                    runOnUiThread { change {
                        val chosen = prefs.activeVoice(v.family)
                        if (Voices.installed(this).none { it.id == chosen }) prefs.setActiveVoice(v.family, v.id)
                    } }
                }
            },
            onCancel = { Downloads.cancel(it.folder) },
            onImport = { picker.launch(arrayOf("*/*")) },
            onCancelImport = { Downloads.cancel(Downloads.IMPORT) },
            onSpeaker = { x -> Voices.current(this)?.let { change { prefs.setSpeaker(it, x) } } },
            onDelete = { v -> change { Player.stop(); Voices.delete(this, v) } },
            onSpeed = { x -> Voices.current(this)?.let { change { prefs.setSpeed(it, x) } } },
            onTone = { x -> Voices.current(this)?.let { change { prefs.setTone(it, x) } } },
            onVolume = { x -> Voices.current(this)?.let { change { prefs.setVolume(it, x) } } },
            onNormalize = { change { prefs.normalize = it } },
            onObeyReader = { change { prefs.obeyReader = it } },
            onPreload = { change { prefs.preload = it } },
            onLanguage = { l -> change { Player.stop(); prefs.language = l } },
            onVoiceLanguage = { v, l ->
                change {
                    askLanguage = null
                    if (l != v.lang) Voices.setLanguage(this, v, l)
                    Voices.byId(this, v.id)?.let { Voices.choose(this, it) }
                }
            },
            onGuide = onGuide,
            onLink = { url ->
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                } catch (e: Exception) {
                    android.widget.Toast.makeText(this, url, android.widget.Toast.LENGTH_LONG).show()
                }
            },
            onSystemSettings = {
                try {
                    startActivity(Intent("com.android.settings.TTS_SETTINGS"))
                } catch (e: Exception) {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
            },
        )
    }
}
