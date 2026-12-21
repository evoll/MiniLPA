# Android client

[Русская версия](android-client_ru.md)

The Android eSIM MiniLPA app is in early development. Remote is an optional backend inside the main app, not a separate Remote application. The app uses the same `/MiniLPA/` WebSocket message envelope as the desktop client.

## Current scope

- Stores the remote host and port on the device.
- Uses the eSIM MiniLPA project logo for the Android adaptive launcher icon.
- Keeps Remote as an optional backend that can be enabled or disabled in the main app.
- Connects over WSS, checks the remote `lpac` version, and clears stale chip/profile data before a connection attempt, on disconnect, or when the connection is lost.
- Reads chip information and lists eSIM profiles with search by name, provider, or ICCID.
- Enables or disables a profile after an explicit confirmation; this can change the active mobile network.
- Shows the service response for manual protocol testing.

Local Android eUICC support, profile download, notification handling, rename/delete, and a production remote service/authentication flow are not implemented. There is no QR activation-code flow or certificate pinning. Do not use it with an untrusted endpoint or for production eSIM operations.

## Build

Use Java 17 or later, Gradle Wrapper, Android SDK Platform 37, and Android Gradle Plugin 9.4.0. Build the debug APK with:

```shell
bash ./gradlew :android-client:assembleDebug
```

The APK output is under `android-client/build/outputs/apk/debug/`. CI builds and archives the debug APK for pull-request validation.

## Next milestones

1. Add transport-level validation for the shared remote protocol module.
2. The adapter/client comparison is recorded in the [bilingual reader review](esim-reader-adapters.md). Define a reader interface for Android OMAPI/UICC, USB CCID, BLE hardware, and eSIM MiniLPA Remote. Verify each adapter's permissions, hardware requirements, and protocol before selecting implementation targets.
3. Add profile download and notification handling, including a safe activation flow that distinguishes rejecting a download from postponing it; carrier behavior for postponement varies.
4. Implement an authenticated server mode as an optional feature of the main desktop app, with server authorization and a documented TLS deployment path.
5. Add device/emulator coverage and prepare a signed release APK.

## Reference review

[NekokoLPA 2](https://github.com/iebb/NekokoLPA2) demonstrates a unified reader model across Android SIM slots, USB CCID, Bluetooth LE, and remote readers, plus QR/image/text activation-code input and profile management. Its [remote-reader adapter](https://github.com/iebb/NekokoLPA2/blob/master/lib/adapter/remote/remocard_adapter.dart) uses a separate HTTP RemoCard protocol; it is not wire-compatible with eSIM MiniLPA Remote's `/MiniLPA/` WebSocket contract. Its Android hardware implementations are Flutter plugins, so they cannot be dropped into this Kotlin app directly. The comparison now includes OpenEUICC/EasyEUICC, Infineon LPA, lpac/EasyLPAC, HyperLPA, RemoCard, reader hardware, and root modules. NekokoLPA's profile-download flow distinguishes **Cancel** (reject) from **Later** (ask the carrier to retain the activation code, when supported); preserve that distinction in our future activation flow.
