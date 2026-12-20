package moe.sekiu.minilpa.model

import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith

class ManifestResponseLimitTest
{
    @Test
    fun acceptsResponsesWithinLimit() = runBlocking
    {
        val content = byteArrayOf(1, 2, 3)
        assertContentEquals(content, ByteReadChannel(content).readBoundedBytes(3))
    }

    @Test
    fun rejectsResponsesOverLimit() = runBlocking
    {
        val content = byteArrayOf(1, 2, 3, 4)
        assertFailsWith<IllegalStateException> {
            ByteReadChannel(content).readBoundedBytes(3)
        }
    }
}
