package com.musmusik.app

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Pure reorder helper, shared by the playlist store and JVM tests.
 */
object PlaylistOrder {
    /**
     * Moves the item at [from] to [to], returning a new list. Out-of-range
     * indices leave the original order untouched.
     */
    fun move(items: List<String>, from: Int, to: Int): List<String> {
        if (from !in items.indices || to !in items.indices || from == to) return items.toList()
        val out = items.toMutableList()
        val item = out.removeAt(from)
        out.add(to, item)
        return out
    }

    fun moveUp(items: List<String>, uri: String): List<String> {
        val index = items.indexOf(uri)
        if (index <= 0) return items.toList()
        return move(items, index, index - 1)
    }

    fun moveDown(items: List<String>, uri: String): List<String> {
        val index = items.indexOf(uri)
        if (index < 0 || index >= items.lastIndex) return items.toList()
        return move(items, index, index + 1)
    }
}

object TrackSorting {
    /** Favorites are always shown alphabetically by title, then artist. */
    fun <T> favorites(
        items: List<T>,
        title: (T) -> String,
        artist: (T) -> String
    ): List<T> = items.sortedWith(
        compareBy<T>(
            { title(it).lowercase() },
            { artist(it).lowercase() }
        )
    )
}

data class PlaylistMood(
    val id: String,
    val emoji: String,
    val label: String,
    val color: Int
)

object PlaylistMoods {
    const val NONE = "none"
    val all: List<PlaylistMood> = listOf(
        PlaylistMood("romance", "💖", "Романтика", 0xFFB03060.toInt()),
        PlaylistMood("sport", "⚡", "Спорт и энергия", 0xFFFF6F00.toInt()),
        PlaylistMood("night", "🌙", "Ночь", 0xFF283593.toInt()),
        PlaylistMood("summer", "☀️", "Лето", 0xFFFFA000.toInt()),
        PlaylistMood("sad", "🌧", "Грусть", 0xFF37474F.toInt()),
        PlaylistMood("party", "🎉", "Праздник", 0xFFAD1457.toInt()),
        PlaylistMood("focus", "🎯", "Фокус и работа", 0xFF00695C.toInt()),
        PlaylistMood("road", "🚗", "Дорога", 0xFF1565C0.toInt()),
        PlaylistMood("retro", "📻", "Ретро", 0xFF6D4C41.toInt()),
        PlaylistMood("kids", "🧸", "Детям", 0xFF7B1FA2.toInt()),
        PlaylistMood("halloween", "🎃", "Хэллоуин", 0xFFE65100.toInt()),
        PlaylistMood("holiday", "❄️", "Зима и праздники", 0xFF0277BD.toInt())
    )

    fun byId(id: String?): PlaylistMood? = all.firstOrNull { it.id == id }
    fun label(id: String?): String {
        val m = byId(id) ?: return "Без настроения"
        return "${m.emoji} ${m.label}"
    }
}

object PlaylistStore {

    private const val KEY = "playlists_json"
    private const val META_KEY = "playlist_meta_json"

    private fun prefs(context: Context) =
        context.getSharedPreferences("musmusik_playlists", Context.MODE_PRIVATE)

    private fun load(context: Context): LinkedHashMap<String, MutableList<String>> {
        val map = linkedMapOf<String, MutableList<String>>()
        val json = prefs(context).getString(KEY, "{}") ?: "{}"
        try {
            val obj = JSONObject(json)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val name = keys.next()
                val arr = obj.optJSONArray(name) ?: JSONArray()
                val list = mutableListOf<String>()
                for (i in 0 until arr.length()) list.add(arr.getString(i))
                map[name] = list
            }
        } catch (e: Exception) {
            Log.w("PlaylistStore", "Failed to parse saved playlists", e)
        }
        return map
    }

    private fun save(context: Context, map: Map<String, MutableList<String>>) {
        val obj = JSONObject()
        for ((name, list) in map) obj.put(name, JSONArray(list))
        prefs(context).edit().putString(KEY, obj.toString()).apply()
    }

    private fun loadMeta(context: Context): LinkedHashMap<String, JSONObject> {
        val map = linkedMapOf<String, JSONObject>()
        val raw = prefs(context).getString(META_KEY, "{}") ?: "{}"
        try {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val name = keys.next()
                obj.optJSONObject(name)?.let { map[name] = it }
            }
        } catch (e: Exception) {
            Log.w("PlaylistStore", "Failed to parse playlist visuals", e)
        }
        return map
    }

    private fun saveMeta(context: Context, map: Map<String, JSONObject>) {
        val obj = JSONObject()
        for ((name, meta) in map) obj.put(name, meta)
        prefs(context).edit().putString(META_KEY, obj.toString()).apply()
    }

    fun names(context: Context): List<String> = load(context).keys.toList()

    fun tracks(context: Context, name: String): List<String> =
        load(context)[name] ?: emptyList()

    fun count(context: Context, name: String): Int = tracks(context, name).size

    fun create(context: Context, name: String) {
        val map = load(context)
        if (!map.containsKey(name)) {
            map[name] = mutableListOf()
            save(context, map)
        }
    }

    fun rename(context: Context, oldName: String, newName: String) {
        if (oldName == newName) return
        val map = load(context)
        val list = map.remove(oldName) ?: return
        if (map.containsKey(newName)) {
            map[newName]?.addAll(list)
        } else {
            map[newName] = list
        }
        save(context, map)
        val meta = loadMeta(context)
        val oldMeta = meta.remove(oldName)
        if (oldMeta != null) {
            meta[newName] = oldMeta
            saveMeta(context, meta)
        }
    }

    fun delete(context: Context, name: String) {
        val map = load(context)
        map.remove(name)
        save(context, map)
        val meta = loadMeta(context)
        val removedMeta = meta.remove(name)
        if (removedMeta != null) saveMeta(context, meta)
        val cover = removedMeta?.optString("cover").orEmpty()
        if (cover.isNotBlank()) {
            val stillUsed = meta.values.any { it.optString("cover") == cover }
            if (!stillUsed) try { File(cover).delete() } catch (_: Exception) {}
        }
    }

    fun addTrack(context: Context, name: String, uri: String): Boolean {
        val map = load(context)
        val list = map[name] ?: return false
        if (list.contains(uri)) return false
        list.add(uri)
        save(context, map)
        return true
    }

    fun removeTrack(context: Context, name: String, uri: String) {
        val map = load(context)
        map[name]?.remove(uri)
        save(context, map)
    }

    /** Moves a track in the playlist by [delta] positions (−1 up, +1 down). */
    fun moveTrack(context: Context, name: String, uri: String, delta: Int): Boolean {
        val map = load(context)
        val list = map[name] ?: return false
        val index = list.indexOf(uri)
        if (index < 0) return false
        val target = (index + delta).coerceIn(0, list.size - 1)
        if (target == index) return false
        val reordered = PlaylistOrder.move(list, index, target)
        map[name] = reordered.toMutableList()
        save(context, map)
        return true
    }

    fun moveTrack(context: Context, name: String, from: Int, to: Int): Boolean {
        val map = load(context)
        val list = map[name] ?: return false
        if (from !in list.indices || to !in list.indices || from == to) return false
        map[name] = PlaylistOrder.move(list, from, to).toMutableList()
        save(context, map)
        return true
    }

    // --- Covers, icons and mood settings ---

    fun mood(context: Context, name: String): String =
        loadMeta(context)[name]?.optString("mood").orEmpty().ifBlank { PlaylistMoods.NONE }

    fun setMood(context: Context, name: String, moodId: String) {
        val meta = loadMeta(context)
        val obj = meta[name] ?: JSONObject()
        obj.put("mood", moodId)
        meta[name] = obj
        saveMeta(context, meta)
    }

    fun coverPath(context: Context, name: String): String =
        loadMeta(context)[name]?.optString("cover").orEmpty()

    fun setCoverPath(context: Context, name: String, path: String) {
        val meta = loadMeta(context)
        val obj = meta[name] ?: JSONObject()
        if (path.isBlank()) obj.remove("cover") else obj.put("cover", path)
        meta[name] = obj
        saveMeta(context, meta)
    }

    fun clearCover(context: Context, name: String) {
        val meta = loadMeta(context)
        val obj = meta[name] ?: return
        obj.remove("cover")
        meta[name] = obj
        saveMeta(context, meta)
    }

    /** Saves a picked gallery image as this playlist's internal cover file. */
    fun saveCustomCover(context: Context, name: String, bytes: ByteArray): String {
        val dir = File(context.filesDir, "playlist_covers")
        if (!dir.exists()) dir.mkdirs()
        val safeName = Integer.toHexString(name.hashCode()) + "_" + System.currentTimeMillis()
        val file = File(dir, "$safeName.img")
        if (!SafeFileWriter.writeAtomic(file, bytes)) return ""
        val previous = coverPath(context, name)
        setCoverPath(context, name, file.absolutePath)
        if (previous.isNotBlank() && previous != file.absolutePath) {
            val usedElsewhere = loadMeta(context).values.any {
                it.optString("cover") == previous && it.optString("owner") != name
            }
            if (!usedElsewhere) try { File(previous).delete() } catch (_: Exception) {}
        }
        return file.absolutePath
    }
}
