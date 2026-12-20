package moe.sekiu.minilpa.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.jsonPrimitive

class LPACJsonTest
{
    private val codec = Json { ignoreUnknownKeys = true }

    @Test
    fun successfulResponse()
    {
        val response = codec.decodeFromString<LPACIO>(
            """{"type":"lpa","payload":{"code":0,"message":"success","data":"test","extra":true}}"""
        )
        assertEquals(LPACIO.Type.LPA, response.type)
        assertTrue(response.payload.lpa.isSuccess())
        assertEquals("test", response.payload.lpa.data.jsonPrimitive.content)
    }

    @Test
    fun failedResponse()
    {
        val response = codec.decodeFromString<LPACIO>(
            """{"type":"lpa","payload":{"code":1,"message":"error","data":null}}"""
        )
        assertFalse(response.payload.lpa.isSuccess())
    }

    @Test
    fun progressResponse()
    {
        val response = codec.decodeFromString<LPACIO>(
            """{"type":"progress","payload":{"code":0,"message":"progress","data":null}}"""
        )
        assertEquals(LPACIO.Type.PROGRESS, response.type)
    }

    @Test
    fun driverResponse()
    {
        val response = codec.decodeFromString<LPACIO>(
            """{"type":"driver","payload":{"env":"LPAC_APDU_PCSC_DRV_IFID","data":[]}}"""
        )
        assertEquals(LPACIO.Type.DRIVER, response.type)
        assertEquals("LPAC_APDU_PCSC_DRV_IFID", response.payload.driver.env)
    }

    @Test
    fun apduRequestRoundTrips()
    {
        val request = LPACIO(LPACIO.Type.APDU, LPACIO.Payload.ApduOut("get-info", "test"))
        val encoded = codec.encodeToString(request)
        assertEquals(request, codec.decodeFromString<LPACIO>(encoded))
    }

    @Test
    fun malformedResponseIsRejected()
    {
        assertFailsWith<SerializationException> { codec.decodeFromString<LPACIO>("{") }
    }

    @Test
    fun missingPayloadIsRejected()
    {
        assertFailsWith<SerializationException> { codec.decodeFromString<LPACIO>("""{"type":"lpa"}""") }
    }

    @Test
    fun knownUnknownProfileClass()
    {
        assertEquals(Profile.Class.UNKNOWN, codec.decodeFromString<Profile.Class>(""""unknown""""))
    }

    @Test
    fun jpegAlias()
    {
        assertEquals(Profile.IconType.JPG, codec.decodeFromString<Profile.IconType>(""""jpeg""""))
    }

    @Test
    fun unsupportedProfileClassIsRejected()
    {
        assertFailsWith<SerializationException> {
            codec.decodeFromString<Profile.Class>(""""future-class"""")
        }
    }
}
