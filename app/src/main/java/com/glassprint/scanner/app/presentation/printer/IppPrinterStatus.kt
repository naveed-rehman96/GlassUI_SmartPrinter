package com.glassprint.scanner.app.presentation.printer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Read-only Get-Printer-Attributes query, kept separate from [IppClient] so the
 * print-job path stays untouched. Reports whether the printer is ready for a job.
 */
object IppPrinterStatus {

    private const val OP_GET_PRINTER_ATTRIBUTES = 0x000B
    private const val STATE_STOPPED = 5

    data class Status(val isAcceptingJobs: Boolean, val isStopped: Boolean) {
        val isReady: Boolean get() = isAcceptingJobs && !isStopped
    }

    /** Returns null when the printer did not answer the query in a way we understand. */
    suspend fun query(host: String, port: Int): Status? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL("http://$host:$port/ipp/print").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/ipp")
                setRequestProperty("Connection", "close")
                doOutput = true
                connectTimeout = 3_000
                readTimeout = 5_000
            }
            try {
                conn.outputStream.use { it.write(buildRequest(host, port)) }
                if (conn.responseCode !in 200..299) return@runCatching null
                parse(conn.inputStream.readBytes())
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun parse(body: ByteArray): Status? {
        if (body.size < 8) return null
        val statusCode = ((body[2].toInt() and 0xFF) shl 8) or (body[3].toInt() and 0xFF)
        if (statusCode >= 0x0400) return null

        var accepting = true
        var stopped = false
        var i = 8
        while (i < body.size) {
            val tag = body[i].toInt() and 0xFF
            if (tag == 0x03) break
            if (tag in 0x01..0x0F) { i++; continue }
            if (i + 3 > body.size) break
            val nameLen = ((body[i + 1].toInt() and 0xFF) shl 8) or (body[i + 2].toInt() and 0xFF)
            val nameEnd = i + 3 + nameLen
            if (nameEnd + 2 > body.size) break
            val name = String(body, i + 3, nameLen, Charsets.US_ASCII)
            val valueLen = ((body[nameEnd].toInt() and 0xFF) shl 8) or (body[nameEnd + 1].toInt() and 0xFF)
            val valueEnd = nameEnd + 2 + valueLen
            if (valueEnd > body.size) break
            val vs = nameEnd + 2
            when {
                name == "printer-is-accepting-jobs" && valueLen == 1 -> accepting = body[vs].toInt() != 0
                name == "printer-state" && valueLen == 4 -> stopped = body[vs + 3].toInt() == STATE_STOPPED
            }
            i = valueEnd
        }
        return Status(accepting, stopped)
    }

    private fun buildRequest(host: String, port: Int): ByteArray {
        val buf = ByteArrayOutputStream()
        val w = DataOutputStream(buf)
        w.writeShort(0x0200)
        w.writeShort(OP_GET_PRINTER_ATTRIBUTES)
        w.writeInt(1)
        w.writeByte(0x01)
        attr(w, 0x47, "attributes-charset", "utf-8")
        attr(w, 0x48, "attributes-natural-language", "en")
        attr(w, 0x45, "printer-uri", "ipp://$host:$port/ipp/print")
        attr(w, 0x44, "requested-attributes", "printer-state")
        attr(w, 0x44, "", "printer-is-accepting-jobs")
        w.writeByte(0x03)
        w.flush()
        return buf.toByteArray()
    }

    private fun attr(w: DataOutputStream, tag: Int, name: String, value: String) {
        val n = name.toByteArray(Charsets.US_ASCII)
        val v = value.toByteArray(Charsets.UTF_8)
        w.writeByte(tag)
        w.writeShort(n.size)
        w.write(n)
        w.writeShort(v.size)
        w.write(v)
    }
}
