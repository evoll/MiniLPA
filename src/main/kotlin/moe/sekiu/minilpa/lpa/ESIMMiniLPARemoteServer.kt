package moe.sekiu.minilpa.lpa

import io.ktor.server.cio.CIO
import io.ktor.server.engine.ApplicationEngine
import io.ktor.server.engine.embeddedServer
import io.ktor.server.application.install
import io.ktor.server.routing.routing
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import io.ktor.websocket.send
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import moe.sekiu.minilpa.json
import moe.sekiu.minilpa.model.LPACIO
import moe.sekiu.minilpa.remote.protocol.PairCredentials
import moe.sekiu.minilpa.remote.protocol.RemoteEnvelope
import moe.sekiu.minilpa.remote.protocol.RemoteProtocol

object ESIMMiniLPARemoteServer : AutoCloseable
{
    private val lock = Any()
    private val commandMutex = Mutex()
    private val secureRandom = SecureRandom()
    private val executor = LPACExecutor()
    private var engine : ApplicationEngine? = null
    private var activeToken : String? = null

    val isRunning : Boolean get() = synchronized(lock) { engine != null }

    /** Starts a loopback-only server. TLS must be terminated by a trusted reverse proxy. */
    fun start(port : Int) : String = synchronized(lock) {
        require(port in 1..65535) { "Remote server port must be between 1 and 65535" }
        check(engine == null) { "Remote server is already running" }

        val tokenBytes = ByteArray(32).also(secureRandom::nextBytes)
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes)
        val candidate = embeddedServer(CIO, host = "127.0.0.1", port = port) {
            install(WebSockets) {
                pingIntervalMillis = 20_000
                timeoutMillis = 20_000
                maxFrameSize = MAX_FRAME_SIZE
            }
            routing {
                webSocket(RemoteProtocol.WEBSOCKET_PATH) {
                    serve(token)
                }
            }
        }
        candidate.start(wait = false)
        activeToken = token
        engine = candidate
        token
    }

    fun stop()
    {
        val previous = synchronized(lock) {
            activeToken = null
            engine.also { engine = null }
        }
        previous?.stop(gracePeriodMillis = 500, timeoutMillis = 2_000)
    }

    override fun close() = stop()

    private suspend fun DefaultWebSocketServerSession.serve(expectedToken : String)
    {
        var authenticated = false
        try
        {
            for (frame in incoming)
            {
                if (frame !is Frame.Text)
                {
                    if (!authenticated) {
                        close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "Authentication required"))
                        return
                    }
                    continue
                }
                val request = try { RemoteProtocol.decode(frame.readText()) }
                catch (_ : Exception) {
                    close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "Invalid protocol message"))
                    return
                }

                if (!authenticated)
                {
                    val credentials = if (request.type == RemoteEnvelope.Type.PAIR) {
                        runCatching { RemoteProtocol.decodePairCredentials(request) }.getOrNull()
                    } else null
                    val accepted = credentials?.let { isValidCredentials(it, expectedToken) } == true
                    send(RemoteProtocol.encode(RemoteProtocol.pairResponse(request.id, accepted)))
                    if (!accepted)
                    {
                        close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Authentication failed"))
                        return
                    }
                    authenticated = true
                    continue
                }

                if (request.type != RemoteEnvelope.Type.EXECUTE)
                {
                    sendError(request.id, "Unsupported message type")
                    continue
                }

                val arguments = request.data as? JsonArray
                if (arguments == null || arguments.isEmpty() || arguments.any { it !is JsonPrimitive || !it.isString })
                {
                    sendError(request.id, "Invalid command arguments")
                    continue
                }
                val command = arguments.map { (it as JsonPrimitive).content }
                if (!isSupportedCommand(command))
                {
                    sendError(request.id, "Unsupported LPA command")
                    continue
                }

                try
                {
                    val payload = commandMutex.withLock {
                        executor.execute(*command.toTypedArray())
                    }
                    if (payload !is LPACIO.Payload.LPA) {
                        sendError(request.id, "Unsupported LPA response")
                        continue
                    }
                    val response = RemoteEnvelope(
                        RemoteEnvelope.Type.EXECUTE,
                        json.encodeToJsonElement(LPACIO(LPACIO.Type.LPA, payload)),
                        request.id
                    )
                    send(RemoteProtocol.encode(response))
                }
                catch (cancelled : CancellationException)
                {
                    throw cancelled
                }
                catch (_ : Exception)
                {
                    // LPA output and exception text may contain subscriber or activation data.
                    sendError(request.id, "Remote LPA operation failed")
                }
            }
        }
        catch (cancelled : CancellationException)
        {
            throw cancelled
        }
        catch (_ : Exception)
        {
            // Connection failures are intentionally not logged with request contents.
        }
    }

    private fun isValidCredentials(credentials : PairCredentials, expectedToken : String) : Boolean
    {
        if (credentials.protocolVersion != RemoteProtocol.PAIR_PROTOCOL_VERSION) return false
        return MessageDigest.isEqual(
            credentials.token.toByteArray(Charsets.UTF_8),
            expectedToken.toByteArray(Charsets.UTF_8)
        )
    }

    private fun isSupportedCommand(arguments : List<String>) : Boolean
    {
        if (arguments == listOf("version") || arguments == listOf("chip", "info") ||
            arguments == listOf("profile", "list") || arguments == listOf("notification", "list")) return true

        if (arguments.size == 3 && arguments[0] == "chip" && arguments[1] == "defaultsmdp") return true
        if (arguments.size == 3 && arguments[0] == "profile" &&
            arguments[1] in setOf("enable", "disable", "delete")) return true
        if (arguments.size == 4 && arguments[0] == "profile" && arguments[1] == "nickname") return true

        if (arguments.size >= 3 && arguments[0] == "notification" && arguments[1] == "remove")
            return arguments.drop(2).all { it.toIntOrNull()?.let { value -> value >= 0 } == true }

        if (arguments.size >= 3 && arguments[0] == "notification" && arguments[1] == "process")
        {
            val sequences = if (arguments.getOrNull(2) == "-r") arguments.drop(3) else arguments.drop(2)
            return sequences.isNotEmpty() && sequences.all { it.toIntOrNull()?.let { value -> value >= 0 } == true }
        }

        if (arguments.size >= 3 && arguments[0] == "profile" && arguments[1] == "download")
        {
            var index = 2
            val seenOptions = mutableSetOf<String>()
            while (index < arguments.size)
            {
                val option = arguments[index]
                if (option !in setOf("-s", "-m", "-c", "-i") || !seenOptions.add(option)) return false
                if (index + 1 >= arguments.size || arguments[index + 1].isBlank()) return false
                index += 2
            }
            return true
        }

        return false
    }

    private suspend fun DefaultWebSocketServerSession.sendError(id : String, message : String)
    {
        send(RemoteProtocol.encode(RemoteEnvelope(RemoteEnvelope.Type.ERROR, JsonPrimitive(message), id)))
    }

    private const val MAX_FRAME_SIZE = 65_536L
}
