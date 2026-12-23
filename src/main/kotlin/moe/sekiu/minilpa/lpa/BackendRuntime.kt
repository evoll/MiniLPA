package moe.sekiu.minilpa.lpa

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.swing.Swing
import moe.sekiu.minilpa.backend
import moe.sekiu.minilpa.model.RemoteCard
import moe.sekiu.minilpa.model.Setting
import moe.sekiu.minilpa.setting

object BackendRuntime
{
    private var remoteBackend : ESIMMiniLPARemote? = null

    suspend fun connectRemote(card : RemoteCard)
    {
        val candidate = ESIMMiniLPARemote(card)
        try
        {
            candidate.setup()
            candidate.getVersion()
        } catch (th : Throwable)
        {
            candidate.close()
            throw th
        }

        val previous = remoteBackend
        remoteBackend = candidate
        backend = candidate
        previous?.close()
    }

    fun useLocal()
    {
        remoteBackend?.close()
        remoteBackend = null
        backend = LPACExecutor()
    }

    fun close()
    {
        remoteBackend?.close()
        remoteBackend = null
    }

    suspend fun connectSavedRemote()
    {
        val config = setting.remoteLpa
        connectRemote(RemoteCard(config.host, config.port, config.useTls, config.token))
        withContext(Dispatchers.Swing) { setting.backend.updateOperationButtonAppearances() }
    }

    fun isRemoteActive() : Boolean = remoteBackend != null

    fun selectLocalBackend()
    {
        setting.update { backend = Setting.Backend.LPACExecutor }
        Setting.Backend.LPACExecutor.updateOperationButtonAppearances()
        useLocal()
    }
}
