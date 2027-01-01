package com.glassprint.scanner.app.presentation.print

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class PrintRecord(
    val id: Long,
    val documentName: String,
    val printerName: String,
    val pages: Int,
    val copies: Int,
    val timestamp: Long,
    val success: Boolean,
    val filePath: String
)

/** Last [MAX_ENTRIES] print jobs, stored as JSON in SharedPreferences (newest first). */
object PrintHistoryStore {
    private const val PREFS = "print_history"
    private const val KEY = "records"
    private const val MAX_ENTRIES = 50

    fun all(context: Context): List<PrintRecord> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                PrintRecord(
                    id = o.getLong("id"),
                    documentName = o.getString("doc"),
                    printerName = o.getString("printer"),
                    pages = o.getInt("pages"),
                    copies = o.getInt("copies"),
                    timestamp = o.getLong("time"),
                    success = o.getBoolean("ok"),
                    filePath = o.optString("path")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun add(context: Context, record: PrintRecord) {
        val list = (listOf(record) + all(context)).take(MAX_ENTRIES)
        write(context, list)
    }

    fun clear(context: Context) = write(context, emptyList())

    private fun write(context: Context, list: List<PrintRecord>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id); put("doc", it.documentName); put("printer", it.printerName)
                put("pages", it.pages); put("copies", it.copies); put("time", it.timestamp)
                put("ok", it.success); put("path", it.filePath)
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }
}
