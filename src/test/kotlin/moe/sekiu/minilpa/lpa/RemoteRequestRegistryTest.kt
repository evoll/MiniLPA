package moe.sekiu.minilpa.lpa

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import moe.sekiu.minilpa.model.LPACIO

class RemoteRequestRegistryTest
{
    @Test
    fun responseCanArriveImmediatelyAfterRegistration() = runBlocking {
        val registry = RemoteRequestRegistry()
        val id = UUID.randomUUID().toString()
        val request = registry.register(id)
        val response = LPACIO(LPACIO.Type.LPA, LPACIO.Payload.LPA(0, "OK", JsonNull))

        assertTrue(registry.complete(id, response))
        assertEquals(response, request.await())
    }

    @Test
    fun remoteErrorFailsOnlyTheMatchingRequest()
    {
        val registry = RemoteRequestRegistry()
        val failedId = UUID.randomUUID().toString()
        val otherId = UUID.randomUUID().toString()
        val failedRequest = registry.register(failedId)
        val otherRequest = registry.register(otherId)
        val error = RemoteLPAErrorException(JsonNull)

        assertTrue(registry.fail(failedId, error))
        assertFalse(registry.fail(UUID.randomUUID().toString(), error))
        val thrown = assertFailsWith<RemoteLPAErrorException> { runBlocking { failedRequest.await() } }
        assertSame(error, thrown)

        val response = LPACIO(LPACIO.Type.LPA, LPACIO.Payload.LPA(0, "OK", JsonNull))
        assertTrue(registry.complete(otherId, response))
        assertEquals(response, runBlocking { otherRequest.await() })
    }

    @Test
    fun closedRegistryFailsPendingAndRejectsNewRequests()
    {
        val registry = RemoteRequestRegistry()
        val request = registry.register(UUID.randomUUID().toString())
        val cause = IllegalStateException("connection closed")

        registry.failAll(cause)

        val thrown = assertFailsWith<IllegalStateException> { runBlocking { request.await() } }
        assertEquals(cause.message, thrown.message)
        assertFailsWith<IllegalStateException> { registry.register(UUID.randomUUID().toString()) }
    }
}
