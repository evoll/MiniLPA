package moe.sekiu.minilpa.model

/** Parsed eSIM activation code shared by the desktop and Android clients. */
data class ActivationCode(
    val SMDP: String,
    val MatchingID: String,
    val OID: String?,
    val ReqConCode: Boolean
) {
    /** Rebuilds the activation code for LPAC's `profile download -a` option. */
    fun toLpacArgument(): String = buildString {
        append("LPA:1\\$").append(SMDP).append('\\
        private val ACTIVATION_CODE_REGEX = Regex(
            "1\\$(?<SMDP>[^$]*)\\$(?<MatchingID>[^$]*)(?:\\$(?<OID>[^$]*))?(?:\\$(?<ReqConCode>1))?(?:\\$.*)?"
        )

        fun of(input: String): ActivationCode? {
            val normalized = input.trim().removePrefix("LPA:")
            if (normalized.length > MAX_ACTIVATION_CODE_LENGTH) return null
            val match = ACTIVATION_CODE_REGEX.matchEntire(normalized) ?: return null
            val smdp = match.groups["SMDP"]?.value?.takeIf(String::isNotBlank) ?: return null
            // SGP.22 allows the MatchingID field to have zero length.
            val matchingId = match.groups["MatchingID"]?.value ?: return null
            if (!matchingId.all { it in 'A'..'Z' || it in '0'..'9' || it == '-' }) return null
            return ActivationCode(
                smdp,
                matchingId,
                match.groups["OID"]?.value,
                match.groups["ReqConCode"]?.value == "1"
            )
        }

        private const val MAX_ACTIVATION_CODE_LENGTH = 255
    }
}
).append(MatchingID)
        if (!OID.isNullOrBlank() || ReqConCode) append('\\
        private val ACTIVATION_CODE_REGEX = Regex(
            "1\\$(?<SMDP>[^$]*)\\$(?<MatchingID>[^$]*)(?:\\$(?<OID>[^$]*))?(?:\\$(?<ReqConCode>1))?(?:\\$.*)?"
        )

        fun of(input: String): ActivationCode? {
            val normalized = input.trim().removePrefix("LPA:")
            if (normalized.length > MAX_ACTIVATION_CODE_LENGTH) return null
            val match = ACTIVATION_CODE_REGEX.matchEntire(normalized) ?: return null
            val smdp = match.groups["SMDP"]?.value?.takeIf(String::isNotBlank) ?: return null
            // SGP.22 allows the MatchingID field to have zero length.
            val matchingId = match.groups["MatchingID"]?.value ?: return null
            if (!matchingId.all { it in 'A'..'Z' || it in '0'..'9' || it == '-' }) return null
            return ActivationCode(
                smdp,
                matchingId,
                match.groups["OID"]?.value,
                match.groups["ReqConCode"]?.value == "1"
            )
        }

        private const val MAX_ACTIVATION_CODE_LENGTH = 255
    }
}
).append(OID.orEmpty())
        if (ReqConCode) append("\\$1")
    }

    companion object {
        private val ACTIVATION_CODE_REGEX = Regex(
            "1\\$(?<SMDP>[^$]*)\\$(?<MatchingID>[^$]*)(?:\\$(?<OID>[^$]*))?(?:\\$(?<ReqConCode>1))?(?:\\$.*)?"
        )

        fun of(input: String): ActivationCode? {
            val normalized = input.trim().removePrefix("LPA:")
            if (normalized.length > MAX_ACTIVATION_CODE_LENGTH) return null
            val match = ACTIVATION_CODE_REGEX.matchEntire(normalized) ?: return null
            val smdp = match.groups["SMDP"]?.value?.takeIf(String::isNotBlank) ?: return null
            // SGP.22 allows the MatchingID field to have zero length.
            val matchingId = match.groups["MatchingID"]?.value ?: return null
            if (!matchingId.all { it in 'A'..'Z' || it in '0'..'9' || it == '-' }) return null
            return ActivationCode(
                smdp,
                matchingId,
                match.groups["OID"]?.value,
                match.groups["ReqConCode"]?.value == "1"
            )
        }

        private const val MAX_ACTIVATION_CODE_LENGTH = 255
    }
}
