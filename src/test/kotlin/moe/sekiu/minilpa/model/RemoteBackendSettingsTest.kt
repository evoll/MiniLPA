package moe.sekiu.minilpa.model

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.charleskorn.kaml.decodeFromStream
import com.charleskorn.kaml.encodeToStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals

class RemoteBackendSettingsTest
{
    @Test
    fun persistsRemoteBackendAndEndpointSettings()
    {
        val original = Setting(
            backend = Setting.Backend.RemoteLPA,
            remoteLpa = Setting.RemoteLpa(host = "remote.example", port = 9443, useTls = true)
        )
        val yaml = Yaml(configuration = YamlConfiguration(strictMode = false))
        val encoded = ByteArrayOutputStream().use { output ->
            yaml.encodeToStream(original, output)
            output.toByteArray()
        }
        val restored = ByteArrayInputStream(encoded).use { input -> yaml.decodeFromStream<Setting>(input) }

        assertEquals(Setting.Backend.RemoteLPA, restored.backend)
        assertEquals("remote.example", restored.remoteLpa.host)
        assertEquals(9443, restored.remoteLpa.port)
        assertEquals(true, restored.remoteLpa.useTls)
    }
}
