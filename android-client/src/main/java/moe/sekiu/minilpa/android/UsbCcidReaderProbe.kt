package moe.sekiu.minilpa.android

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import io.ustun.ccid.CcidReaders
import io.ustun.ccid.use
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** Experimental reader discovery and ATR probe; it does not perform LPA operations. */
internal class UsbCcidReaderProbe(context: Context) {
    private val appContext = context.applicationContext
    private val readers = CcidReaders(appContext)

    fun supportsUsbHost(): Boolean = appContext.packageManager
        .hasSystemFeature(PackageManager.FEATURE_USB_HOST)

    fun attachedReaders(): List<UsbDevice> = readers.attached()

    fun events(): Flow<List<UsbDevice>> = readers.events()

    fun hasPermission(device: UsbDevice): Boolean = readers.hasPermission(device)

    suspend fun requestPermission(device: UsbDevice): Boolean = readers.requestPermission(device)

    suspend fun readAtr(device: UsbDevice): ByteArray = withContext(Dispatchers.IO) {
        val transport = readers.open(device)
        try {
            transport.use { session -> session.atr() }
        } finally {
            transport.close()
        }
    }
}
