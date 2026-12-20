package moe.sekiu.minilpa.model

import kotlin.test.Test
import kotlin.test.assertEquals

class ManifestEndpointTest
{
    @Test
    fun eumManifestUsesVersionTwoEndpoint()
    {
        assertEquals(
            "https://euicc-manual.osmocom.org/docs/pki/eum/manifest-v2.json",
            EumManifest.updateURL
        )
    }
}
