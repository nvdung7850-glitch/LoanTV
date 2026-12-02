package com.example.sheetplayer

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object LinkStore {
    private const val PREF = "sent_links"
    private const val KEY = "items"

    fun all(c: Context): List<Item> {
        val arr = JSONArray(c.getSharedPreferences(PREF, 0).getString(KEY, "[]"))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Item(o.optString("c"), o.optString("t"), "gửi qua LAN", o.optString("u"))
        }
    }

    fun add(c: Context, category: String, title: String, url: String) {
        val p = c.getSharedPreferences(PREF, 0)
        val arr = JSONArray(p.getString(KEY, "[]"))
        val o = JSONObject().put("c", category).put("t", title).put("u", url)
        val out = JSONArray().put(o)
        for (i in 0 until minOf(arr.length(), 49)) out.put(arr.get(i))
        p.edit().putString(KEY, out.toString()).apply()
    }

    fun remove(c: Context, url: String) {
        val p = c.getSharedPreferences(PREF, 0)
        val arr = JSONArray(p.getString(KEY, "[]"))
        val out = JSONArray()
        for (i in 0 until arr.length()) if (arr.getJSONObject(i).optString("u") != url) out.put(arr.get(i))
        p.edit().putString(KEY, out.toString()).apply()
    }
}
