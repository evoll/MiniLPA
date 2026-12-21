package moe.sekiu.minilpa.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RemoteCardTest
{
    @Test
    fun acceptsValidRemoteEndpoint()
    {
        assertEquals("remote.example:8080", RemoteCard("remote.example", 8080).toString())
    }

    @Test
    fun rejectsBlankHost()
    {
        assertFailsWith<IllegalArgumentException> { RemoteCard("  ", 8080) }
    }

    @Test
    fun rejectsInvalidPort()
    {
        assertFailsWith<IllegalArgumentException> { RemoteCard("localhost", 0) }
        assertFailsWith<IllegalArgumentException> { RemoteCard("localhost", 65536) }
    }
}
