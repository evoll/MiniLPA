package moe.sekiu.minilpa.android

import kotlinx.coroutines.flow.StateFlow
import moe.sekiu.minilpa.model.ActivationCode
import moe.sekiu.minilpa.model.Notification

/** Operations exposed to the Android UI independently of the reader transport. */
internal interface LpaBackend : AutoCloseable {
    val connectionState: StateFlow<Boolean>
    val isConnected: Boolean

    suspend fun version(): String
    suspend fun readChipEid(): String
    suspend fun listProfiles(): List<EsimProfile>
    suspend fun setProfileEnabled(iccid: String, enabled: Boolean)
    suspend fun deleteProfile(iccid: String)
    suspend fun setProfileNickname(iccid: String, nickname: String)
    suspend fun downloadProfile(code: ActivationCode, confirmationCode: String?)
    suspend fun listNotifications(): List<Notification>
    suspend fun processNotification(sequence: Int)
    suspend fun removeNotification(sequence: Int)
    fun disconnect()
}

/** A backend that establishes a remote connection from user-supplied settings. */
internal interface RemoteLpaBackend : LpaBackend {
    suspend fun connect(host: String, port: Int, token: String): String
}
