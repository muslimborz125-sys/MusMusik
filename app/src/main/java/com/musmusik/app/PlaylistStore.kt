package com.musmusik.app

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

object PlaylistStore {

    private const val KEY = "playlists_json"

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
    }

    fun delete(context: Context, name: String) {
        val map = load(context)
        map.remove(name)
        save(context, map)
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
}
