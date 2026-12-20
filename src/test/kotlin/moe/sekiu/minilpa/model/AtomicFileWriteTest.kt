package moe.sekiu.minilpa.model

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AtomicFileWriteTest
{
    @Test
    fun replacesFileContents()
    {
        val file = File.createTempFile("minilpa-atomic-", ".yaml")
        try
        {
            file.writeText("old")
            file.writeAtomically { it.write("new".toByteArray()) }
            assertEquals("new", file.readText())
        }
        finally
        {
            file.delete()
        }
    }

    @Test
    fun failedWriteKeepsPreviousContents()
    {
        val file = File.createTempFile("minilpa-atomic-", ".yaml")
        try
        {
            file.writeText("old")
            assertFailsWith<IllegalStateException> {
                file.writeAtomically {
                    it.write("partial".toByteArray())
                    throw IllegalStateException("simulated write failure")
                }
            }
            assertEquals("old", file.readText())
        }
        finally
        {
            file.delete()
        }
    }
}
