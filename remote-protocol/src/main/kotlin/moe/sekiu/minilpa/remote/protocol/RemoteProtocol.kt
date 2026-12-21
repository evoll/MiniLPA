package moe.sekiu.minilpa.remote.protocol

import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.decodeFromString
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

    val json = Json { ignoreUnknownKeys = true }

    fun encode(envelope: RemoteEnvelope): String = json.encodeToString(envelope)

    fun decode(message: String): RemoteEnvelope = json.decodeFromString(message)

    fun pairRequest(token: String): RemoteEnvelope = RemoteEnvelope(
        RemoteEnvelope.Type.PAIR,
        json.encodeToJsonElement(PairCredentials(PAIR_PROTOCOL_VERSION, token))
    )

    fun decodePairCredentials(envelope: RemoteEnvelope): PairCredentials {
        require(envelope.type == RemoteEnvelope.Type.PAIR) { "Expected a pairing request" }
        return json.decodeFromJsonElement(envelope.data)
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

    fun executeRequest(vararg arguments: String): RemoteEnvelope = RemoteEnvelope(
        RemoteEnvelope.Type.EXECUTE,
        JsonArray(arguments.map(::JsonPrimitive))
    )
}
