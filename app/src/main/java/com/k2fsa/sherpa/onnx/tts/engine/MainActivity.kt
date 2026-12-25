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
    private var isDefaultEngine by mutableStateOf(true)

    /** El selector de archivos de Android. Para Piper hay que marcar dos: el .onnx y el .onnx.json. */
    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) Downloads.import(this, uris) { id ->
            runOnUiThread { Prefs(this).activeVoice = id; revision++ }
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
                var text by rememberSaveable { mutableStateOf(getString(R.string.sample_text)) }
                BackHandler(enabled = catalog) { Player.stop(); catalog = false }
                val state = readState(revision, text)
                val actions = actions(onText = { text = it }, onCatalog = { Player.stop(); catalog = it })
                if (catalog) CatalogScreen(state, actions) else HomeScreen(state, actions)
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

    private fun readState(revision: Int, text: String): UiState {
        check(revision >= 0) // leer «revision» es lo que hace que Compose repita esta lectura
        val prefs = Prefs(this)
        val active = Voices.active(this)
        return UiState(
            voices = Voices.all(this).map { v ->
                VoiceRow(v, Voices.isInstalled(this, v), v.id == active?.id, Downloads.active[v.folder])
            },
            active = active,
            speed = active?.let(prefs::speed) ?: 1f,
            tone = active?.let(prefs::tone) ?: 1f,
            speaker = active?.let(prefs::speaker) ?: 0,
            importing = Downloads.active[Downloads.IMPORT],
            volume = active?.let(prefs::volume) ?: 1f,
            normalize = prefs.normalize,
            obeyReader = prefs.obeyReader,
            preload = prefs.preload,
            isDefaultEngine = isDefaultEngine,
            text = text,
            playing = Player.playing,
            error = Player.error,
            version = BuildConfig.VERSION_NAME,
        )
    }

    private fun actions(onText: (String) -> Unit, onCatalog: (Boolean) -> Unit): Actions {
        val prefs = Prefs(this)
        fun change(block: () -> Unit) { block(); revision++ }
        return Actions(
            onText = onText,
            onCatalog = onCatalog,
            onListen = { text -> Voices.active(this)?.let { Player.text(this, text, it) } },
            onStop = Player::stop,
            onSample = { Player.sample(this, it) },
            onChoose = { v -> change { prefs.activeVoice = v.id } },
            onDownload = { v ->
                Downloads.start(this, v) {
                    runOnUiThread { change { if (Voices.byId(this, prefs.activeVoice) == null) prefs.activeVoice = v.id } }
                }
            },
            onCancel = { Downloads.cancel(it.folder) },
            onImport = { picker.launch(arrayOf("*/*")) },
            onCancelImport = { Downloads.cancel(Downloads.IMPORT) },
            onSpeaker = { x -> Voices.active(this)?.let { change { prefs.setSpeaker(it, x) } } },
            onDelete = { v -> change { Player.stop(); Voices.delete(this, v) } },
            onSpeed = { x -> Voices.active(this)?.let { change { prefs.setSpeed(it, x) } } },
            onTone = { x -> Voices.active(this)?.let { change { prefs.setTone(it, x) } } },
            onVolume = { x -> Voices.active(this)?.let { change { prefs.setVolume(it, x) } } },
            onNormalize = { change { prefs.normalize = it } },
            onObeyReader = { change { prefs.obeyReader = it } },
            onPreload = { change { prefs.preload = it } },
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
