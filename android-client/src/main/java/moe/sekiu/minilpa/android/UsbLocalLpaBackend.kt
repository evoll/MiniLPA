package moe.sekiu.minilpa.android

import android.content.Context
import android.hardware.usb.UsbDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import moe.sekiu.minilpa.model.ActivationCode
import moe.sekiu.minilpa.model.Notification

/** Local LPAC backend for a selected, already-authorized USB CCID reader. */
internal class UsbLocalLpaBackend(context: Context, private val device: UsbDevice) : LpaBackend {
    private val appContext = context.applicationContext
    private val bridge = LpacProcessBridge(appContext)
    private val operationMutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val mutableConnectionState = MutableStateFlow(false)
    override val connectionState = mutableConnectionState.asStateFlow()
    override val isConnected: Boolean get() = mutableConnectionState.value

    fun isReaderAttached(readers: List<UsbDevice>): Boolean =
        readers.any { it.deviceName == device.deviceName }

    suspend fun connect(): String = operationMutex.withLock {
        mutableConnectionState.value = false
        val result = execute("chip", "info")
        check(result.jsonObject["eidValue"]?.jsonPrimitive?.contentOrNull?.isNotBlank() == true) {
            "No eUICC was found"
        }
        val version = versionUnlocked()
        mutableConnectionState.value = true
        version
    }

    override suspend fun version(): String = operationMutex.withLock {
        ensureConnected()
        versionUnlocked()
    }

    override suspend fun readChipEid(): String = operationMutex.withLock {
        ensureConnected()
        execute("chip", "info").jsonObject["eidValue"]?.jsonPrimitive?.contentOrNull
            ?: error("LPAC did not return an eUICC EID")
    }

    override suspend fun listProfiles(): List<EsimProfile> = operationMutex.withLock {
        ensureConnected()
        json.decodeFromJsonElement(execute("profile", "list"))
    }

    override suspend fun setProfileEnabled(iccid: String, enabled: Boolean) {
        operationMutex.withLock {
            ensureConnected()
            execute("profile", if (enabled) "enable" else "disable", iccid)
        }
    }

    override suspend fun deleteProfile(iccid: String) {
        operationMutex.withLock { ensureConnected(); execute("profile", "delete", iccid) }
    }

    override suspend fun setProfileNickname(iccid: String, nickname: String) {
        operationMutex.withLock { ensureConnected(); execute("profile", "nickname", iccid, nickname) }
    }

    override suspend fun downloadProfile(code: ActivationCode, confirmationCode: String?) {
        require(code.OID.isNullOrBlank()) {
            "This activation code contains an SM-DP+ OID, which the Android LPAC path does not support yet"
        }
        require(!code.ReqConCode || !confirmationCode.isNullOrBlank()) {
            "The activation code requires a carrier confirmation code"
        }
        val arguments = mutableListOf("profile", "download", "-s", code.SMDP)
        code.MatchingID.takeIf(String::isNotBlank)?.let { arguments.addAll(listOf("-m", it)) }
        confirmationCode?.takeIf(String::isNotBlank)?.let { arguments.addAll(listOf("-c", it.trim())) }
        operationMutex.withLock { ensureConnected(); execute(*arguments.toTypedArray()) }
    }

    override suspend fun listNotifications(): List<Notification> = operationMutex.withLock {
        ensureConnected()
        json.decodeFromJsonElement(execute("notification", "list"))
    }

    override suspend fun processNotification(sequence: Int) {
        operationMutex.withLock { ensureConnected(); execute("notification", "process", sequence.toString()) }
    }

    override suspend fun removeNotification(sequence: Int) {
        operationMutex.withLock { ensureConnected(); execute("notification", "remove", sequence.toString()) }
    }

    override fun disconnect() {
        mutableConnectionState.value = false
    }

    override fun close() = disconnect()

    private fun ensureConnected() = check(isConnected) { "Select and connect a USB eUICC reader first" }

    private suspend fun versionUnlocked(): String = execute("version").let { result ->
        result.jsonPrimitive.contentOrNull ?: result.toString()
    }

    private suspend fun execute(vararg arguments: String): JsonElement = withContext(Dispatchers.IO) {
        val apduDriver = UsbCcidApduDriver(appContext, device)
        val handler = LpacAndroidRequestHandler(apduDriver)
        try {
            bridge.execute(arguments.toList(), handler)
        } catch (failure: Throwable) {
            mutableConnectionState.value = false
            throw failure
        } finally {
            runCatching { handler.closeSession() }
            handler.close()
        }
    }
}
