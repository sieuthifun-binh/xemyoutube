package vn.canhan.xemtrenxe

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray

object Library {
    private lateinit var prefs: SharedPreferences

    val favorites = MutableStateFlow<List<Video>>(emptyList())
    val history = MutableStateFlow<List<Video>>(emptyList())

    fun load(context: Context) {
        prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE)
        favorites.value = read("favorites")
        history.value = read("history")
    }

    fun isFavorite(id: String): Boolean = favorites.value.any { it.id == id }

    fun toggleFavorite(v: Video) {
        favorites.value = if (isFavorite(v.id)) {
            favorites.value.filterNot { it.id == v.id }
        } else {
            listOf(v) + favorites.value
        }
        write("favorites", favorites.value)
    }

    fun addHistory(v: Video) {
        history.value = (listOf(v) + history.value.filterNot { it.id == v.id }).take(100)
        write("history", history.value)
    }

    private fun read(key: String): List<Video> = runCatching {
        val arr = JSONArray(prefs.getString(key, "[]"))
        List(arr.length()) { i -> Video.fromJson(arr.getJSONObject(i)) }
    }.getOrDefault(emptyList())

    private fun write(key: String, list: List<Video>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(key, arr.toString()).apply()
    }
}
