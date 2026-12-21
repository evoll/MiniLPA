package moe.sekiu.minilpa.android

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class RemoteProfile(
    val iccid: String,
    @SerialName("profileState") val state: String = "unknown",
    @SerialName("profileName") val profileName: String? = null,
    @SerialName("profileNickname") val nickname: String? = null,
    val serviceProviderName: String? = null
) {
    val displayName: String
        get() = nickname?.takeIf(String::isNotBlank)
            ?: profileName?.takeIf(String::isNotBlank)
            ?: serviceProviderName?.takeIf(String::isNotBlank)
            ?: "eSIM profile"

    val isEnabled: Boolean get() = state.equals("enabled", ignoreCase = true)
    val isDisabled: Boolean get() = state.equals("disabled", ignoreCase = true)
    val canToggle: Boolean get() = isEnabled || isDisabled
}
