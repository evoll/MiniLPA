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
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.sekiu.minilpa.model.ActivationCode
import moe.sekiu.minilpa.model.Notification
import moe.sekiu.minilpa.remote.protocol.RemoteEnvelope
import moe.sekiu.minilpa.remote.protocol.RemoteProtocol

internal class RemoteClient : RemoteLpaBackend {
    private val responseJson = Json { ignoreUnknownKeys = true }
    private val requestMutex = Mutex()
    private val connectionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableConnectionState = MutableStateFlow(false)
    override val connectionState = mutableConnectionState.asStateFlow()
    private val http = HttpClient(CIO) {
        install(HttpTimeout) { connectTimeoutMillis = RemoteProtocol.CONNECT_TIMEOUT_MILLIS }
        install(WebSockets) { pingIntervalMillis = 20_000 }
    }
    @Volatile private var session: DefaultClientWebSocketSession? = null
    private var closeMonitor: Job? = null
    override val isConnected: Boolean get() = session != null

    override suspend fun connect(hostInput: String, port: Int, tokenInput: String): String {
        require(port in 1..65535) { "Port must be between 1 and 65535" }
        val token = tokenInput.trim()
        require(token.isNotEmpty()) { "Enter the authentication token" }
        val host = hostInput.trim()
        require(host.isNotEmpty() && host.none { it.isWhitespace() || it in "/?#@" }) {
            "Enter a host name or IP address without a URL path"
        }
        val formattedHost = if (':' in host && !host.startsWith("[")) "[$host]" else host
        val candidate = withTimeout(RemoteProtocol.CONNECT_TIMEOUT_MILLIS) {
            http.webSocketSession("wss://$formattedHost:$port${RemoteProtocol.WEBSOCKET_PATH}")
        }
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
            return version()
        } catch (failure: Throwable) {
            if (session === candidate) disconnect() else candidate.close()
            throw failure
        }
    }

    override suspend fun version(): String = executeCommand("version").toDisplayString()

    override suspend fun readChipEid(): String = executeCommand("chip", "info")
        .jsonObject["eidValue"]?.jsonPrimitive?.content.orEmpty()

    override suspend fun listProfiles(): List<EsimProfile> = responseJson.decodeFromJsonElement(
        executeCommand("profile", "list")
    )

    override suspend fun setProfileEnabled(iccid: String, enabled: Boolean) {
        executeCommand("profile", if (enabled) "enable" else "disable", iccid)
    }

    override suspend fun deleteProfile(iccid: String) {
        executeCommand("profile", "delete", iccid)
    }

    override suspend fun setProfileNickname(iccid: String, nickname: String) {
        executeCommand("profile", "nickname", iccid, nickname)
    }

    override suspend fun downloadProfile(code: ActivationCode, confirmationCode: String?) {
        require(code.OID.isNullOrBlank()) {
            "This activation code contains an SM-DP+ OID, which the Remote backend does not support yet"
        }
        require(!code.ReqConCode || !confirmationCode.isNullOrBlank()) {
            "The activation code requires a carrier confirmation code"
        }
        val arguments = mutableListOf("profile", "download", "-s", code.SMDP)
        code.MatchingID.takeIf(String::isNotBlank)?.let { arguments.addAll(listOf("-m", it)) }
        confirmationCode?.takeIf(String::isNotBlank)?.let { arguments.addAll(listOf("-c", it.trim())) }
        executeCommand(*arguments.toTypedArray())
    }

    override suspend fun listNotifications(): List<Notification> = responseJson.decodeFromJsonElement(
        executeCommand("notification", "list")
    )

    override suspend fun processNotification(sequence: Int) {
        executeCommand("notification", "process", sequence.toString())
    }

    override suspend fun removeNotification(sequence: Int) {
        executeCommand("notification", "remove", sequence.toString())
    }

    private suspend fun executeCommand(vararg args: String): JsonElement = requestMutex.withLock {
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

    override fun disconnect() {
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
