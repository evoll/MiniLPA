package moe.sekiu.minilpa.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RemoteCardTest
{
    @Test
    fun acceptsValidRemoteEndpoint()
    {
        assertEquals("wss://remote.example:8080", RemoteCard("remote.example", 8080).toString())
    }

    @Test
    fun rejectsBlankHost()
    {
        assertFailsWith<IllegalArgumentException> { RemoteCard("  ", 8080) }
        assertFailsWith<IllegalArgumentException> { RemoteCard("example.com/path", 8080) }
    }

    @Test
    fun rejectsInvalidPort()
    {
        assertFailsWith<IllegalArgumentException> { RemoteCard("localhost", 0) }
        assertFailsWith<IllegalArgumentException> { RemoteCard("localhost", 65536) }
    }

    @Test
    fun buildsWebSocketUrlForSecureAndLocalEndpoints()
    {
        assertEquals("wss://remote.example:8080/MiniLPA/", RemoteCard("remote.example", 8080).webSocketUrl)
        assertEquals("ws://127.0.0.1:8081/MiniLPA/", RemoteCard("127.0.0.1", 8081, useTls = false).webSocketUrl)
        assertEquals("wss://[::1]:8080/MiniLPA/", RemoteCard("::1", 8080).webSocketUrl)
    }
}
