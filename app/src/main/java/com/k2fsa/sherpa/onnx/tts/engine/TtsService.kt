package com.k2fsa.sherpa.onnx.tts.engine

import android.media.AudioFormat
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeechService
import android.speech.tts.Voice
import android.util.Log
import java.util.Locale

class TtsService : TextToSpeechService() {
    @Volatile
    private var stopped = false

    override fun onCreate() {
        Prefs.migrate(this)
        super.onCreate()
    }

    // ---- Idioma: solo español. Se acepta cualquier país, pero la voz es de España.

    override fun onIsLanguageAvailable(lang: String?, country: String?, variant: String?): Int = when {
        lang?.lowercase() !in setOf("spa", "es") -> TextToSpeech.LANG_NOT_SUPPORTED
        Voices.installed(this).isEmpty() -> TextToSpeech.LANG_MISSING_DATA
        country?.uppercase() in setOf("ESP", "ES") -> TextToSpeech.LANG_COUNTRY_AVAILABLE
        else -> TextToSpeech.LANG_AVAILABLE
    }

    override fun onGetLanguage(): Array<String> = arrayOf("spa", "ESP", "")

    override fun onLoadLanguage(lang: String?, country: String?, variant: String?): Int {
        val result = onIsLanguageAvailable(lang, country, variant)
        if (result >= TextToSpeech.LANG_AVAILABLE) preload(Voices.active(this))
        return result
    }

    // ---- Voces: «DOCSpeak» es la elegida en la app; las demás se pueden escoger desde la app que lee.

    override fun onGetVoices(): MutableList<Voice> {
        val installed = Voices.installed(this)
        if (installed.isEmpty()) return mutableListOf()
        return (listOf(DEFAULT) + installed.map { it.name }).map {
            Voice(it, Locale("es", "ES"), Voice.QUALITY_VERY_HIGH, Voice.LATENCY_NORMAL, false, emptySet())
        }.toMutableList()
    }

    override fun onGetDefaultVoiceNameFor(lang: String?, country: String?, variant: String?): String? =
        if (onIsLanguageAvailable(lang, country, variant) >= TextToSpeech.LANG_AVAILABLE) DEFAULT else null

    override fun onIsValidVoiceName(name: String?): Int =
        if (find(name) != null) TextToSpeech.SUCCESS else TextToSpeech.ERROR

    override fun onLoadVoice(name: String?): Int {
        val v = find(name) ?: return TextToSpeech.ERROR
        preload(v)
        return TextToSpeech.SUCCESS
    }

    private fun find(name: String?): VoiceInfo? =
        if (name.isNullOrEmpty() || name == DEFAULT) Voices.active(this)
        else Voices.installed(this).firstOrNull { it.name == name }

    private fun preload(v: VoiceInfo?) {
        try {
            if (v != null) Engine.load(this, v)
        } catch (e: Throwable) {
            Log.e(TAG, "No se ha podido cargar ${v?.id}", e)
        }
    }

    // ---- Lectura

    override fun onStop() {
        stopped = true
    }

    override fun onSynthesizeText(request: SynthesisRequest?, callback: SynthesisCallback?) {
        if (request == null || callback == null) return
        stopped = false
        // Si la app que lee recuerda una voz ya borrada, se usa la elegida en DOCSpeak.
        val v = find(request.voiceName) ?: Voices.active(this)
        if (v == null) {
            callback.error(TextToSpeech.ERROR_NOT_INSTALLED_YET)
            return
        }
        try {
            callback.start(Engine.load(this, v).sampleRate(), AudioFormat.ENCODING_PCM_16BIT, 1)
            val obey = Prefs(this).obeyReader
            Engine.speak(
                this, request.charSequenceText?.toString().orEmpty(), v,
                rate = if (obey) request.speechRate / 100f else 1f,
                pitch = if (obey) request.pitch / 100f else 1f,
            ) { !stopped && send(callback, Resampler.pcm16(it)) }
            callback.done()
        } catch (e: Throwable) {
            Log.e(TAG, "Error al leer con ${v.id}", e)
            callback.error()
        }
    }

    private fun send(callback: SynthesisCallback, pcm: ByteArray): Boolean {
        var offset = 0
        val max = callback.maxBufferSize
        while (offset < pcm.size) {
            if (stopped) return false
            val n = minOf(max, pcm.size - offset)
            if (callback.audioAvailable(pcm, offset, n) != TextToSpeech.SUCCESS) return false
            offset += n
        }
        return true
    }

    companion object {
        const val DEFAULT = "DOCSpeak"
    }
}
