Warning: truncated output (original token count: 10233)
Total output lines: 726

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
    val remoteBackend = remember { RemoteClient() }
    val backend: LpaBackend = remoteBackend
    val socketConnected by backend.connectionState.collectAsState()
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
    var profileFilter by rememberSaveable { mutableStateOf("") }
    var pendingProfileAction by remember { mutableStateOf<EsimProfile?>(null) }
    var activationInput by remember { mutableStateOf("") }
    var parsedActivationCode by remember { mutableStateOf<ActivationCode?>(null) }
    var confirmationCode by remember { mutableStateOf("") }
    var pendingProfileDownload by remember { mutableStateOf<ActivationCode?>(null) }
    var queryError by rememberSaveable { mutableStateOf("") }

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
            pendingProfileDownload = null
            activationInput = ""
            parsedActivationCode = null
            confirmationCode = ""
        }
    }

    LaunchedEffect(socketConnected) {
        if (!socketConnected && connected) {
            applyConnectionState(false)
            message = if (russian) "Соединение с Remote потеряно" else "Remote connection lost"
        }
    }

    DisposableEffect(backend) { onDispose { backend.close() } }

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
                        enabled = !busy
                    )
                }
                if (!remoteEnabled) {
                    Text(
                        if (russian) "Выбран локальный режим. Локальная работа с eUICC на Android ещё разрабатывается."
                        else "Local mode is selected. Android local eUICC support is still in development."
                    )
                }
                if (remoteEnabled) {
                    Text(if (russian) "Удалё…5233 tokens truncated…         if (currentlyEnabled) {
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
                    if (russian) "Код будет отправлен серверу ${code.SMDP} через выбранную службу Remote. Продолжайте только если доверяете подключённому серверу."
                    else "The code will be sent to ${code.SMDP} through the selected Remote service. Continue only if you trust the connected server."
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
            if (russian) "Удалённая служба должна поддерживать протокол eSIM MiniLPA Remote. Не отправляйте коды активации недоверенному серверу."
            else "The remote service must support the eSIM MiniLPA Remote protocol. Do not send activation codes to an untrusted server.",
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
            setConnected(backend.isConnected)
            setError("$failurePrefix: ${failure.message ?: failure::class.simpleName}")
        } finally {
            setBusy(false)
        }
    }
}
