package moe.sekiu.minilpa

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import java.nio.file.Files

class ZipUnzipTest
{
    @Test
    fun extractsNestedFiles()
    {
        val root = Files.createTempDirectory("minilpa-zip-test").toFile()
        try
        {
            ZipInputStream(ByteArrayInputStream(archive("profiles/profile.json" to """{"name":"test"}""".toByteArray())))
                .unzip(root)

            assertEquals("""{"name":"test"}""", File(root, "profiles/profile.json").readText())
        }
        finally
        {
            root.deleteRecursively()
        }
    }

    @Test
    fun rejectsTraversalWithoutWritingOutsideDestination()
    {
        val root = Files.createTempDirectory("minilpa-zip-test").toFile()
        val outside = File(root.parentFile, "escape-${UUID.randomUUID()}.txt")
        try
        {
            val maliciousArchive = archive("../${outside.name}" to "unexpected".toByteArray())

            assertFailsWith<IllegalArgumentException> {
                ZipInputStream(ByteArrayInputStream(maliciousArchive)).unzip(root)
            }
            assertFalse(outside.exists())
            assertTrue(root.exists())
        }
        finally
        {
            root.deleteRecursively()
            outside.delete()
        }
    }

    private fun archive(vararg entries: Pair<String, ByteArray>) : ByteArray
    {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { output ->
            for ((name, content) in entries)
            {
                output.putNextEntry(ZipEntry(name))
                output.write(content)
                output.closeEntry()
            }
        }
        return bytes.toByteArray()
    }
}
