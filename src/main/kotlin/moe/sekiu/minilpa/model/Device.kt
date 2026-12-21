package moe.sekiu.minilpa.model

import kotlinx.serialization.Serializable

sealed interface Device

@Serializable
data class Driver(val env : String, val name : String) : Device
{
    override fun toString() : String = name
}

data class RemoteCard(val host : String, val port : Int) : Device
{
    init
    {
        require(host.isNotBlank()) { "Remote LPA host must not be blank" }
        require(port in 1..65535) { "Remote LPA port must be between 1 and 65535" }
    }

    override fun toString() : String = "$host:$port"
}
