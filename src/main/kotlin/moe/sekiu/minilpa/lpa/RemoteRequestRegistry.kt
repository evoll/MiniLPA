package moe.sekiu.minilpa.lpa

import kotlin.uuid.Uuid
import kotlinx.coroutines.CompletableDeferred
import moe.sekiu.minilpa.model.LPACIO

internal class RemoteRequestRegistry
{
    private val pending = mutableMapOf<Uuid, CompletableDeferred<LPACIO>>()
    private var closedCause : Throwable? = null

    @Synchronized
    fun register(id : Uuid) : CompletableDeferred<LPACIO>
    {
        closedCause?.let { throw IllegalStateException("Remote LPA connection is closed", it) }
        check(id !in pending) { "Duplicate remote request id" }
        return CompletableDeferred<LPACIO>().also { pending[id] = it }
    }

    @Synchronized
    fun complete(id : Uuid, response : LPACIO) : Boolean = pending[id]?.complete(response) ?: false

    @Synchronized
    fun fail(id : Uuid, cause : Throwable) : Boolean = pending[id]?.completeExceptionally(cause) ?: false

    @Synchronized
    fun remove(id : Uuid, request : CompletableDeferred<LPACIO>)
    {
        if (pending[id] === request) pending.remove(id)
    }

    @Synchronized
    fun failAll(cause : Throwable)
    {
        if (closedCause != null) return
        closedCause = cause
        pending.values.forEach { it.completeExceptionally(cause) }
        pending.clear()
    }
}
