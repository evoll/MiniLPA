package moe.sekiu.minilpa.remote.protocol

import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement

@Serializable
data class RemoteEnvelope(
    val type: Type,
    val data: JsonElement,
    val id: String = UUID.randomUUID().toString()
) {
    @Serializable
    enum class Type {
        @SerialName("pair") PAIR,
        @SerialName("execute") EXECUTE,
        @SerialName("error") ERROR
    }
}

@Serializable
data class PairCredentials(val protocolVersion: Int, val token: String)

@Serializable
data class PairResult(val protocolVersion: Int, val authenticated: Boolean)

object RemoteProtocol {
    const val WEBSOCKET_PATH = "/MiniLPA/"
    const val PAIR_PROTOCOL_VERSION = 1
    const val CONNECT_TIMEOUT_MILLIS = 10_000L
    const val REQUEST_TIMEOUT_MILLIS = 15_000L
    const val MAX_FRAME_SIZE_BYTES = 65_536L

    val json = Json { ignoreUnknownKeys = true }
    private val messageIdPattern = Regex(
        "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"
    )

    fun encode(envelope: RemoteEnvelope): String {
        require(messageIdPattern.matches(envelope.id)) { "Protocol message id must be a UUID" }
        return json.encodeToString(envelope)
    }

    fun decode(message: String): RemoteEnvelope {
        val parsed = json.parseToJsonElement(message)
        val rawId = (parsed as? JsonObject)?.get("id") as? JsonPrimitive
            ?: throw IllegalArgumentException("Protocol message must include an id")
        require(rawId.isString && messageIdPattern.matches(rawId.content)) {
            "Protocol message id must be a UUID"
        }
        return json.decodeFromJsonElement<RemoteEnvelope>(parsed)
    }

    fun pairRequest(token: String): RemoteEnvelope = RemoteEnvelope(
        RemoteEnvelope.Type.PAIR,
        json.encodeToJsonElement(PairCredentials(PAIR_PROTOCOL_VERSION, token))
    )

    fun decodePairCredentials(envelope: RemoteEnvelope): PairCredentials {
        require(envelope.type == RemoteEnvelope.Type.PAIR) { "Expected a pairing request" }
        return json.decodeFromJsonElement(envelope.data)
    }

    fun decodeExecuteArguments(envelope: RemoteEnvelope): List<String> {
        require(envelope.type == RemoteEnvelope.Type.EXECUTE) { "Expected an execute request" }
        val arguments = envelope.data as? JsonArray
            ?: throw IllegalArgumentException("Execute data must be an array of strings")
        require(arguments.isNotEmpty() && arguments.all { it is JsonPrimitive && it.isString }) {
            "Execute data must contain at least one string argument"
        }
        return arguments.map { (it as JsonPrimitive).content }
    }

    fun pairResponse(requestId: String, authenticated: Boolean): RemoteEnvelope = RemoteEnvelope(
        RemoteEnvelope.Type.PAIR,
        json.encodeToJsonElement(PairResult(PAIR_PROTOCOL_VERSION, authenticated)),
        requestId
    )

    fun isAcceptedPairResponse(envelope: RemoteEnvelope): Boolean =
        envelope.type == RemoteEnvelope.Type.PAIR &&
            runCatching { json.decodeFromJsonElement<PairResult>(envelope.data) }
                .getOrNull()?.let { it.protocolVersion == PAIR_PROTOCOL_VERSION && it.authenticated } == true

    fun executeRequest(vararg arguments: String): RemoteEnvelope {
        require(arguments.isNotEmpty()) { "An execute request must contain at least one argument" }
        return RemoteEnvelope(RemoteEnvelope.Type.EXECUTE, JsonArray(arguments.map(::JsonPrimitive)))
    }
}
