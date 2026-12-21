package moe.sekiu.minilpa.android

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.http.URLProtocol
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.close
import io.ktor.websocket.outgoing
import io.ktor.websocket.incoming
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.cancel
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

internal class RemoteClient : AutoCloseable {
    private val json = Json { ignoreUnknownKeys = true }
    private val requestMutex = Mutex()
    private val http = HttpClient(CIO) {
        install(HttpTimeout) { connectTimeoutMillis = 10_000 }
        install(WebSockets) { pingIntervalMillis = 20_000 }
    }
    private var session: WebSocketSession? = null
    val isConnected: Boolean get() = session != null

    suspend fun connect(hostInput: String, port: Int): String {
        require(port in 1..65535) { "Port must be between 1 and 65535" }
        val host = hostInput.trim()
        require(host.isNotEmpty() && host.none { it.isWhitespace() || it in "/?#@" }) {
            "Enter a host name or IP address without a URL path"
        }
        val formattedHost = if (':' in host && !host.startsWith("[")) "[$host]" else host
        val candidate = http.webSocketSession {
            url {
                protocol = URLProtocol.WSS
                this.host = formattedHost.removeSurrounding("[", "]")
                this.port = port
                encodedPath = "/MiniLPA/"
            }
        }
        try {
            candidate.outgoing.send(Frame.Text(json.encodeToString(Envelope("pair", JsonPrimitive(10)))))
            val old = session
            session = candidate
            old?.close()
            return command("version").toDisplayString()
        } catch (failure: Throwable) {
            candidate.close()
            session = null
            throw failure
        }
    }

    suspend fun command(vararg args: String): JsonElement = requestMutex.withLock {
        val active = session ?: error("Not connected")
        val requestId = UUID.randomUUID().toString()
        try {
            active.outgoing.send(Frame.Text(json.encodeToString(Envelope("execute", json.encodeToJsonElement(args.toList()), requestId))))
            withTimeout(15_000) {
                while (true) {
                    val frame = active.incoming.receive()
                    if (frame !is Frame.Text) continue
                    val response = json.decodeFromString<Envelope>(frame.readText())
                    if (response.type == "error" && response.id == requestId) {
                        throw RemoteOperationException(response.data.toString())
                    }
                    if (response.type == "execute" && response.id == requestId) {
                        val payload = response.data.jsonObject["payload"]?.jsonObject
                        val code = payload?.get("code")?.jsonPrimitive?.content
                        if (code != null && code != "0") {
                            throw RemoteOperationException(payload["message"]?.jsonPrimitive?.content ?: "Remote operation failed ($code)")
                        }
                        return@withTimeout payload?.get("data")
                            ?: response.data
                    }
                }
                @Suppress("UNREACHABLE_CODE") error("No response")
            }
        } catch (failure: Throwable) {
            if (failure !is RemoteOperationException && session === active) disconnect()
            throw failure
        }
    }

    fun disconnect() {
        session?.cancel()
        session = null
    }

    override fun close() {
        disconnect()
        http.close()
    }

    fun JsonElement.toDisplayString(): String = when (this) {
        is JsonPrimitive -> content
        else -> toString()
    }

    private class RemoteOperationException(message: String) : IllegalStateException(message)

    @Serializable
    private data class Envelope(val type: String, val data: JsonElement, val id: String = UUID.randomUUID().toString())
}
