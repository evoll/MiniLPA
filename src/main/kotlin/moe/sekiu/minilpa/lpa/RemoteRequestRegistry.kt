package moe.sekiu.minilpa.lpa

import kotlinx.coroutines.CompletableDeferred
import moe.sekiu.minilpa.model.LPACIO

internal class RemoteRequestRegistry
{
    private val pending = mutableMapOf<String, CompletableDeferred<LPACIO>>()
    private var closedCause : Throwable? = null

    @Synchronized
    fun register(id : String) : CompletableDeferred<LPACIO>
    {
        closedCause?.let { throw IllegalStateException("Remote LPA connection is closed", it) }
        check(id !in pending) { "Duplicate remote request id" }
        return CompletableDeferred<LPACIO>().also { pending[id] = it }
    }

    @Synchronized
    fun complete(id : String, response : LPACIO) : Boolean = pending[id]?.complete(response) ?: false

    @Synchronized
    fun fail(id : String, cause : Throwable) : Boolean = pending[id]?.completeExceptionally(cause) ?: false

    @Synchronized
    fun remove(id : String, request : CompletableDeferred<LPACIO>)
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
