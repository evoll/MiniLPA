package moe.sekiu.minilpa.android

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.headers
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import java.io.ByteArrayOutputStream
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.buildJsonObject

/** Executes LPAC's raw HTTP POST request and returns its response body as hex. */
internal class LpacHttpDriver : AutoCloseable {
    private val client = HttpClient(CIO) {
        expectSuccess = false
        install(HttpTimeout) {
            connectTimeoutMillis = REQUEST_TIMEOUT_MS
            requestTimeoutMillis = REQUEST_TIMEOUT_MS
            socketTimeoutMillis = REQUEST_TIMEOUT_MS
        }
    }

    suspend fun handle(payload: JsonObject): JsonObject {
        val url = payload["url"]?.jsonPrimitive?.contentOrNull
            ?: throw IllegalArgumentException("LPAC HTTP request has no URL")
        require(url.startsWith("https://", ignoreCase = true)) {
            "LPAC HTTP requests must use HTTPS"
        }
        val body = payload.hexBytes("tx")
        val rawHeaders = payload["headers"] as? JsonArray
            ?: throw IllegalArgumentException("LPAC HTTP request has no header list")
        require(rawHeaders.size <= MAX_HEADERS) { "LPAC HTTP request has too many headers" }

        val response = client.post(url) {
            headers {
                rawHeaders.forEach { item ->
                    val line = item.jsonPrimitive.content
                    val separator = line.indexOf(':')
                    require(separator in 1 until line.length) { "LPAC sent a malformed HTTP header" }
                    val name = line.substring(0, separator).trim()
                    val value = line.substring(separator + 1).trim()
                    require(name.matches(HEADER_NAME)) { "LPAC sent an invalid HTTP header name" }
                    append(name, value)
                }
            }
            setBody(body)
        }
        val responseBody = readBoundedBody(response.bodyAsChannel(), response.headers[HttpHeaders.ContentLength])
        return buildJsonObject {
            put("rcode", response.status.value)
            put("rx", responseBody.toHex())
        }
    }

    override fun close() = client.close()

    private suspend fun readBoundedBody(channel: ByteReadChannel, contentLength: String?): ByteArray {
        val declaredLength = contentLength?.toLongOrNull()
        require(declaredLength == null || declaredLength <= MAX_RESPONSE_BYTES) {
            "LPAC HTTP response exceeds the Android limit"
        }

        val initialCapacity = minOf(declaredLength?.toInt() ?: READ_BUFFER_BYTES, MAX_RESPONSE_BYTES)
        val output = ByteArrayOutputStream(initialCapacity)
        val buffer = ByteArray(READ_BUFFER_BYTES)
        while (true) {
            val remainingWithSentinel = MAX_RESPONSE_BYTES - output.size() + 1
            val read = channel.readAvailable(buffer, 0, minOf(buffer.size, remainingWithSentinel))
            if (read == -1) return output.toByteArray()
            if (read == 0) continue
            require(output.size() + read <= MAX_RESPONSE_BYTES) {
                "LPAC HTTP response exceeds the Android limit"
            }
            output.write(buffer, 0, read)
        }
    }

    private fun JsonObject.hexBytes(key: String): ByteArray {
        val encoded = this[key]?.jsonPrimitive?.contentOrNull
            ?: throw IllegalArgumentException("LPAC HTTP request has no $key payload")
        require(encoded.length % 2 == 0 && encoded.length <= MAX_REQUEST_BYTES * 2 &&
            encoded.all { it.digitToIntOrNull(16) != null }) {
            "LPAC HTTP request body is malformed or too large"
        }
        return ByteArray(encoded.length / 2) { index ->
            encoded.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02X".format(it.toInt() and 0xFF) }

    private companion object {
        val HEADER_NAME = Regex("[!#$%&'*+.^_`|~0-9A-Za-z-]+")
        const val MAX_HEADERS = 64
        const val MAX_REQUEST_BYTES = 16 * 1024 * 1024
        const val MAX_RESPONSE_BYTES = 16 * 1024 * 1024
        const val READ_BUFFER_BYTES = 8 * 1024
        const val REQUEST_TIMEOUT_MS = 60_000L
    }
}

/** Routes LPAC's shared stdio messages and owns both drivers for one command. */
internal class LpacAndroidRequestHandler(
    private val apdu: UsbCcidApduDriver,
    private val http: LpacHttpDriver = LpacHttpDriver(),
) : LpacProcessBridge.DriverRequestHandler, AutoCloseable {
    override suspend fun handle(type: String, payload: JsonObject): JsonObject = when (type) {
        "apdu" -> apdu.handle(type, payload)
        "http" -> http.handle(payload)
        else -> throw IllegalArgumentException("Unsupported LPAC request type")
    }

    suspend fun closeSession() = apdu.close()

    override fun close() = http.close()
}
