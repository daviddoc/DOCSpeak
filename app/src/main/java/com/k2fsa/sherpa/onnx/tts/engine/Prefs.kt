package com.k2fsa.sherpa.onnx.tts.engine

import android.content.Context
import android.content.SharedPreferences
import java.io.File

class Prefs(context: Context) {
    private val p: SharedPreferences =
        context.getSharedPreferences("com.k2fsa.sherpa.onnx.tts.engine", Context.MODE_PRIVATE)

    /** Hay una voz elegida por idioma. La de español conserva el nombre que tenía cuando era la única. */
    private fun voiceKey(family: String) = if (family == Languages.SPANISH) "voz" else "voz_$family"
    fun activeVoice(family: String): String? = p.getString(voiceKey(family), null)
    fun setActiveVoice(family: String, id: String?) = p.edit().putString(voiceKey(family), id).apply()

    /** El idioma que se está viendo en la app. */
    var language: String
        get() = p.getString("idioma", null) ?: Languages.SPANISH
        set(v) = p.edit().putString("idioma", v).apply()

    var normalize: Boolean
        get() = p.getBoolean("normalize_spanish", true)
        set(v) = p.edit().putBoolean("normalize_spanish", v).apply()

    /** La app que lee (Readest…) puede cambiar la velocidad y el tono sobre los de la voz. */
    var obeyReader: Boolean
        get() = p.getBoolean("obedecer_app", true)
        set(v) = p.edit().putBoolean("obedecer_app", v).apply()

    var preload: Boolean
        get() = p.getBoolean("preload_model", false)
        set(v) = p.edit().putBoolean("preload_model", v).apply()

    fun speed(v: VoiceInfo) = p.getFloat("velocidad_${v.id}", 1f)
    fun setSpeed(v: VoiceInfo, x: Float) = p.edit().putFloat("velocidad_${v.id}", x).apply()

    /** 1 = original; por debajo, más grave; por encima, más aguda. */
    fun tone(v: VoiceInfo) = p.getFloat("tono_${v.id}", 1f)
    fun setTone(v: VoiceInfo, x: Float) = p.edit().putFloat("tono_${v.id}", x).apply()

    /** Cuál de las voces, desde 0, en los modelos que traen varias. */
    fun speaker(v: VoiceInfo) = p.getInt("numero_${v.id}", 0)
    fun setSpeaker(v: VoiceInfo, x: Int) = p.edit().putInt("numero_${v.id}", x).apply()

    fun volume(v: VoiceInfo) = p.getFloat("volumen_${v.id}", 1f)
    fun setVolume(v: VoiceInfo, x: Float) = p.edit().putFloat("volumen_${v.id}", x).apply()

    companion object {
        /** Pasa a la estructura nueva la voz en español descargada con DOCSpeak 1.0 o 1.1. */
        @Synchronized
        fun migrate(context: Context) {
            val dbFile = context.getDatabasePath("Languages.db")
            if (!dbFile.exists()) return
            val prefs = Prefs(context)
            val known = mapOf("es-css10" to "css10", "es_ES-davefx-medium" to "davefx", "es_ES-sharvard-medium" to "sharvard_f")
            try {
                context.openOrCreateDatabase("Languages.db", Context.MODE_PRIVATE, null).use { db ->
                    db.rawQuery("SELECT ModelName, Country, SpeakerID, Speed, Volume FROM Languages WHERE Language='spa'", null).use { c ->
                        while (c.moveToNext()) {
                            var v = Voices.byId(context, known[c.getString(0)]) ?: continue
                            if (v.folder == "sharvard" && c.getInt(2) == 0) v = Voices.byId(context, "sharvard_m")!!
                            val old = File(context.getExternalFilesDir(null), "spa" + (c.getString(1) ?: ""))
                            val new = Voices.dir(context, v)
                            if (!old.isDirectory || new.exists()) continue
                            new.parentFile?.mkdirs()
                            if (old.renameTo(new)) {
                                prefs.setActiveVoice(Languages.SPANISH, v.id)
                                prefs.setSpeed(v, c.getFloat(3).coerceIn(0.5f, 2f))
                                prefs.setVolume(v, c.getFloat(4).coerceIn(0.5f, 2f))
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                android.util.Log.w(TAG, "Migración desde 1.1", e)
            }
            context.deleteDatabase("Languages.db")
        }
    }
}
