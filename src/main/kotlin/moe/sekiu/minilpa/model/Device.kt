package moe.sekiu.minilpa.model

import moe.sekiu.minilpa.remote.protocol.RemoteProtocol

import kotlinx.serialization.Serializable

sealed interface Device

@Serializable
data class Driver(val env : String, val name : String) : Device
{
    override fun toString() : String = name
}

data class RemoteCard(val host : String, val port : Int, val useTls : Boolean = true, val token : String = "") : Device
{
    init
    {
        require(host.isNotBlank()) { "Remote LPA host must not be blank" }
        require(host == host.trim() && host.none { it.isWhitespace() || it in "/?#@" }) { "Remote LPA host must not contain URL paths or whitespace" }
        require(port in 1..65535) { "Remote LPA port must be between 1 and 65535" }
    }

    private val formattedHost : String
        get() = if (':' in host && !host.startsWith("[")) "[$host]" else host

    override fun toString() : String = "${if (useTls) "wss" else "ws"}://$formattedHost:$port"

    val webSocketUrl : String
        get()
        {
            return "${if (useTls) "wss" else "ws"}://$formattedHost:$port${RemoteProtocol.WEBSOCKET_PATH}"
        }
}
