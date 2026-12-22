package moe.sekiu.minilpa.android

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import moe.sekiu.minilpa.remote.protocol.RemoteEnvelope
import moe.sekiu.minilpa.remote.protocol.RemoteProtocol
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal class RemoteClient : AutoCloseable {
    private val requestMutex = Mutex()
    private val connectionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableConnectionState = MutableStateFlow(false)
    val connectionState = mutableConnectionState.asStateFlow()
    private val http = HttpClient(CIO) {
        install(HttpTimeout) { connectTimeoutMillis = RemoteProtocol.CONNECT_TIMEOUT_MILLIS }
        install(WebSockets) { pingIntervalMillis = 20_000 }
    }
    @Volatile private var session: DefaultClientWebSocketSession? = null
    private var closeMonitor: Job? = null
    val isConnected: Boolean get() = session != null

    suspend fun connect(hostInput: String, port: Int, tokenInput: String): String {
        require(port in 1..65535) { "Port must be between 1 and 65535" }
        val token = tokenInput.trim()
        require(token.isNotEmpty()) { "Enter the authentication token" }
        val host = hostInput.trim()
        require(host.isNotEmpty() && host.none { it.isWhitespace() || it in "/?#@" }) {
            "Enter a host name or IP address without a URL path"
        }
        val formattedHost = if (':' in host && !host.startsWith("[")) "[$host]" else host
        val candidate = http.webSocketSession("wss://$formattedHost:$port${RemoteProtocol.WEBSOCKET_PATH}")
        try {
            val pairRequest = RemoteProtocol.pairRequest(token)
            candidate.outgoing.send(Frame.Text(RemoteProtocol.encode(pairRequest)))
            val accepted = withTimeout(RemoteProtocol.REQUEST_TIMEOUT_MILLIS) {
                while (true) {
                    val frame = candidate.incoming.receive()
                    if (frame !is Frame.Text) continue
                    val response = RemoteProtocol.decode(frame.readText())
                    if (response.id != pairRequest.id) continue
                    if (response.type == RemoteEnvelope.Type.ERROR) return@withTimeout false
                    if (response.type == RemoteEnvelope.Type.PAIR) {
                        return@withTimeout RemoteProtocol.isAcceptedPairResponse(response)
                    }
                }
                @Suppress("UNREACHABLE_CODE") false
            }
            check(accepted) { "Remote LPA rejected authentication" }
            val old = session
            session = candidate
            mutableConnectionState.value = true
            closeMonitor?.cancel()
            closeMonitor = connectionScope.launch {
                candidate.closeReason.await()
                if (session === candidate) {
                    session = null
                    mutableConnectionState.value = false
                }
            }
            old?.close()
            return command("version").toDisplayString()
        } catch (failure: Throwable) {
            if (session === candidate) disconnect() else candidate.close()
            throw failure
        }
    }

    suspend fun command(vararg args: String): JsonElement = requestMutex.withLock {
        val active = session ?: error("Not connected")
        val request = RemoteProtocol.executeRequest(*args)
        try {
            active.outgoing.send(Frame.Text(RemoteProtocol.encode(request)))
            withTimeout(RemoteProtocol.REQUEST_TIMEOUT_MILLIS) {
                while (true) {
                    val frame = active.incoming.receive()
                    if (frame !is Frame.Text) continue
                    val response = RemoteProtocol.decode(frame.readText())
                    if (response.type == RemoteEnvelope.Type.ERROR && response.id == request.id) {
                        throw RemoteOperationException(response.data.toString())
                    }
                    if (response.type == RemoteEnvelope.Type.EXECUTE && response.id == request.id) {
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
        closeMonitor?.cancel()
        closeMonitor = null
        session?.cancel()
        session = null
        mutableConnectionState.value = false
    }

    override fun close() {
        disconnect()
        connectionScope.cancel()
        http.close()
    }

    fun JsonElement.toDisplayString(): String = when (this) {
        is JsonPrimitive -> content
        else -> toString()
    }

    private class RemoteOperationException(message: String) : IllegalStateException(message)

}
