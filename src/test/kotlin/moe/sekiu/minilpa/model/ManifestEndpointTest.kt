package moe.sekiu.minilpa.model

import kotlin.test.Test
import kotlin.test.assertEquals

class ManifestEndpointTest
{
    @Test
    fun eumManifestUsesCurrentAccreditedDataEndpoint()
    {
        assertEquals(
            "https://euicc-manual.osmocom.org/docs/pki/eum/accredited.json",
            EumManifest.updateURL
        )
    }
}
