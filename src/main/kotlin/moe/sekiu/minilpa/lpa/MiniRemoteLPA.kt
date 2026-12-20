package moe.sekiu.minilpa.lpa

import io.ktor.client.*
import io.ktor.client.plugins.websocket.*
import io.ktor.websocket.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import moe.sekiu.minilpa.decode
import moe.sekiu.minilpa.drop
import moe.sekiu.minilpa.json
import moe.sekiu.minilpa.model.ChipInfo
import moe.sekiu.minilpa.model.DownloadInfo
import moe.sekiu.minilpa.model.LPACIO
import moe.sekiu.minilpa.model.Notification
import moe.sekiu.minilpa.model.Profile
import moe.sekiu.minilpa.model.RemoteCard
import moe.sekiu.minilpa.receive
import moe.sekiu.minilpa.send
import moe.sekiu.minilpa.model.WSIO
import moe.sekiu.minilpa.model.WSIO.Type.ERROR
import moe.sekiu.minilpa.model.WSIO.Type.EXECUTE
import moe.sekiu.minilpa.model.WSIO.Type.PAIR

suspend fun main()
{
    MiniRemoteLPA().setup()
}

internal class RemoteLPAErrorException(val data : JsonElement) : IllegalStateException("Remote LPA reported an error")

class MiniRemoteLPA : LPABackend<RemoteCard>
{
    lateinit var wsSession : WebSocketSession
    private val waiting = RemoteRequestRegistry()

    suspend fun setup()
    {
        wsSession = HttpClient { install(WebSockets) }.webSocketSession(host = "127.0.0.1", port = 8080, path = "/MiniLPA/")
        wsSession.outgoing.send(WSIO(PAIR, JsonPrimitive(10)))
        CoroutineScope(Dispatchers.IO).launch {
            try
            {
                while (true)
                {
                    val wsio = wsSession.incoming.receive<WSIO>() ?: continue
                    when(wsio.type)
                    {
                        PAIR -> Unit
                        EXECUTE -> {
                            val lpacio = json.decodeFromJsonElement<LPACIO>(wsio.data)
                            waiting.complete(wsio.id, lpacio)
                        }
                        ERROR -> waiting.fail(wsio.id, RemoteLPAErrorException(wsio.data))
                    }
                }
            } catch (ex : CancellationException)
            {
                throw ex
            } catch (_ : Exception)
            {
                waiting.failAll(IllegalStateException("Remote LPA protocol failure"))
            } finally
            {
                waiting.failAll(IllegalStateException("Remote LPA connection closed"))
            }
        }
    }

    private suspend fun execute(vararg commands : String) : LPACIO.Payload.LPA
    {
        val request = WSIO(EXECUTE, JsonArray(commands.map { JsonPrimitive(it) }))
        val result = waiting.register(request.id)
        try
        {
            wsSession.outgoing.send(request)
            return result.await().payload.lpa.assertSuccess()
        } finally
        {
            waiting.remove(request.id, result)
        }
    }

    override suspend fun getChipInfo() : ChipInfo = decode(execute("chip", "info").data)

    override suspend fun getProfileList() : List<Profile> = decode(execute("profile", "list").data)

    override suspend fun downloadProfile(downloadInfo : DownloadInfo) = execute(*downloadInfo.toCommand()).drop()

    override suspend fun enableProfile(iccid : String) = execute("profile", "enable", iccid).drop()

    override suspend fun disableProfile(iccid : String) = execute("profile", "disable", iccid).drop()

    override suspend fun deleteProfile(iccid : String) = execute("profile", "delete", iccid).drop()

    override suspend fun setProfileNickname(iccid : String, nickname : String) = execute("profile", "nickname", iccid, nickname).drop()

    override suspend fun getNotificationList() : List<Notification> = decode(execute("notification", "list").data)

    override suspend fun processNotification(vararg seq : Int, remove : Boolean)
    {
        val commands = mutableListOf("notification", "process")
        if (remove) commands.add("-r")
        commands.addAll(seq.map { "$it" })
        execute(*commands.toTypedArray()).drop()
    }

    override suspend fun removeNotification(vararg seq : Int) = execute("notification", "remove", *seq.map { "$it" }.toTypedArray()).drop()

    override suspend fun setDefaultSMDPAddress(address : String) = execute("chip", "defaultsmdp", address).drop()

    override suspend fun getVersion() : String = decode(execute("version").data)
}
