package com.keneni.roomfit

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class SavedItem(
    val id: Long, val type: String, val title: String, val detail: String,
    val createdAt: Long, val photoPath: String?
)

/** Everything stays on the phone. No account, no cloud, no network. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("roomfit", Context.MODE_PRIVATE)
    val photoDir: File = File(context.filesDir, "photos").apply { mkdirs() }

    var unit: String
        get() = prefs.getString("unit", "m") ?: "m"
        set(v) = prefs.edit().putString("unit", v).apply()
    var roomLength: Double
        get() = prefs.getFloat("roomL", 4.0f).toDouble()
        set(v) = prefs.edit().putFloat("roomL", v.toFloat()).apply()
    var roomWidth: Double
        get() = prefs.getFloat("roomW", 3.5f).toDouble()
        set(v) = prefs.edit().putFloat("roomW", v.toFloat()).apply()
    var depthKnown: String
        get() = prefs.getString("depth", "Not checked yet") ?: "Not checked yet"
        set(v) = prefs.edit().putString("depth", v).apply()

    fun items(): List<SavedItem> {
        val raw = prefs.getString("items", "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            SavedItem(
                o.optLong("id"), o.optString("type"), o.optString("title"),
                o.optString("detail"), o.optLong("created"),
                o.optString("photo").ifBlank { null }
            )
        }.sortedByDescending { it.createdAt }
    }

    fun add(type: String, title: String, detail: String, photoPath: String? = null): SavedItem {
        val item = SavedItem(System.currentTimeMillis(), type, title, detail,
            System.currentTimeMillis(), photoPath)
        val arr = JSONArray(prefs.getString("items", "[]") ?: "[]")
        arr.put(JSONObject().apply {
            put("id", item.id); put("type", type); put("title", title)
            put("detail", detail); put("created", item.createdAt)
            put("photo", photoPath ?: "")
        })
        prefs.edit().putString("items", arr.toString()).apply()
        return item
    }

    fun delete(id: Long) {
        val keep = items().filter { it.id != id }
        items().firstOrNull { it.id == id }?.photoPath?.let { runCatching { File(it).delete() } }
        val arr = JSONArray()
        keep.forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id); put("type", item.type); put("title", item.title)
                put("detail", item.detail); put("created", item.createdAt)
                put("photo", item.photoPath ?: "")
            })
        }
        prefs.edit().putString("items", arr.toString()).apply()
    }
}
