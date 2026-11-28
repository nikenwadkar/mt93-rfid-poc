package com.example.mt93rfidpoc.network

import com.example.mt93rfidpoc.data.ScanEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class ApiResult(
    val success: Boolean,
    val statusCode: Int,
    val message: String
)

object ScanApiClient {

    private const val CONNECT_TIMEOUT_MS = 10000
    private const val READ_TIMEOUT_MS = 10000

    /**
     * Sends a single ScanEntity to POST {baseUrl}/api/scans with JSON payload:
     * {
     *   "epc": "E200001234567890",
     *   "timestamp": "2026-11-28T11:40:00",
     *   "deviceId": "MT93-001",
     *   "type": "Box"
     * }
     */
    suspend fun postScan(baseUrl: String, scan: ScanEntity): ApiResult = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trim().trimEnd('/')
        val endpoint = "$cleanBase/api/scans"
        var connection: HttpURLConnection? = null

        try {
            val url = URL(endpoint)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
            }

            val payload = JSONObject().apply {
                put("epc", scan.epc)
                put("timestamp", scan.timestamp)
                put("deviceId", scan.deviceId)
                put("type", scan.type)
            }

            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { reader ->
                    reader.readText()
                }
            }.orEmpty()

            if (code in 200..299) {
                ApiResult(success = true, statusCode = code, message = "Synced")
            } else {
                ApiResult(success = false, statusCode = code, message = "HTTP $code: $body")
            }
        } catch (e: Exception) {
            ApiResult(
                success = false,
                statusCode = -1,
                message = e.message ?: "Network error"
            )
        } finally {
            connection?.disconnect()
        }
    }
}
