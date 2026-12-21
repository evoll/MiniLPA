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

object RemoteProtocol {
    const val WEBSOCKET_PATH = "/MiniLPA/"
    const val PAIR_MARKER = 10
    const val CONNECT_TIMEOUT_MILLIS = 10_000L
    const val REQUEST_TIMEOUT_MILLIS = 15_000L

    val json = Json { ignoreUnknownKeys = true }

    fun encode(envelope: RemoteEnvelope): String = json.encodeToString(envelope)

    fun decode(message: String): RemoteEnvelope = json.decodeFromString(message)

    fun pairRequest(): RemoteEnvelope = RemoteEnvelope(
        RemoteEnvelope.Type.PAIR,
        JsonPrimitive(PAIR_MARKER)
    )

    fun executeRequest(vararg arguments: String): RemoteEnvelope = RemoteEnvelope(
        RemoteEnvelope.Type.EXECUTE,
        JsonArray(arguments.map(::JsonPrimitive))
    )
}
