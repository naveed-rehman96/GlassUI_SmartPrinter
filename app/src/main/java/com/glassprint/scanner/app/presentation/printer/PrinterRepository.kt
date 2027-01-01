package com.glassprint.scanner.app.presentation.printer

import android.content.Context

object PrinterRepository {

    private const val PREFS = "printer_prefs"
    private const val KEY_NAME = "printer_name"
    private const val KEY_HOST = "printer_host"
    private const val KEY_PORT = "printer_port"

    fun save(context: Context, printer: PrinterInfo) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_NAME, printer.name)
            .putString(KEY_HOST, printer.host)
            .putInt(KEY_PORT, printer.port)
            .apply()
    }

    fun load(context: Context): PrinterInfo? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val host = prefs.getString(KEY_HOST, null) ?: return null
        val name = prefs.getString(KEY_NAME, null) ?: return null
        val port = prefs.getInt(KEY_PORT, 631)
        return PrinterInfo(name, host, port)
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
