package com.k2fsa.sherpa.onnx.tts.engine

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters

// Piezas que Android exige a cualquier motor de voz. Sin interfaz.

class CheckVoiceData : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Prefs.migrate(this)
        val ready = Voices.installed(this).isNotEmpty()
        val data = Intent()
            .putStringArrayListExtra(TextToSpeech.Engine.EXTRA_AVAILABLE_VOICES, if (ready) arrayListOf("spa-ESP") else arrayListOf())
            .putStringArrayListExtra(TextToSpeech.Engine.EXTRA_UNAVAILABLE_VOICES, if (ready) arrayListOf() else arrayListOf("spa-ESP"))
        setResult(if (ready) TextToSpeech.Engine.CHECK_VOICE_DATA_PASS else TextToSpeech.Engine.CHECK_VOICE_DATA_FAIL, data)
        finish()
    }
}

class InstallVoiceData : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}

class GetSampleText : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setResult(TextToSpeech.LANG_AVAILABLE, Intent().putExtra(TextToSpeech.Engine.EXTRA_SAMPLE_TEXT, getString(R.string.sample_text)))
        finish()
    }
}

class BootCompleteReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && Prefs(context).preload)
            WorkManager.getInstance(context).enqueue(OneTimeWorkRequestBuilder<PreloadWorker>().build())
    }
}

class PreloadWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result = try {
        Voices.active(applicationContext)?.let { Engine.load(applicationContext, it) }
        Result.success()
    } catch (e: Throwable) {
        Result.failure()
    }
}
