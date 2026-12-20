package moe.sekiu.minilpa.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CertificateIssuerLinkTest
{
    @Test
    fun validKeyIdBuildsCertificateLinkFromItsFirstSixHexDigits()
    {
        val issuer = CIManifest.CertificateIssuer(keyId = "A1B2C3D4")

        assertEquals(
            "https://euicc-manual.osmocom.org/docs/pki/ci/files/A1B2C3.txt",
            issuer.externalLink()
        )
    }

    @Test
    fun shortKeyIdDoesNotBuildBrokenCertificateLink()
    {
        val issuer = CIManifest.CertificateIssuer(keyId = "AB12")

        assertNull(issuer.externalLink())
    }

    @Test
    fun nonHexKeyIdDoesNotBuildCertificateLink()
    {
        val issuer = CIManifest.CertificateIssuer(keyId = "ABCDEF?")

        assertNull(issuer.externalLink())
    }
}
