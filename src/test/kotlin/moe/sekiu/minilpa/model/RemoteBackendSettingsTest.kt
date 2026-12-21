package moe.sekiu.minilpa.model

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.decodeFromString
import com.charleskorn.kaml.encodeToString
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

        val yaml = Yaml()
        val restored = yaml.decodeFromString<Setting>(yaml.encodeToString(original))

        assertEquals(Setting.Backend.RemoteLPA, restored.backend)
        assertEquals("remote.example", restored.remoteLpa.host)
        assertEquals(9443, restored.remoteLpa.port)
        assertEquals(true, restored.remoteLpa.useTls)
    }
}
