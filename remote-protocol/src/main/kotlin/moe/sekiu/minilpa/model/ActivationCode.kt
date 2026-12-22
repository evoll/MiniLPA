package moe.sekiu.minilpa.model

/** Parsed eSIM activation code shared by the desktop and Android clients. */
data class ActivationCode(
    val SMDP: String,
    val MatchingID: String,
    val OID: String?,
    val ReqConCode: Boolean
) {
    companion object {
        private val ACTIVATION_CODE_REGEX = Regex(
            "(?:LPA:)?1\\$(?<SMDP>[^$]*)\\$(?<MatchingID>[^$]*)(?:\\$(?<OID>[^$]*))?(?:\\$(?<ReqConCode>1))?"
        )

        fun of(input: String): ActivationCode? {
            val match = ACTIVATION_CODE_REGEX.matchEntire(input.trim()) ?: return null
            val smdp = match.groups["SMDP"]?.value?.takeIf(String::isNotBlank) ?: return null
            // SGP.22 allows the MatchingID field to have zero length.
            val matchingId = match.groups["MatchingID"]?.value ?: return null
            return ActivationCode(
                smdp,
                matchingId,
                match.groups["OID"]?.value,
                match.groups["ReqConCode"]?.value == "1"
            )
        }
    }
}
