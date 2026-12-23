package moe.sekiu.minilpa.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json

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

    @Test
    fun accreditedEumDataIsNormalizedForTheAppManifest()
    {
        val source = """
            {
              "version": 1,
              "suppliers": [
                {"name": "G+D", "country": "DE", "eum": ["89049032", "89049038"]},
                {"name": "No EUM", "country": "US"},
                {"name": "Invalid ID", "country": "GB", "eum": ["bad"]},
                {"name": "Duplicate", "country": "DE", "eum": ["89049032"]}
              ]
            }
        """.trimIndent().encodeToByteArray()

        val manufacturers = Json { ignoreUnknownKeys = true }.decodeFromString<List<EumManifest.Manufacturer>>(
            EumManifest.normalizeUpdateManifest(source).decodeToString()
        )

        assertEquals(
            listOf("89049032" to "G+D", "89049038" to "G+D"),
            manufacturers.map { it.eum to it.manufacturer }
        )
    }
}
