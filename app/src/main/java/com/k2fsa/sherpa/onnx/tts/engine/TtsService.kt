package com.k2fsa.sherpa.onnx.tts.engine

import android.media.AudioFormat
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeechService
import android.speech.tts.Voice
import android.util.Log

class TtsService : TextToSpeechService() {
    @Volatile
    private var stopped = false

    override fun onCreate() {
        Prefs.migrate(this)
        super.onCreate()
    }

    // ---- Idioma: los de las voces instaladas, sea cual sea el país.

    @Volatile
    private var family = Languages.SPANISH

    override fun onIsLanguageAvailable(lang: String?, country: String?, variant: String?): Int {
        val family = Languages.fromAndroid(lang) ?: return TextToSpeech.LANG_NOT_SUPPORTED
        val mine = Voices.installed(this).filter { it.family == family }
        return when {
            mine.isEmpty() -> if (family in Languages.all) TextToSpeech.LANG_MISSING_DATA else TextToSpeech.LANG_NOT_SUPPORTED
            !country.isNullOrEmpty() && mine.any { country.uppercase() in setOf(Languages.country3(it.lang), Languages.locale(it.lang).country) } ->
                TextToSpeech.LANG_COUNTRY_AVAILABLE
            else -> TextToSpeech.LANG_AVAILABLE
        }
    }

    override fun onGetLanguage(): Array<String> {
        val v = Voices.active(this, family)
        return arrayOf(Languages.iso3(family), v?.let { Languages.country3(it.lang) }.orEmpty(), "")
    }

    override fun onLoadLanguage(lang: String?, country: String?, variant: String?): Int {
        val result = onIsLanguageAvailable(lang, country, variant)
        if (result >= TextToSpeech.LANG_AVAILABLE) {
            family = Languages.fromAndroid(lang)!!
            preload(Voices.active(this, family))
        }
        return result
    }

    // ---- Voces: «DOCSpeak» («DOCSpeak en»…) es la elegida en la app; las demás se pueden escoger desde la app que lee.

    override fun onGetVoices(): MutableList<Voice> {
        val installed = Voices.installed(this)
        if (installed.isEmpty()) return mutableListOf()
        val prefs = Prefs(this)
        val chosen = installed.map { it.family }.distinct().map { defaultName(it) to Voices.active(installed, prefs, it)!!.lang }
        return (chosen + installed.map { it.systemName to it.lang }).map { (name, lang) ->
            Voice(name, Languages.locale(lang), Voice.QUALITY_VERY_HIGH, Voice.LATENCY_NORMAL, false, emptySet())
        }.toMutableList()
    }

    override fun onGetDefaultVoiceNameFor(lang: String?, country: String?, variant: String?): String? =
        if (onIsLanguageAvailable(lang, country, variant) >= TextToSpeech.LANG_AVAILABLE) defaultName(Languages.fromAndroid(lang)!!) else null

    override fun onIsValidVoiceName(name: String?): Int =
        if (find(name) != null) TextToSpeech.SUCCESS else TextToSpeech.ERROR

    override fun onLoadVoice(name: String?): Int {
        val v = find(name) ?: return TextToSpeech.ERROR
        family = v.family
        preload(v)
        return TextToSpeech.SUCCESS
    }

    private fun find(name: String?): VoiceInfo? =
        if (name.isNullOrEmpty()) null
        else if (name == DEFAULT) Voices.active(this, Languages.SPANISH)
        else if (name.startsWith("$DEFAULT ")) Voices.active(this, name.substringAfter(' '))
        else Voices.installed(this).firstOrNull { it.systemName == name }

    private fun preload(v: VoiceInfo?) {
        try {
            if (v != null) Engine.warm(this, v)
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
        val v = find(request.voiceName) ?: Languages.fromAndroid(request.language)?.let { Voices.active(this, it) } ?: Voices.current(this)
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
        fun defaultName(family: String) = if (family == Languages.SPANISH) DEFAULT else "$DEFAULT $family"
    }
}
