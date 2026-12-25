package com.k2fsa.sherpa.onnx.tts.engine

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.k2fsa.sherpa.onnx.tts.engine.ink.InkBadge
import com.k2fsa.sherpa.onnx.tts.engine.ink.InkBottomActionBar
import com.k2fsa.sherpa.onnx.tts.engine.ink.InkCard
import com.k2fsa.sherpa.onnx.tts.engine.ink.InkDialog
import com.k2fsa.sherpa.onnx.tts.engine.ink.InkEmptyState
import com.k2fsa.sherpa.onnx.tts.engine.ink.InkFilterChip
import com.k2fsa.sherpa.onnx.tts.engine.ink.InkHairlineDivider
import com.k2fsa.sherpa.onnx.tts.engine.ink.InkIconButton
import com.k2fsa.sherpa.onnx.tts.engine.ink.InkOutlinedButton
import com.k2fsa.sherpa.onnx.tts.engine.ink.InkPageHeader
import com.k2fsa.sherpa.onnx.tts.engine.ink.InkPrimaryButton
import com.k2fsa.sherpa.onnx.tts.engine.ink.InkScreenScaffold
import com.k2fsa.sherpa.onnx.tts.engine.ink.InkSearchBar
import com.k2fsa.sherpa.onnx.tts.engine.ink.InkSectionHeader
import com.k2fsa.sherpa.onnx.tts.engine.ink.InkSelectRow
import com.k2fsa.sherpa.onnx.tts.engine.ink.InkSwitchRow
import com.k2fsa.sherpa.onnx.tts.engine.ink.InkTheme
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class VoiceRow(val voice: VoiceInfo, val installed: Boolean, val active: Boolean, val progress: Progress?)

data class UiState(
    val voices: List<VoiceRow>,
    val active: VoiceInfo?,
    val speed: Float = 1f,
    val tone: Float = 1f,
    val volume: Float = 1f,
    val speaker: Int = 0,
    val importing: Progress? = null,
    val normalize: Boolean = true,
    val obeyReader: Boolean = true,
    val preload: Boolean = false,
    val isDefaultEngine: Boolean = true,
    val text: String = "",
    val playing: String? = null,
    val error: String? = null,
    val version: String = "",
    /** Idioma que se ve en el catálogo («es», «en»…) y los que ya tienen una voz elegida. */
    val language: String = Languages.SPANISH,
    val myLanguages: List<String> = emptyList(),
    val sampleFailed: String? = null,
    /** Modelo recién importado que no dice en qué idioma habla. */
    val askLanguage: VoiceInfo? = null,
)

class Actions(
    val onText: (String) -> Unit = {},
    val onCatalog: (Boolean) -> Unit = {},
    val onListen: (String) -> Unit = {},
    val onStop: () -> Unit = {},
    val onSample: (VoiceInfo) -> Unit = {},
    val onChoose: (VoiceInfo) -> Unit = {},
    val onDownload: (VoiceInfo) -> Unit = {},
    val onCancel: (VoiceInfo) -> Unit = {},
    val onImport: () -> Unit = {},
    val onCancelImport: () -> Unit = {},
    val onSpeaker: (Int) -> Unit = {},
    val onDelete: (VoiceInfo) -> Unit = {},
    val onSpeed: (Float) -> Unit = {},
    val onTone: (Float) -> Unit = {},
    val onVolume: (Float) -> Unit = {},
    val onNormalize: (Boolean) -> Unit = {},
    val onObeyReader: (Boolean) -> Unit = {},
    val onPreload: (Boolean) -> Unit = {},
    val onSystemSettings: () -> Unit = {},
    val onLanguage: (String) -> Unit = {},
    val onVoiceLanguage: (VoiceInfo, String) -> Unit = { _, _ -> },
    val onGuide: (Boolean) -> Unit = {},
    val onLink: (String) -> Unit = {},
)

// ------------------------------------------------------------------ Principal

@Composable
fun HomeScreen(state: UiState, actions: Actions) {
    var about by remember { mutableStateOf(false) }
    var changing by remember { mutableStateOf<VoiceInfo?>(null) }
    changing?.let { v ->
        LanguageScreen(v.family, { changing = null }) { changing = null; actions.onVoiceLanguage(v, it) }
        return
    }
    val side = InkTheme.spacing.screenHorizontal
    InkScreenScaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            InkPageHeader(title = "DOCSpeak", applyStatusBarPadding = true, trailing = {
                InkIconButton(Icons.Rounded.Info, stringResource(R.string.about), { about = true }, bordered = false)
            })
        },
        bottomBar = {
            if (state.active != null) InkBottomActionBar {
                val playing = state.playing == Player.TEXT
                InkPrimaryButton(
                    text = stringResource(if (playing) R.string.stop else R.string.listen),
                    icon = if (playing) StopIcon else Icons.Rounded.PlayArrow,
                    enabled = playing || state.text.isNotBlank(),
                    onClick = { if (playing) actions.onStop() else actions.onListen(state.text) },
                    modifier = Modifier.weight(1f),
                )
            }
        },
    ) { modifier ->
        Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = InkTheme.spacing.lg)) {
            val v = state.active
            if (v == null) {
                InkEmptyState(
                    title = stringResource(R.string.no_voice_title),
                    subtitle = stringResource(R.string.no_voice_text),
                    actionLabel = stringResource(R.string.see_voices),
                    onActionClick = { actions.onCatalog(true) },
                )
                return@Column
            }
            if (!state.isDefaultEngine) {
                InkCard(Modifier.padding(horizontal = side, vertical = 8.dp), emphasized = true) {
                    Text(stringResource(R.string.not_default_title), style = InkTheme.typography.title)
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.not_default_text), style = InkTheme.typography.subtitle)
                    Spacer(Modifier.height(12.dp))
                    InkOutlinedButton(stringResource(R.string.open_settings), actions.onSystemSettings)
                }
            }

            InkSectionHeader(stringResource(R.string.voice))
            if (state.myLanguages.size > 1) LanguageChips(state.myLanguages, v.family, actions.onLanguage)
            InkCard(Modifier.padding(horizontal = side), onClick = { actions.onCatalog(true) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(v.name, style = InkTheme.typography.display)
                        Text("${v.detail}", style = InkTheme.typography.subtitle)
                    }
                    Text(stringResource(R.string.change), style = InkTheme.typography.button)
                }
            }

            InkSectionHeader(stringResource(R.string.test), Modifier.padding(top = 8.dp))
            Box(
                Modifier.padding(horizontal = side).fillMaxWidth()
                    .border(InkTheme.spacing.strokeStrong, InkTheme.colors.borderStrong, InkTheme.shapes.control())
                    .padding(14.dp)
            ) {
                val label = stringResource(R.string.test_hint)
                BasicTextField(
                    value = state.text, onValueChange = actions.onText,
                    textStyle = InkTheme.typography.body, cursorBrush = SolidColor(InkTheme.colors.ink),
                    minLines = 3, maxLines = 8,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
                )
                if (state.text.isEmpty()) Text(label, style = InkTheme.typography.body, color = InkTheme.colors.inkMuted)
            }
            if (state.error != null) Text(
                stringResource(R.string.play_error, state.error), style = InkTheme.typography.subtitle, color = InkTheme.colors.error,
                modifier = Modifier.padding(horizontal = side, vertical = 8.dp),
            )

            InkSectionHeader(stringResource(R.string.adjust, v.name), Modifier.padding(top = 8.dp))
            if (v.speakers > 1) InkSlider(
                stringResource(R.string.speaker), state.speaker + 1f, 1f..v.speakers.toFloat(),
                { "${it.roundToInt()} de ${v.speakers}" }, { actions.onSpeaker(it.roundToInt() - 1) }, whole = true,
            )
            InkSlider(stringResource(R.string.speed), state.speed, 0.5f..2f, { factor(it) }, actions.onSpeed)
            InkSlider(stringResource(R.string.tone), state.tone, 0.8f..1.25f, { percent(it) }, actions.onTone)
            ToneChips(state.tone, actions.onTone)
            InkSlider(stringResource(R.string.volume), state.volume, 0.5f..2f, { factor(it) }, actions.onVolume)

            if (v.source is Source.Imported) InkSelectRow(
                stringResource(R.string.language), Languages.name(v.family), { changing = v },
                subtitle = stringResource(R.string.language_imported),
            )

            InkSectionHeader(stringResource(R.string.reading), Modifier.padding(top = 8.dp))
            if (v.family == Languages.SPANISH) InkSwitchRow(stringResource(R.string.normalize), state.normalize, actions.onNormalize,
                subtitle = stringResource(R.string.normalize_text))
            InkSwitchRow(stringResource(R.string.obey), state.obeyReader, actions.onObeyReader,
                subtitle = stringResource(R.string.obey_text))
            InkSwitchRow(stringResource(R.string.preload), state.preload, actions.onPreload,
                subtitle = stringResource(R.string.preload_text))
            if (state.isDefaultEngine) InkOutlinedButton(
                stringResource(R.string.open_settings), actions.onSystemSettings,
                Modifier.padding(horizontal = side, vertical = 12.dp),
            )
        }
    }
    if (about) InkDialog(stringResource(R.string.about), { about = false }, dismissText = stringResource(R.string.close)) {
        Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
            Text("DOCSpeak ${state.version}", style = InkTheme.typography.title)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.credits), style = InkTheme.typography.subtitle)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LanguageChips(languages: List<String>, selected: String, onLanguage: (String) -> Unit) {
    FlowRow(
        Modifier.padding(horizontal = InkTheme.spacing.screenHorizontal).padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        languages.forEach { InkFilterChip(Languages.name(it), it == selected, { onLanguage(it) }, Modifier.heightIn(min = 48.dp)) }
    }
}

/** Lista de idiomas con buscador, a pantalla completa. */
@Composable
fun LanguageScreen(selected: String?, onDismiss: () -> Unit, note: String? = null, onChoose: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val side = InkTheme.spacing.screenHorizontal
    BackHandler(onBack = onDismiss)
    InkScreenScaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            Column {
                InkPageHeader(
                    title = stringResource(R.string.language), onBackClick = onDismiss,
                    backContentDescription = stringResource(R.string.back), applyStatusBarPadding = true,
                )
                if (note != null) Text(note, style = InkTheme.typography.title, modifier = Modifier.padding(horizontal = side, vertical = 8.dp))
                InkSearchBar(
                    query, { query = it }, stringResource(R.string.search_language),
                    Modifier.padding(horizontal = side, vertical = 8.dp), clearContentDescription = stringResource(R.string.clear),
                )
            }
        },
    ) { modifier ->
        val found = Languages.all.filter { Languages.plain(query.trim()) in Languages.plain(Languages.name(it)) }
        Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = InkTheme.spacing.lg)) {
            if (found.isEmpty()) Note(stringResource(R.string.no_language))
            found.forEach { l ->
                Row(
                    Modifier.fillMaxWidth().selectable(l == selected, role = Role.RadioButton) { onChoose(l) }
                        .heightIn(min = 52.dp).padding(horizontal = side),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(Languages.name(l), style = InkTheme.typography.title, modifier = Modifier.weight(1f))
                    if (l == selected) InkBadge(stringResource(R.string.chosen))
                }
                InkHairlineDivider(Modifier.padding(horizontal = side))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ToneChips(tone: Float, onTone: (Float) -> Unit) {
    FlowRow(
        Modifier.padding(horizontal = InkTheme.spacing.screenHorizontal).padding(top = 4.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(R.string.tone_low to 0.9f, R.string.tone_original to 1f, R.string.tone_high to 1.1f).forEach { (label, x) ->
            InkFilterChip(stringResource(label), abs(tone - x) < 0.004f, { onTone(x) }, Modifier.heightIn(min = 48.dp))
        }
    }
}

private fun factor(x: Float) = String.format(Locale("es", "ES"), "%.2f×", x)
private fun percent(x: Float): String {
    val p = ((x - 1f) * 100).roundToInt()
    return if (p > 0) "+$p %" else if (p < 0) "−${-p} %" else "0 %"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InkSlider(
    title: String, value: Float, range: ClosedFloatingPointRange<Float>, show: (Float) -> String, onChange: (Float) -> Unit,
    whole: Boolean = false,
) {
    // Mientras se arrastra manda el valor local; se guarda al soltar.
    var x by remember(value) { mutableFloatStateOf(value) }
    val ink = InkTheme.colors
    Column(Modifier.padding(horizontal = InkTheme.spacing.screenHorizontal, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = InkTheme.typography.title, modifier = Modifier.weight(1f))
            Text(show(x), style = InkTheme.typography.body, color = ink.inkSecondary)
        }
        Slider(
            value = x, onValueChange = { x = if (whole) it.roundToInt().toFloat() else (it * 100).roundToInt() / 100f }, valueRange = range,
            onValueChangeFinished = { onChange(x) },
            modifier = Modifier.semantics { contentDescription = title; stateDescription = show(x) },
            thumb = { Box(Modifier.size(20.dp).background(ink.ink, CircleShape)) },
            track = { s ->
                val part = (s.value - s.valueRange.start) / (s.valueRange.endInclusive - s.valueRange.start)
                Box(Modifier.fillMaxWidth().height(20.dp), contentAlignment = Alignment.CenterStart) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(ink.border))
                    Box(Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).height(3.dp).background(ink.ink))
                }
            },
        )
    }
}

// -------------------------------------------------------------------- Catálogo

@Composable
fun CatalogScreen(state: UiState, actions: Actions) {
    var deleting by remember { mutableStateOf<VoiceInfo?>(null) }
    var languages by remember { mutableStateOf(false) }
    state.askLanguage?.let { v ->
        LanguageScreen(null, { actions.onVoiceLanguage(v, v.lang) }, stringResource(R.string.ask_language, v.name)) { actions.onVoiceLanguage(v, it) }
        return
    }
    if (languages) {
        LanguageScreen(state.language, { languages = false }) { languages = false; actions.onLanguage(it) }
        return
    }
    val (mine, rest) = state.voices.partition { it.installed }
    val (engines, others) = rest.partition { it.voice.generic }
    InkScreenScaffold(
        topBar = {
            InkPageHeader(
                title = stringResource(R.string.voices), onBackClick = { actions.onCatalog(false) },
                backContentDescription = stringResource(R.string.back), applyStatusBarPadding = true,
            )
        },
    ) { modifier ->
        Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = InkTheme.spacing.lg)) {
            InkSelectRow(stringResource(R.string.language), Languages.name(state.language), { languages = true })
            InkHairlineDivider(Modifier.padding(horizontal = InkTheme.spacing.screenHorizontal))
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.voices_text), style = InkTheme.typography.subtitle,
                modifier = Modifier.padding(horizontal = InkTheme.spacing.screenHorizontal, vertical = 4.dp),
            )
            if (mine.isNotEmpty()) {
                InkSectionHeader(stringResource(R.string.installed))
                VoiceList(mine, state, actions) { deleting = it }
            }
            if (others.isNotEmpty()) {
                InkSectionHeader(stringResource(R.string.available), Modifier.padding(top = 8.dp))
                VoiceList(others, state, actions) { deleting = it }
            }
            if (engines.isNotEmpty()) {
                InkSectionHeader(stringResource(R.string.engines), Modifier.padding(top = 8.dp))
                Note(stringResource(if (state.language == Languages.SPANISH) R.string.engines_text else R.string.engines_text_other))
                VoiceList(engines, state, actions) { deleting = it }
            }
            InkSectionHeader(stringResource(R.string.own), Modifier.padding(top = 8.dp))
            Note(stringResource(R.string.own_text))
            InkOutlinedButton(
                stringResource(R.string.guide), { actions.onGuide(true) },
                Modifier.padding(horizontal = InkTheme.spacing.screenHorizontal, vertical = 8.dp),
            )
            val p = state.importing
            if (p?.failed == true) Text(
                stringResource(R.string.import_error, p.error.orEmpty()), style = InkTheme.typography.subtitle, color = InkTheme.colors.error,
                modifier = Modifier.padding(horizontal = InkTheme.spacing.screenHorizontal, vertical = 4.dp),
            )
            val busy = p != null && !p.failed
            InkOutlinedButton(
                if (busy) stringResource(R.string.importing, p!!.done / 1_048_576) else stringResource(R.string.import_model),
                if (busy) actions.onCancelImport else actions.onImport,
                Modifier.padding(horizontal = InkTheme.spacing.screenHorizontal, vertical = 8.dp),
            )
        }
    }
    deleting?.let { v ->
        InkDialog(
            stringResource(R.string.delete_title, v.name), { deleting = null },
            dismissText = stringResource(R.string.cancel), confirmText = stringResource(R.string.delete),
            onConfirm = { deleting = null; actions.onDelete(v) },
        ) {
            val shared = Voices.catalog.count { it.folder == v.folder }
            Text(
                when {
                    v.source is Source.Imported -> stringResource(R.string.delete_imported, v.megabytes)
                    shared > 1 -> stringResource(R.string.delete_shared, v.megabytes)
                    else -> stringResource(R.string.delete_text, v.megabytes)
                },
                style = InkTheme.typography.body,
            )
        }
    }
}

@Composable
private fun Note(text: String) = Text(
    text, style = InkTheme.typography.subtitle,
    modifier = Modifier.padding(horizontal = InkTheme.spacing.screenHorizontal, vertical = 4.dp),
)

@Composable
private fun VoiceList(rows: List<VoiceRow>, state: UiState, actions: Actions, onDelete: (VoiceInfo) -> Unit) {
    val side = InkTheme.spacing.screenHorizontal
    rows.forEachIndexed { i, row ->
        val v = row.voice
        if (i > 0) InkHairlineDivider(Modifier.padding(horizontal = side))
        Row(
            Modifier.fillMaxWidth()
                .then(if (row.installed) Modifier.selectable(row.active, role = Role.RadioButton) { actions.onChoose(v) } else Modifier)
                .padding(start = side, end = side - 7.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(v.name, style = InkTheme.typography.title, modifier = Modifier.weight(1f, fill = false))
                    if (row.active) {
                        Spacer(Modifier.width(8.dp))
                        InkBadge(stringResource(R.string.in_use))
                    }
                }
                val p = row.progress
                Text(
                    when {
                        p == null && state.sampleFailed == v.id -> stringResource(R.string.sample_error)
                        p == null -> "${v.detail} · ${v.megabytes} MB"
                        p.failed -> stringResource(R.string.download_error, p.error.orEmpty())
                        else -> stringResource(R.string.downloading, p.done / 1_048_576, p.total / 1_048_576)
                    },
                    style = InkTheme.typography.subtitle,
                    color = if (p?.failed == true || p == null && state.sampleFailed == v.id) InkTheme.colors.error else InkTheme.colors.inkSecondary,
                )
                if (p != null && !p.failed) {
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.fillMaxWidth().height(3.dp).background(InkTheme.colors.hairline)) {
                        Box(Modifier.fillMaxWidth((p.done.toFloat() / p.total.coerceAtLeast(1)).coerceIn(0f, 1f)).height(3.dp).background(InkTheme.colors.ink))
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            val sounding = state.playing == v.id
            if (v.sample != null || v.sampleUrl != null) InkIconButton(
                if (sounding) StopIcon else Icons.Rounded.PlayArrow,
                stringResource(if (sounding) R.string.stop_sample else R.string.play_sample, v.name),
                { if (sounding) actions.onStop() else actions.onSample(v) }, inverted = sounding,
            )
            when {
                row.installed -> InkIconButton(Icons.Rounded.Delete, stringResource(R.string.delete_voice, v.name), { onDelete(v) }, bordered = false)
                row.progress != null && !row.progress.failed ->
                    InkIconButton(Icons.Rounded.Close, stringResource(R.string.cancel_download, v.name), { actions.onCancel(v) }, bordered = false)
                else -> InkIconButton(DownloadIcon, stringResource(R.string.download_voice, v.name), { actions.onDownload(v) }, bordered = false)
            }
        }
    }
}

// ------------------------------------------------------------- Cómo buscar voces

@Composable
fun GuideScreen(actions: Actions) {
    val side = InkTheme.spacing.screenHorizontal
    InkScreenScaffold(
        topBar = {
            InkPageHeader(
                title = stringResource(R.string.guide), onBackClick = { actions.onGuide(false) },
                backContentDescription = stringResource(R.string.back), applyStatusBarPadding = true,
            )
        },
    ) { modifier ->
        Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = InkTheme.spacing.lg)) {
            Note(stringResource(R.string.guide_intro))
            @Composable
            fun part(title: Int, text: Int, vararg links: Pair<Int, String>) {
                InkSectionHeader(stringResource(title), Modifier.padding(top = 8.dp))
                Text(stringResource(text), style = InkTheme.typography.body, modifier = Modifier.padding(horizontal = side, vertical = 4.dp))
                links.forEach { (label, url) ->
                    InkOutlinedButton(stringResource(label), { actions.onLink(url) }, Modifier.padding(horizontal = side, vertical = 6.dp))
                }
            }
            part(R.string.guide_piper, R.string.guide_piper_text,
                R.string.guide_piper_official to "https://huggingface.co/rhasspy/piper-voices/tree/main",
                R.string.guide_piper_search to "https://huggingface.co/models?search=piper&sort=modified")
            part(R.string.guide_packs, R.string.guide_packs_text,
                R.string.guide_packs_link to "https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models")
            part(R.string.guide_pocket, R.string.guide_pocket_text,
                R.string.guide_pocket_link to "https://huggingface.co/Duf-1/pocket-tts-sherpa-onnx")
            part(R.string.guide_import, R.string.guide_import_text)
            part(R.string.guide_bad, R.string.guide_bad_text)
        }
    }
}

// Los dos iconos que no están en el juego básico de Material.
private val StopIcon: ImageVector = ImageVector.Builder("Parar", 24.dp, 24.dp, 24f, 24f).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(8f, 6f); horizontalLineTo(16f); arcToRelative(2f, 2f, 0f, false, true, 2f, 2f); verticalLineTo(16f)
        arcToRelative(2f, 2f, 0f, false, true, -2f, 2f); horizontalLineTo(8f); arcToRelative(2f, 2f, 0f, false, true, -2f, -2f)
        verticalLineTo(8f); arcToRelative(2f, 2f, 0f, false, true, 2f, -2f); close()
    }
}.build()

private val DownloadIcon: ImageVector = ImageVector.Builder("Descargar", 24.dp, 24.dp, 24f, 24f).apply {
    path(stroke = SolidColor(Color.Black), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
        moveTo(12f, 4f); verticalLineTo(15f); moveTo(7f, 10.5f); lineTo(12f, 15.5f); lineTo(17f, 10.5f); moveTo(5f, 20f); horizontalLineTo(19f)
    }
}.build()
