package com.textiee.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class LocalPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("textiee_local_prefs", Context.MODE_PRIVATE)

    fun pinned(): Set<String> = prefs.getStringSet("pinned", emptySet()) ?: emptySet()
    fun togglePin(id: String) {
        val next = pinned().toMutableSet()
        if (!next.add(id)) next.remove(id)
        prefs.edit().putStringSet("pinned", next).apply()
    }
    fun isPinned(id: String) = id in pinned()

    fun addCall(entry: CallLogEntry) {
        val arr = JSONArray(prefs.getString("calls", "[]"))
        arr.put(JSONObject().apply {
            put("id", entry.id)
            put("peerId", entry.peerId)
            put("name", entry.name)
            put("outgoing", entry.outgoing)
            put("mode", entry.mode)
            put("time", entry.time)
            put("status", entry.status)
        })
        // keep last 50
        val trimmed = JSONArray()
        val start = (arr.length() - 50).coerceAtLeast(0)
        for (i in start until arr.length()) trimmed.put(arr.get(i))
        prefs.edit().putString("calls", trimmed.toString()).apply()
    }

    fun calls(): List<CallLogEntry> {
        val arr = JSONArray(prefs.getString("calls", "[]"))
        val out = mutableListOf<CallLogEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out += CallLogEntry(
                id = o.optString("id"),
                peerId = o.optString("peerId"),
                name = o.optString("name"),
                outgoing = o.optBoolean("outgoing"),
                mode = o.optString("mode"),
                time = o.optLong("time"),
                status = o.optString("status"),
            )
        }
        return out.reversed()
    }
}

data class CallLogEntry(
    val id: String,
    val peerId: String,
    val name: String,
    val outgoing: Boolean,
    val mode: String,
    val time: Long,
    val status: String,
)
