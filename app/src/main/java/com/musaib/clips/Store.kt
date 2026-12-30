package com.musaib.clips

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** History on disk: the list in one encrypted file, each picture in its own. Main thread only. */
class Store(context: Context) {
    private val file = File(context.filesDir, "history.bin")
    private val images = imageDir(context).apply { mkdirs() }

    var clips: List<Clip> = load()
        private set

    init {
        removeOrphans()
    }

    fun update(change: (List<Clip>) -> List<Clip>) {
        val next = change(clips)
        if (next == clips) return
        clips = next
        save()
        removeOrphans()
    }

    /** Stores the picture and puts it at the top of the list. */
    fun addImage(bytes: ByteArray, extension: String) {
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val name = "$hash.$extension"
        val target = File(images, name)
        try {
            if (!target.exists()) Vault.write(target, bytes)
        } catch (e: Exception) {
            Log.w(TAG, "Image not saved: ${e.javaClass.simpleName}")
            return
        }
        update { History.addImage(it, name) }
    }

    fun readImage(name: String): ByteArray? = try {
        Vault.read(File(images, name))
    } catch (e: Exception) {
        Log.w(TAG, "Image unreadable: ${e.javaClass.simpleName}")
        null
    }

    private fun removeOrphans() {
        val used = clips.mapNotNull { it.image }.toSet()
        images.listFiles()?.filterNot { it.name in used }?.forEach { it.delete() }
    }

    private fun load(): List<Clip> {
        if (!file.exists()) return emptyList()
        return try {
            val array = JSONArray(String(Vault.read(file)))
            List(array.length()) {
                val o = array.getJSONObject(it)
                Clip(o.getLong("id"), o.getString("text"), o.getBoolean("pinned"), o.optString("image").ifEmpty { null })
            }
        } catch (e: Exception) {
            Log.w(TAG, "History unreadable, starting empty: ${e.javaClass.simpleName}")
            emptyList()
        }
    }

    private fun save() {
        val array = JSONArray()
        clips.forEach {
            array.put(JSONObject().put("id", it.id).put("text", it.text).put("pinned", it.pinned).putOpt("image", it.image))
        }
        try {
            Vault.write(file, array.toString().toByteArray())
        } catch (e: Exception) {
            Log.w(TAG, "History not saved: ${e.javaClass.simpleName}")
        }
    }

    companion object {
        private const val TAG = "Clips"

        fun imageDir(context: Context) = File(context.filesDir, "images")
    }
}
