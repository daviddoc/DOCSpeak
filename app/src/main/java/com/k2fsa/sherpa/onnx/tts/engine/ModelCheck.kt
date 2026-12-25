package com.k2fsa.sherpa.onnx.tts.engine

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.DeadObjectException
import java.io.File
import java.io.IOException

/**
 * Prueba un modelo importado en un proceso aparte (ver el manifiesto). Si está mal hecho, sherpa-onnx
 * no lanza una excepción: cierra el proceso. Así solo cae este, y la app puede explicar qué ha pasado.
 */
class ModelCheck : ContentProvider() {
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val context = context!!
        val v = Engine.open(context, Kind.valueOf(method), File(arg!!))
        val audio = if (method == Kind.POCKET.name) null else v.generate("a", 0, 1f)
        return Bundle().apply {
            putInt("voces", v.numSpeakers().coerceAtLeast(1))
            putBoolean("suena", audio == null || audio.samples.isNotEmpty())
        }
    }

    override fun onCreate() = true
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0

    companion object {
        /** Cuántas voces trae el modelo, o una excepción si no se puede usar. */
        fun speakers(context: Context, kind: Kind, dir: File): Int {
            // «Unstable»: si el otro proceso muere, este sigue vivo.
            val client = context.contentResolver.acquireUnstableContentProviderClient("${context.packageName}.comprobar")
                ?: throw IOException("No se ha podido comprobar el modelo")
            try {
                val r = client.call(kind.name, dir.absolutePath, null)
                if (r == null || !r.getBoolean("suena")) throw IOException("El modelo carga, pero no produce sonido")
                return r.getInt("voces")
            } catch (e: DeadObjectException) {
                throw IOException("El modelo está incompleto o no es compatible")
            } finally {
                client.close()
            }
        }
    }
}
