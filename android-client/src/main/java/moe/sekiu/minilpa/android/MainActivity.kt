package moe.sekiu.minilpa.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import moe.sekiu.minilpa.model.ActivationCode
import moe.sekiu.minilpa.model.Notification
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val preferences = getSharedPreferences("remote-endpoint", MODE_PRIVATE)
        // Remove the token written by pre-Keystore versions of the Android client.
        preferences.edit().remove("token").apply()
        val tokenStore = RemoteTokenStore(this)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    MainAppScreen(
                        initialHost = preferences.getString("host", "") ?: "",
                        initialPort = preferences.getInt("port", 443).toString(),
                        initialToken = tokenStore.read(),
                        initialRemoteEnabled = preferences.getBoolean("remote-enabled", false),
                        saveEndpoint = { host, port, token ->
                            preferences.edit().putString("host", host).putInt("port", port).apply()
                            tokenStore.save(token)
                        },
                        saveRemoteEnabled = { enabled -> preferences.edit().putBoolean("remote-enabled", enabled).apply() }
                    )
                }
            }
        }
    }
}

@Composable
private fun MainAppScreen(
    initialHost: String,
    initialPort: String,
    initialToken: String,
    initialRemoteEnabled: Boolean,
    saveEndpoint: (String, Int, String) -> Boolean,
    saveRemoteEnabled: (Boolean) -> Unit
) {
    val russian = remember { Locale.getDefault().language == "ru" }
    val context = LocalContext.current
    val scannerOptions = remember {
        GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .enableAutoZoom()
            .build()
    }
    val barcodeScanner = remember(context, scannerOptions) {
        GmsBarcodeScanning.getClient(context, scannerOptions)
    }
    val usbProbe = remember(context) { UsbCcidReaderProbe(context) }
    val remoteBackend = remember { RemoteClient() }
    var backend by remember { mutableStateOf<LpaBackend>(remoteBackend) }
    val backendConnected by backend.connectionState.collectAsState()
    val scope = rememberCoroutineScope()
    var host by rememberSaveable { mutableStateOf(initialHost) }
    var port by rememberSaveable { mutableStateOf(initialPort) }
    var token by remember { mutableStateOf(initialToken) }
    var remoteEnabled by rememberSaveable { mutableStateOf(initialRemoteEnabled) }
    var connected by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var scanningCode by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf(if (russian) "Не подключено" else "Not connected") }
    var version by remember { mutableStateOf("") }
    var chipEid by remember { mutableStateOf("") }
    var profiles by remember { mutableStateOf<List<EsimProfile>>(emptyList()) }
    var notifications by remember { mutableStateOf<List<Notification>>(emptyList()) }
    var notificationsLoaded by remember { mutableStateOf(false) }
    var pendingNotificationAction by remember { mutableStateOf<PendingNotificationAction?>(null) }
    var profileFilter by remember { mutableStateOf("") }
    var pendingProfileAction by remember { mutableStateOf<EsimProfile?>(null) }
    var pendingProfileDelete by remember { mutableStateOf<EsimProfile?>(null) }
    var pendingNicknameEdit by remember { mutableStateOf<EsimProfile?>(null) }
    var nicknameInput by remember { mutableStateOf("") }
    var activationInput by remember { mutableStateOf("") }
    var parsedActivationCode by remember { mutableStateOf<ActivationCode?>(null) }
    var confirmationCode by remember { mutableStateOf("") }
    var pendingProfileDownload by remember { mutableStateOf<ActivationCode?>(null) }
    var queryError by remember { mutableStateOf("") }
    var usbReaders by remember { mutableStateOf<List<android.hardware.usb.UsbDevice>>(emptyList()) }
    var usbProbeBusy by remember { mutableStateOf(false) }
    var usbProbeStatus by remember { mutableStateOf("") }

    fun applyConnectionState(isConnected: Boolean) {
        connected = isConnected
        if (!isConnected) {
            version = ""
            chipEid = ""
            profiles = emptyList()
            notifications = emptyList()
            notificationsLoaded = false
            pendingNotificationAction = null
            profileFilter = ""
            pendingProfileAction = null
            pendingProfileDelete = null
            pendingNicknameEdit = null
            pendingProfileDownload = null
            activationInput = ""
            parsedActivationCode = null
            confirmationCode = ""
        }
    }

    LaunchedEffect(backendConnected) {
        if (!backendConnected && connected) {
            applyConnectionState(false)
            message = when {
                backend is RemoteLpaBackend && russian -> "Соединение с Remote потеряно"
                backend is RemoteLpaBackend -> "Remote connection lost"
                russian -> "Соединение с USB eUICC потеряно"
                else -> "USB eUICC connection lost"
            }
        }
    }

    LaunchedEffect(usbProbe, remoteEnabled) {
        if (remoteEnabled) {
            usbReaders = emptyList()
            usbProbeStatus = ""
        } else if (!usbProbe.supportsUsbHost()) {
            usbReaders = emptyList()
            usbProbeStatus = if (russian) "На этом устройстве нет USB host mode" else "USB host mode is not available on this device"
        } else {
            usbProbe.events().collect { usbReaders = it }
        }
    }

    LaunchedEffect(backend, backendConnected, connected, remoteEnabled, usbReaders) {
        val localBackend = backend as? UsbLocalLpaBackend ?: return@LaunchedEffect
        if (remoteEnabled || !backendConnected || !connected || localBackend.isReaderAttached(usbReaders)) {
            return@LaunchedEffect
        }
        localBackend.disconnect()
        applyConnectionState(false)
        message = if (russian) "USB reader отключён; соединение с eUICC закрыто" else "USB reader detached; eUICC connection closed"
        usbProbeStatus = message
    }

    DisposableEffect(Unit) { onDispose { remoteBackend.close() } }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("eSIM MiniLPA", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            if (russian) "Управление eSIM-профилями с локальным или удалённым backend."
            else "Manage eSIM profiles through a local or remote backend."
        )

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (russian) "Backend" else "Backend", style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(if (russian) "Включить удалённый backend" else "Enable remote backend")
                        Text(
                            if (russian) "Remote — дополнительная функция основного приложения eSIM MiniLPA."
                            else "Remote is an optional feature in the main eSIM MiniLPA app.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = remoteEnabled,
                        onCheckedChange = {
                            remoteEnabled = it
                            connected = false
                            version = ""
                            chipEid = ""
                            profiles = emptyList()
                            notifications = emptyList()
                            notificationsLoaded = false
                            pendingNotificationAction = null
                            profileFilter = ""
                            pendingProfileAction = null
                            pendingProfileDelete = null
                            pendingNicknameEdit = null
                            pendingProfileDownload = null
                            activationInput = ""
                            parsedActivationCode = null
                            confirmationCode = ""
                            queryError = ""
                            message = if (it) {
                                if (russian) "Не подключено" else "Not connected"
                            } else {
                                if (russian) "Удалённый backend выключен" else "Remote backend disabled"
                            }
                            backend.disconnect()
                            saveRemoteEnabled(it)
                        },
                        enabled = !busy && !usbProbeBusy
                    )
                }
                if (!remoteEnabled) {
                    Text(
                        if (russian) "Выберите USB CCID reader и подключитесь к eUICC."
                        else "Select a USB CCID reader and connect to its eUICC."
                    )
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(if (russian) "USB CCID: экспериментальная проверка reader" else "USB CCID: experimental reader probe", style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (russian) "Локальный backend запускает LPAC через USB CCID. Поддержка зависит от reader и eUICC; физическое оборудование ещё не проверено."
                                else "The local backend runs LPAC over USB CCID. Support depends on the reader and eUICC; physical hardware is not validated yet.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (!usbProbe.supportsUsbHost()) {
                                Text(if (russian) "USB host mode не поддерживается." else "USB host mode is not supported.")
                            } else if (usbReaders.isEmpty()) {
                                Text(if (russian) "USB CCID reader не подключён." else "No USB CCID reader is attached.")
                            }
                            usbReaders.forEach { device ->
                                val vendor = device.manufacturerName?.takeIf(String::isNotBlank)
                                val product = device.productName?.takeIf(String::isNotBlank)
                                val label = listOfNotNull(vendor, product).joinToString(" ")
                                    .ifBlank { "USB reader" }
                                Text("$label · %04X:%04X".format(device.vendorId, device.productId))
                                OutlinedButton(
                                    enabled = !usbProbeBusy && !busy && !connected,
                                    onClick = {
                                        usbProbeBusy = true
                                        usbProbeStatus = ""
                                        scope.launch {
                                            var candidate: UsbLocalLpaBackend? = null
                                            try {
                                                val permitted = usbProbe.hasPermission(device) || usbProbe.requestPermission(device)
                                                if (!permitted) {
                                                    usbProbeStatus = if (russian) "Разрешение на USB reader не предоставлено" else "USB reader permission was not granted"
                                                } else {
                                                    val localBackend = UsbLocalLpaBackend(context, device)
                                                    candidate = localBackend
                                                    version = localBackend.connect()
                                                    chipEid = localBackend.readChipEid()
                                                    backend = localBackend
                                                    connected = true
                                                    profiles = emptyList()
                                                    notifications = emptyList()
                                                    notificationsLoaded = false
                                                    profileFilter = ""
                                                    message = if (russian) "Локальная eUICC подключена" else "Local eUICC connected"
                                                    usbProbeStatus = message
                                                }
                                            } catch (failure: Exception) {
                                                failure.rethrowNonTimeoutCancellation()
                                                candidate?.close()
                                                usbProbeStatus = (if (russian) "Не удалось подключить eUICC" else "Could not connect to eUICC") +
                                                    ": ${failure.message ?: failure::class.simpleName}"
                                                connected = false
                                            } finally {
                                                usbProbeBusy = false
                                            }
                                        }
                                    }
                                ) { Text(if (usbProbeBusy) if (russian) "Подключение…" else "Connecting…" else if (russian) "Подключить eUICC" else "Connect eUICC") }
                                OutlinedButton(
                                    enabled = !usbProbeBusy && !busy && !connected,
                                    onClick = {
                                        usbProbeBusy = true
                                        usbProbeStatus = ""
                                        scope.launch {
                                            try {
                                                val permitted = usbProbe.hasPermission(device) || usbProbe.requestPermission(device)
                                                if (!permitted) {
                                                    usbProbeStatus = if (russian) "Разрешение на USB reader не предоставлено" else "USB reader permission was not granted"
                                                } else {
                                                    val atr = usbProbe.readAtr(device)
                                                    usbProbeStatus = if (atr.isEmpty()) {
                                                        if (russian) "Reader не вернул ATR" else "The reader returned no ATR"
                                                    } else {
                                                        "ATR: " + atr.joinToString(" ") { "%02X".format(it.toInt() and 0xff) }
                                                    }
                                                }
                                            } catch (failure: Exception) {
                                                failure.rethrowNonTimeoutCancellation()
                                                usbProbeStatus = (if (russian) "Проверка reader не удалась" else "Reader probe failed") +
                                                    ": ${failure.message ?: failure::class.simpleName}"
                                            } finally {
                                                usbProbeBusy = false
                                            }
                                        }
                                    }
                                ) { Text(if (usbProbeBusy) if (russian) "Проверка…" else "Probing…" else if (russian) "Запросить доступ и прочитать ATR" else "Grant access and read ATR") }
                            }
                            if (connected && backend !is RemoteLpaBackend) {
                                OutlinedButton(
                                    enabled = !busy && !usbProbeBusy,
                                    onClick = {
                                        backend.disconnect()
                                        applyConnectionState(false)
                                        message = if (russian) "Отключено" else "Disconnected"
                                    }
                                ) { Text(if (russian) "Отключить eUICC" else "Disconnect eUICC") }
                            }
                            if (usbProbeStatus.isNotBlank()) Text(usbProbeStatus, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (remoteEnabled) {
                    Text(if (russian) "Удалённая служба" else "Remote service", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text(if (russian) "Имя узла или IP-адрес" else "Host name or IP address") },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit).take(5) },
                        label = { Text(if (russian) "Порт" else "Port") },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text(if (russian) "Токен аутентификации" else "Authentication token") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(if (russian) "TLS включён. Подключение использует WSS." else "TLS is enabled. Connections use WSS.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = !busy,
                            onClick = {
                                val numericPort = port.toIntOrNull()
                                if (numericPort == null || numericPort !in 1..65535) {
                                    message = if (russian) "Введите порт от 1 до 65535" else "Enter a port from 1 to 65535"
                                    return@Button
                                }
                                if (token.isBlank()) {
                                    message = if (russian) "Введите токен аутентификации" else "Enter the authentication token"
                                    return@Button
                                }
                                backend.disconnect()
                                backend = remoteBackend
                                connected = false
                                version = ""
                                chipEid = ""
                                profiles = emptyList()
                                profileFilter = ""
                                pendingProfileAction = null
                                queryError = ""
                                busy = true
                                message = if (russian) "Подключение…" else "Connecting…"
                                scope.launch {
                                    try {
                                        version = remoteBackend.connect(host, numericPort, token)
                                        connected = true
                                        chipEid = ""
                                        profiles = emptyList()
                                        profileFilter = ""
                                        queryError = ""
                                        val tokenSaved = withContext(Dispatchers.IO) {
                                            saveEndpoint(host.trim(), numericPort, token)
                                        }
                                        message = when {
                                            russian && tokenSaved -> "Подключено"
                                            russian -> "Подключено; не удалось сохранить токен на устройстве"
                                            tokenSaved -> "Connected"
                                            else -> "Connected; token could not be saved on this device"
                                        }
                                    } catch (failure: Exception) {
                                        failure.rethrowNonTimeoutCancellation()
                                        connected = false
                                        message = (if (russian) "Ошибка подключения: " else "Connection failed: ") +
                                            (failure.message ?: failure::class.simpleName)
                                    } finally {
                                        busy = false
                                    }
                                }
                            }
                        ) { Text(if (russian) "Подключить" else "Connect") }
                        if (connected) {
                            OutlinedButton(
                                enabled = !busy,
                                onClick = {
                                    backend.disconnect()
                                    connected = false
                                    version = ""
                                    chipEid = ""
                                    profiles = emptyList()
                                    notifications = emptyList()
                                    notificationsLoaded = false
                                    pendingNotificationAction = null
                                    profileFilter = ""
                                    pendingProfileAction = null
                                    pendingProfileDelete = null
                                    pendingNicknameEdit = null
                                    pendingProfileDownload = null
                                    activationInput = ""
                                    parsedActivationCode = null
                                    confirmationCode = ""
                                    queryError = ""
                                    message = if (russian) "Отключено" else "Disconnected"
                                }
                            ) { Text(if (russian) "Отключить" else "Disconnect") }
                        }
                    }
                    Text(message, style = MaterialTheme.typography.bodyMedium)
                    if (connected && version.isNotBlank()) {
                        Text((if (russian) "Версия LPAC: " else "LPAC version: ") + version)
                    }
                }
            }
        }

        if (connected) Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (russian) "Загрузка eSIM-профиля" else "Download an eSIM profile", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = activationInput,
                    onValueChange = {
                        activationInput = it
                        parsedActivationCode = null
                        confirmationCode = ""
                    },
                    label = { Text(if (russian) "Код активации LPA" else "LPA activation code") },
                    placeholder = { Text("LPA:1\$SM-DP+\$MatchingID") },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !busy && !scanningCode && activationInput.isNotBlank(),
                        onClick = {
                            parsedActivationCode = ActivationCode.of(activationInput)
                            confirmationCode = ""
                            queryError = if (parsedActivationCode == null) {
                                if (russian) "Неверный формат кода активации" else "Invalid activation-code format"
                            } else ""
                        }
                    ) { Text(if (russian) "Проверить код" else "Parse code") }
                    OutlinedButton(
                        enabled = !busy && !scanningCode,
                        onClick = {
                            scanningCode = true
                            barcodeScanner.startScan()
                                .addOnSuccessListener { barcode ->
                                    val rawValue = barcode.rawValue.orEmpty()
                                    activationInput = rawValue
                                    parsedActivationCode = ActivationCode.of(rawValue)
                                    confirmationCode = ""
                                    queryError = if (parsedActivationCode == null) {
                                        if (russian) "QR-код не содержит допустимый код активации LPA" else "QR code does not contain a valid LPA activation code"
                                    } else ""
                                    scanningCode = false
                                }
                                .addOnCanceledListener { scanningCode = false }
                                .addOnFailureListener { failure ->
                                    queryError = (if (russian) "Не удалось запустить сканер QR" else "Could not start QR scanner") +
                                        ": ${failure.message ?: failure::class.simpleName}"
                                    scanningCode = false
                                }
                        }
                    ) { Text(if (scanningCode) if (russian) "Сканирование…" else "Scanning…" else if (russian) "Сканировать QR" else "Scan QR") }
                }
                parsedActivationCode?.let { code ->
                    Text((if (russian) "Сервер SM-DP+: " else "SM-DP+ server: ") + code.SMDP)
                    if (!code.OID.isNullOrBlank()) {
                        Text(
                            if (russian) "Этот код содержит SM-DP+ OID, который пока не поддерживается. Загрузка заблокирована."
                            else "This activation code contains an SM-DP+ OID that is not supported yet. Download is disabled.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    OutlinedTextField(
                        value = confirmationCode,
                        onValueChange = { confirmationCode = it },
                        label = {
                            Text(if (code.ReqConCode) {
                                if (russian) "Код подтверждения оператора (обязателен)" else "Carrier confirmation code (required)"
                            } else {
                                if (russian) "Код подтверждения оператора (если требуется)" else "Carrier confirmation code (if required)"
                            })
                        },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        enabled = connected && !busy && code.OID.isNullOrBlank() &&
                            (!code.ReqConCode || confirmationCode.isNotBlank()),
                        onClick = { pendingProfileDownload = code }
                    ) { Text(if (russian) "Загрузить профиль" else "Download profile") }
                }
                Text(
                    if (russian) "Код активации отправляется только выбранному backend после подтверждения."
                    else "The activation code is sent only to the selected backend after confirmation.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        if (connected) Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (russian) "Проверка соединения" else "Connection check", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (russian) "Читает сведения eUICC и список профилей через выбранный backend."
                    else "Read eUICC information and the profile list through the selected backend."
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = connected && !busy, onClick = {
                        runBackendOperation(
                            backend, scope, { busy = it }, { applyConnectionState(it) },
                            if (russian) "Не удалось получить сведения о чипе" else "Could not read chip information",
                            { queryError = it },
                            operation = { chipEid = backend.readChipEid() }
                        )
                    }) {
                        Text(if (russian) "Чип" else "Chip")
                    }
                    OutlinedButton(enabled = connected && !busy, onClick = {
                        runBackendOperation(
                            backend, scope, { busy = it }, { applyConnectionState(it) },
                            if (russian) "Не удалось получить список профилей" else "Could not read profiles",
                            { queryError = it },
                            operation = {
                                profiles = backend.listProfiles()
                                queryError = if (profiles.isEmpty()) {
                                    if (russian) "Список профилей пуст или формат ответа неизвестен" else "Profile list is empty or has an unknown response format"
                                } else ""
                            }
                        )
                    }) {
                        Text(if (russian) "Профили" else "Profiles")
                    }
                    OutlinedButton(enabled = connected && !busy, onClick = {
                        runBackendOperation(
                            backend, scope, { busy = it }, { applyConnectionState(it) },
                            if (russian) "Не удалось получить уведомления" else "Could not read notifications",
                            { queryError = it },
                            operation = {
                                notifications = backend.listNotifications()
                                notificationsLoaded = true
                                queryError = ""
                            }
                        )
                    }) {
                        Text(if (russian) "Уведомления" else "Notifications")
                    }
                }
                if (profiles.isNotEmpty()) {
                    OutlinedTextField(
                        value = profileFilter,
                        onValueChange = { profileFilter = it },
                        label = { Text(if (russian) "Поиск профиля" else "Search profiles") },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (chipEid.isNotBlank()) {
                    Text("EID ••••${chipEid.takeLast(4)}", style = MaterialTheme.typography.bodySmall)
                }
                val visibleProfiles = profiles.filter { profile ->
                    val filter = profileFilter.trim()
                    filter.isEmpty() || profile.displayName.contains(filter, ignoreCase = true) ||
                        profile.iccid.contains(filter, ignoreCase = true) ||
                        profile.serviceProviderName.orEmpty().contains(filter, ignoreCase = true)
                }
                visibleProfiles.forEach { profile ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(profile.displayName, style = MaterialTheme.typography.titleSmall)
                            Text(when {
                                profile.isEnabled -> if (russian) "Включён" else "Enabled"
                                profile.isDisabled -> if (russian) "Выключен" else "Disabled"
                                else -> (if (russian) "Состояние: " else "State: ") + profile.state
                            })
                            Text("ICCID ••••${profile.iccid.takeLast(4)}", style = MaterialTheme.typography.bodySmall)
                            if (profile.canToggle) {
                                OutlinedButton(enabled = connected && !busy, onClick = { pendingProfileAction = profile }) {
                                    Text(
                                        if (profile.isEnabled) {
                                            if (russian) "Выключить профиль" else "Disable profile"
                                        } else {
                                            if (russian) "Включить профиль" else "Enable profile"
                                        }
                                    )
                                }
                            }
                            OutlinedButton(
                                enabled = connected && !busy,
                                onClick = {
                                    nicknameInput = profile.nickname.orEmpty()
                                    pendingNicknameEdit = profile
                                }
                            ) { Text(if (russian) "Изменить имя" else "Edit name") }
                            if (profile.isDisabled) {
                                OutlinedButton(
                                    enabled = connected && !busy,
                                    onClick = { pendingProfileDelete = profile }
                                ) { Text(if (russian) "Удалить профиль" else "Delete profile") }
                            }
                        }
                    }
                }
                notifications.forEach { notification ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                (if (russian) "Уведомление #" else "Notification #") + notification.seq,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(when (notification.operation) {
                                Notification.Operation.INSTALL -> if (russian) "Установка профиля" else "Profile installation"
                                Notification.Operation.ENABLE -> if (russian) "Включение профиля" else "Profile enable"
                                Notification.Operation.DISABLE -> if (russian) "Отключение профиля" else "Profile disable"
                                Notification.Operation.DELETE -> if (russian) "Удаление профиля" else "Profile deletion"
                            })
                            notification.iccid?.let { Text("ICCID ••••${it.takeLast(4)}", style = MaterialTheme.typography.bodySmall) }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    enabled = connected && !busy,
                                    onClick = { pendingNotificationAction = PendingNotificationAction(notification, process = true) }
                                ) { Text(if (russian) "Обработать" else "Process") }
                                OutlinedButton(
                                    enabled = connected && !busy,
                                    onClick = { pendingNotificationAction = PendingNotificationAction(notification, process = false) }
                                ) { Text(if (russian) "Удалить" else "Remove") }
                            }
                        }
                    }
                }
                if (notificationsLoaded && notifications.isEmpty()) {
                    Text(if (russian) "Уведомлений нет" else "No notifications")
                }
                if (queryError.isNotBlank()) {
                    Text(queryError, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

    pendingProfileAction?.let { profile ->
        val currentlyEnabled = profile.isEnabled
        AlertDialog(
            onDismissRequest = { if (!busy) pendingProfileAction = null },
            title = { Text(if (russian) "Изменить состояние профиля?" else "Change profile state?") },
            text = {
                Text(
                    if (currentlyEnabled) {
                        if (russian) "Выключить профиль ${profile.displayName}? Это может повлиять на мобильную связь устройства."
                        else "Disable ${profile.displayName}? This may affect the device's mobile connectivity."
                    } else {
                        if (russian) "Включить профиль ${profile.displayName}? Это может изменить используемую мобильную сеть."
                        else "Enable ${profile.displayName}? This may change the mobile network in use."
                    }
                )
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    pendingProfileAction = null
                    busy = true
                    scope.launch {
                        try {
                            backend.setProfileEnabled(profile.iccid, enabled = !currentlyEnabled)
                            profiles = backend.listProfiles()
                            queryError = ""
                        } catch (failure: Exception) {
                            failure.rethrowNonTimeoutCancellation()
                            applyConnectionState(backend.isConnected)
                            queryError = (if (russian) "Не удалось изменить профиль" else "Could not change profile") +
                                ": ${failure.message ?: failure::class.simpleName}"
                        } finally {
                            busy = false
                        }
                    }
                }) { Text(if (currentlyEnabled) if (russian) "Выключить" else "Disable" else if (russian) "Включить" else "Enable") }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { pendingProfileAction = null }) {
                    Text(if (russian) "Отмена" else "Cancel")
                }
            }
        )
    }

    pendingNicknameEdit?.let { profile ->
        AlertDialog(
            onDismissRequest = { if (!busy) pendingNicknameEdit = null },
            title = { Text(if (russian) "Имя профиля" else "Profile name") },
            text = {
                OutlinedTextField(
                    value = nicknameInput,
                    onValueChange = { nicknameInput = it },
                    label = { Text(if (russian) "Локальная метка" else "Local nickname") },
                    singleLine = true,
                    enabled = !busy
                )
            },
            confirmButton = {
                TextButton(enabled = !busy && nicknameInput != profile.nickname.orEmpty(), onClick = {
                    pendingNicknameEdit = null
                    busy = true
                    scope.launch {
                        try {
                            backend.setProfileNickname(profile.iccid, nicknameInput)
                            profiles = backend.listProfiles()
                            queryError = if (russian) "Имя профиля обновлено" else "Profile name updated"
                        } catch (failure: Exception) {
                            failure.rethrowNonTimeoutCancellation()
                            applyConnectionState(backend.isConnected)
                            queryError = (if (russian) "Не удалось изменить имя профиля" else "Could not update profile name") +
                                ": ${failure.message ?: failure::class.simpleName}"
                        } finally {
                            busy = false
                        }
                    }
                }) { Text(if (russian) "Сохранить" else "Save") }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { pendingNicknameEdit = null }) {
                    Text(if (russian) "Отмена" else "Cancel")
                }
            }
        )
    }

    pendingProfileDelete?.let { profile ->
        AlertDialog(
            onDismissRequest = { if (!busy) pendingProfileDelete = null },
            title = { Text(if (russian) "Удалить профиль eSIM?" else "Delete eSIM profile?") },
            text = {
                Text(
                    if (russian) "Удалить отключённый профиль «${profile.displayName}» (ICCID ••••${profile.iccid.takeLast(4)})? Это действие нельзя отменить."
                    else "Delete the disabled profile “${profile.displayName}” (ICCID ••••${profile.iccid.takeLast(4)})? This cannot be undone."
                )
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    pendingProfileDelete = null
                    busy = true
                    scope.launch {
                        try {
                            backend.deleteProfile(profile.iccid)
                            profiles = backend.listProfiles()
                            queryError = if (russian) "Профиль удалён" else "Profile deleted"
                        } catch (failure: Exception) {
                            failure.rethrowNonTimeoutCancellation()
                            applyConnectionState(backend.isConnected)
                            queryError = (if (russian) "Не удалось удалить профиль" else "Could not delete profile") +
                                ": ${failure.message ?: failure::class.simpleName}"
                        } finally {
                            busy = false
                        }
                    }
                }) { Text(if (russian) "Удалить" else "Delete") }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { pendingProfileDelete = null }) {
                    Text(if (russian) "Отмена" else "Cancel")
                }
            }
        )
    }

    pendingProfileDownload?.let { code ->
        AlertDialog(
            onDismissRequest = {
                if (!busy) {
                    pendingProfileDownload = null
                    activationInput = ""
                    parsedActivationCode = null
                    confirmationCode = ""
                }
            },
            title = { Text(if (russian) "Отправить код активации?" else "Send activation code?") },
            text = {
                Text(
                    if (backend is RemoteLpaBackend) {
                        if (russian) "Код будет отправлен серверу ${code.SMDP} через выбранную службу Remote. Продолжайте только если доверяете подключённому серверу."
                        else "The code will be sent to ${code.SMDP} through the selected Remote service. Continue only if you trust the connected server."
                    } else {
                        if (russian) "Код будет отправлен серверу ${code.SMDP} с подключённой eUICC через USB reader."
                        else "The code will be sent to ${code.SMDP} by the connected eUICC through the USB reader."
                    }
                )
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    pendingProfileDownload = null
                    busy = true
                    scope.launch {
                        try {
                            backend.downloadProfile(code, confirmationCode.takeIf(String::isNotBlank))
                            profiles = backend.listProfiles()
                            activationInput = ""
                            parsedActivationCode = null
                            confirmationCode = ""
                            queryError = if (russian) "Профиль загружен; проверьте его состояние в списке" else "Profile downloaded; check its state in the list"
                        } catch (failure: Exception) {
                            failure.rethrowNonTimeoutCancellation()
                            applyConnectionState(backend.isConnected)
                            queryError = (if (russian) "Не удалось загрузить профиль" else "Profile download failed") +
                                ": ${failure.message ?: failure::class.simpleName}"
                        } finally {
                            busy = false
                        }
                    }
                }) { Text(if (russian) "Отправить" else "Send") }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = {
                    pendingProfileDownload = null
                    activationInput = ""
                    parsedActivationCode = null
                    confirmationCode = ""
                }) { Text(if (russian) "Отмена" else "Cancel") }
            }
        )
    }

    pendingNotificationAction?.let { action ->
        val notification = action.notification
        val operation = when (notification.operation) {
            Notification.Operation.INSTALL -> if (russian) "установка профиля" else "profile installation"
            Notification.Operation.ENABLE -> if (russian) "включение профиля" else "profile enable"
            Notification.Operation.DISABLE -> if (russian) "отключение профиля" else "profile disable"
            Notification.Operation.DELETE -> if (russian) "удаление профиля" else "profile deletion"
        }
        AlertDialog(
            onDismissRequest = { if (!busy) pendingNotificationAction = null },
            title = {
                Text(if (action.process) {
                    if (russian) "Обработать уведомление?" else "Process notification?"
                } else {
                    if (russian) "Удалить уведомление?" else "Remove notification?"
                })
            },
            text = {
                val iccid = notification.iccid?.let { " ICCID ••••${it.takeLast(4)}." }.orEmpty()
                Text(if (action.process) {
                    if (russian) "LPAC обработает запрос «$operation».$iccid Это может изменить профиль eSIM или мобильную связь."
                    else "LPAC will process the $operation request.$iccid This may change an eSIM profile or mobile connectivity."
                } else {
                    if (russian) "Уведомление будет удалено без выполнения запроса «$operation». Это действие нельзя отменить."
                    else "The notification will be removed without processing the $operation request. This cannot be undone."
                })
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    pendingNotificationAction = null
                    busy = true
                    scope.launch {
                        try {
                            if (action.process) backend.processNotification(notification.seq)
                            else backend.removeNotification(notification.seq)
                            notifications = backend.listNotifications()
                            notificationsLoaded = true
                            if (action.process) {
                                profiles = backend.listProfiles()
                            }
                            queryError = if (action.process) {
                                if (russian) "Уведомление обработано" else "Notification processed"
                            } else {
                                if (russian) "Уведомление удалено" else "Notification removed"
                            }
                        } catch (failure: Exception) {
                            failure.rethrowNonTimeoutCancellation()
                            applyConnectionState(backend.isConnected)
                            queryError = (if (action.process) {
                                if (russian) "Не удалось обработать уведомление" else "Could not process notification"
                            } else {
                                if (russian) "Не удалось удалить уведомление" else "Could not remove notification"
                            }) + ": ${failure.message ?: failure::class.simpleName}"
                        } finally {
                            busy = false
                        }
                    }
                }) {
                    Text(if (action.process) if (russian) "Обработать" else "Process" else if (russian) "Удалить" else "Remove")
                }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { pendingNotificationAction = null }) {
                    Text(if (russian) "Отмена" else "Cancel")
                }
            }
        )
    }

        Text(
            if (remoteEnabled) {
                if (russian) "Удалённая служба должна поддерживать протокол eSIM MiniLPA Remote. Не отправляйте коды активации недоверенному серверу."
                else "The remote service must support the eSIM MiniLPA Remote protocol. Do not send activation codes to an untrusted server."
            } else {
                if (russian) "Загрузка выполняется через выбранную USB eUICC. Убедитесь, что доверяете читателю и коду активации."
                else "Downloads run through the selected USB eUICC. Make sure you trust the reader and activation code."
            },
            style = MaterialTheme.typography.bodySmall
        )
    }
}

private data class PendingNotificationAction(
    val notification: Notification,
    val process: Boolean
)

private fun runBackendOperation(
    backend: LpaBackend,
    scope: kotlinx.coroutines.CoroutineScope,
    setBusy: (Boolean) -> Unit,
    setConnected: (Boolean) -> Unit,
    failurePrefix: String,
    setError: (String) -> Unit,
    operation: suspend () -> Unit
) {
    setBusy(true)
    scope.launch {
        try {
            setError("")
            operation()
        } catch (failure: Exception) {
            failure.rethrowNonTimeoutCancellation()
            setConnected(backend.isConnected)
            setError("$failurePrefix: ${failure.message ?: failure::class.simpleName}")
        } finally {
            setBusy(false)
        }
    }
}

private fun Exception.rethrowNonTimeoutCancellation() {
    if (this is CancellationException && this !is TimeoutCancellationException) throw this
}
