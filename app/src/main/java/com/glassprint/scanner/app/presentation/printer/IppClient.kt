package com.glassprint.scanner.app.presentation.printer

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

object IppClient {

    private const val TAG = "IppClient"

    suspend fun isReachable(host: String, port: Int, timeoutMs: Int = 3000): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs) }
                true
            }.getOrDefault(false)
        }

    suspend fun printImage(
        host: String,
        port: Int,
        imageBytes: ByteArray,
        mimeType: String = "image/jpeg"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val ippHeader = buildIppHeader(host, port, mimeType)
            val conn = (URL("http://$host:$port/ipp/print").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/ipp")
                setRequestProperty("Connection", "close")
                doOutput = true
                connectTimeout = 5_000
                readTimeout = 20_000
            }

            conn.outputStream.use { out ->
                out.write(ippHeader)
                out.write(imageBytes)
            }

            val httpCode = conn.responseCode
            val responseBody = runCatching {
                (if (httpCode in 200..299) conn.inputStream else conn.errorStream)
                    ?.readBytes()
            }.getOrNull()
            conn.disconnect()

            Log.d(TAG, "HTTP $httpCode — body ${responseBody?.size ?: 0} bytes")

            if (httpCode !in 200..299) {
                throw Exception("HTTP $httpCode from printer")
            }

            if (responseBody != null && responseBody.size >= 4) {
                val (ippStatus, message) = parseIppResponse(responseBody)
                Log.d(TAG, "IPP status 0x${ippStatus.toString(16).uppercase()}: $message")
                // IPP status codes >= 0x0400 are client/server errors
                if (ippStatus >= 0x0400) {
                    throw Exception("Printer rejected job — $message")
                }
            }
        }
    }

    private fun parseIppResponse(body: ByteArray): Pair<Int, String> {
        // IPP response: [2] version, [2] status-code, [4] request-id, then attributes
        val statusCode = ((body[2].toInt() and 0xFF) shl 8) or (body[3].toInt() and 0xFF)
        val statusName = ippStatusName(statusCode)

        // Walk attributes to find "status-message"
        var statusMessage = ""
        var i = 8
        while (i < body.size) {
            val tag = body[i].toInt() and 0xFF
            if (tag == 0x03) break                  // end-of-attributes-tag
            if (tag in 0x01..0x0F) { i++; continue } // group tag, not an attribute

            if (i + 5 > body.size) break
            val nameLen = ((body[i + 1].toInt() and 0xFF) shl 8) or (body[i + 2].toInt() and 0xFF)
            val nameEnd = i + 3 + nameLen
            if (nameEnd + 2 > body.size) break
            val name = String(body, i + 3, nameLen, Charsets.US_ASCII)
            val valueLen = ((body[nameEnd].toInt() and 0xFF) shl 8) or (body[nameEnd + 1].toInt() and 0xFF)
            val valueEnd = nameEnd + 2 + valueLen
            if (valueEnd > body.size) break
            if (name == "status-message") {
                statusMessage = String(body, nameEnd + 2, valueLen, Charsets.UTF_8)
            }
            i = valueEnd
        }

        val display = if (statusMessage.isNotBlank()) "$statusName — \"$statusMessage\"" else statusName
        return Pair(statusCode, display)
    }

    private fun ippStatusName(code: Int): String = when (code) {
        0x0000 -> "successful-ok"
        0x0001 -> "successful-ok-ignored-or-substituted-attributes"
        0x0002 -> "successful-ok-conflicting-attributes"
        0x0400 -> "client-error-bad-request"
        0x0401 -> "client-error-forbidden"
        0x0403 -> "client-error-not-authorized"
        0x0404 -> "client-error-not-possible"
        0x0406 -> "client-error-not-found"
        0x040A -> "client-error-document-format-not-supported"
        0x040B -> "client-error-attributes-or-values-not-supported"
        0x040D -> "client-error-charset-not-supported"
        0x0411 -> "client-error-document-format-error"
        0x0500 -> "server-error-internal-error"
        0x0501 -> "server-error-operation-not-supported"
        0x0502 -> "server-error-service-unavailable"
        0x0503 -> "server-error-version-not-supported"
        0x0504 -> "server-error-device-error"
        0x0506 -> "server-error-not-accepting-jobs"
        0x0507 -> "server-error-busy"
        else   -> "ipp-status-0x${code.toString(16).uppercase()}"
    }

    private fun buildIppHeader(host: String, port: Int, mimeType: String): ByteArray {
        val buf = ByteArrayOutputStream()
        val w = DataOutputStream(buf)
        w.writeShort(0x0200)        // IPP 2.0
        w.writeShort(0x0002)        // Print-Job operation
        w.writeInt(1)               // request-id
        w.writeByte(0x01)           // operation-attributes-tag
        ippAttr(w, 0x47, "attributes-charset", "utf-8")
        ippAttr(w, 0x48, "attributes-natural-language", "en")
        ippAttr(w, 0x45, "printer-uri", "ipp://$host:$port/ipp/print")
        ippAttr(w, 0x42, "requesting-user-name", "Android")
        ippAttr(w, 0x42, "job-name", "Print Job")
        ippAttr(w, 0x49, "document-format", mimeType)
        w.writeByte(0x03)           // end-of-attributes-tag
        w.flush()
        return buf.toByteArray()
    }

    private fun ippAttr(w: DataOutputStream, tag: Int, name: String, value: String) {
        val n = name.toByteArray(Charsets.US_ASCII)
        val v = value.toByteArray(Charsets.UTF_8)
        w.writeByte(tag)
        w.writeShort(n.size)
        w.write(n)
        w.writeShort(v.size)
        w.write(v)
    }
}
