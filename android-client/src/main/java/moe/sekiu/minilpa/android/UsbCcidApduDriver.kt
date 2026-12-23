package moe.sekiu.minilpa.android

import android.content.Context
import android.hardware.usb.UsbDevice
import io.ustun.ccid.CcidReaders
import io.ustun.ccid.UsbCcidTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Maps LPAC's stdio APDU requests onto one permitted USB CCID reader. */
internal class UsbCcidApduDriver(context: Context, private val device: UsbDevice) :
    LpacProcessBridge.DriverRequestHandler {

    private val readers = CcidReaders(context.applicationContext)
    private val operationMutex = Mutex()
    private var transport: UsbCcidTransport? = null
    private var cardBegun = false

    override suspend fun handle(type: String, payload: JsonObject): JsonObject {
        require(type == "apdu") { "This handler only accepts APDU requests" }
        return operationMutex.withLock {
            withContext(Dispatchers.IO) {
                when (payload["func"]?.jsonPrimitive?.content) {
                    "connect" -> connect()
                    "disconnect" -> disconnect()
                    "logic_channel_open" -> openChannel(payload.hexParameter())
                    "logic_channel_close" -> closeChannel(payload.hexParameter())
                    "transmit" -> transmit(payload.hexParameter())
                    else -> apduResponse(-1)
                }
            }
        }
    }

    suspend fun close() {
        operationMutex.withLock {
            withContext(Dispatchers.IO) { closeSession() }
        }
    }

    private fun connect(): JsonObject {
        closeSession()
        val opened = readers.open(device)
        return try {
            opened.begin()
            transport = opened
            cardBegun = true
            apduResponse(0)
        } catch (failure: Exception) {
            runCatching { opened.close() }
            throw failure
        }
    }

    private fun disconnect(): JsonObject {
        closeSession()
        return apduResponse(0)
    }

    /** Opens and selects the ISD-R (or the AID supplied by LPAC). */
    private fun openChannel(aid: ByteArray): JsonObject {
        val active = transport ?: return apduResponse(-1)
        if (aid.isEmpty() || aid.size > MAX_AID_BYTES) return apduResponse(-1)

        val opened = active.transmit(MANAGE_CHANNEL_OPEN)
        if (opened.size < 3 || !isSuccess(opened)) {
            return apduResponse(-1)
        }
        val channel = opened[0].toInt() and 0xFF
        if (channel !in MIN_LOGICAL_CHANNEL..MAX_LOGICAL_CHANNEL) return apduResponse(-1)

        val select = ByteArray(SELECT_AID_HEADER.size + aid.size).apply {
            SELECT_AID_HEADER.copyInto(this)
            this[0] = channelCla(channel).toByte()
            this[4] = aid.size.toByte()
            aid.copyInto(this, SELECT_AID_HEADER.size)
        }
        val selected = active.transmit(select)
        val sw1 = selected.getOrNull(selected.lastIndex - 1)?.toInt()?.and(0xFF)
        if (sw1 != 0x90 && sw1 != 0x61) {
            runCatching { active.transmit(closeChannelCommand(channel)) }
            return apduResponse(-1)
        }
        return apduResponse(channel)
    }

    private fun closeChannel(parameter: ByteArray): JsonObject {
        val active = transport ?: return apduResponse(-1)
        if (parameter.size != 1) return apduResponse(-1)
        val channel = parameter[0].toInt() and 0xFF
        if (channel !in MIN_LOGICAL_CHANNEL..MAX_LOGICAL_CHANNEL) return apduResponse(-1)
        val response = active.transmit(closeChannelCommand(channel))
        return apduResponse(if (isSuccess(response)) 0 else -1)
    }

    private fun transmit(command: ByteArray): JsonObject {
        if (command.isEmpty()) return apduResponse(-1)
        val response = transport?.transmit(command) ?: return apduResponse(-1)
        return buildJsonObject {
            put("ecode", 0)
            put("data", response.toHex())
        }
    }

    private fun closeSession() {
        val active = transport ?: return
        transport = null
        if (cardBegun) {
            cardBegun = false
            runCatching { active.end() }
        }
        runCatching { active.close() }
    }

    private fun apduResponse(code: Int): JsonObject = buildJsonObject { put("ecode", code) }

    private fun JsonObject.hexParameter(): ByteArray {
        val encoded = this["param"]?.jsonPrimitive?.contentOrNull ?: return ByteArray(0)
        require(encoded.length % 2 == 0 && encoded.all { it.digitToIntOrNull(16) != null }) {
            "LPAC sent an invalid hexadecimal APDU parameter"
        }
        return ByteArray(encoded.length / 2) { index ->
            encoded.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02X".format(it.toInt() and 0xFF) }

    private fun isSuccess(response: ByteArray): Boolean =
        response.size >= 2 &&
            (response[response.lastIndex - 1].toInt() and 0xFF) == 0x90 &&
            (response.last().toInt() and 0xFF) == 0x00

    private fun closeChannelCommand(channel: Int): ByteArray =
        byteArrayOf(0x00, 0x70, 0x80.toByte(), channel.toByte(), 0x00)

    /** ISO/IEC 7816-4 encodes channels 0..3 in the low bits and 4..19 in bits 4..7. */
    private fun channelCla(channel: Int): Int =
        if (channel <= 3) channel else 0x40 or (channel - 4)

    private companion object {
        const val MAX_AID_BYTES = 32
        const val MIN_LOGICAL_CHANNEL = 1
        const val MAX_LOGICAL_CHANNEL = 19
        val MANAGE_CHANNEL_OPEN = byteArrayOf(0x00, 0x70, 0x00, 0x00, 0x01)
        val SELECT_AID_HEADER = byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00, 0x00)
    }
}
