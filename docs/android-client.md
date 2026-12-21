# Android client

[Русская версия](android-client_ru.md)

The Android eSIM MiniLPA app is in early development. Remote is an optional backend inside the main app, not a separate Remote application. The app uses the same `/MiniLPA/` WebSocket message envelope as the desktop client.

## Current scope

- Stores the remote host and port on the device.
- Keeps Remote as an optional backend that can be enabled or disabled in the main app.
- Connects over WSS and checks the remote `lpac` version.
- Requests read-only chip information and the eSIM profile list.
- Shows the service response for manual protocol testing.

Local Android eUICC support is not implemented yet. The remote screen does not yet install, enable, disable, rename, or delete profiles. It has no QR activation-code flow, server authentication beyond TLS certificate validation, certificate pinning, or hosted-service support. Do not use it with an untrusted endpoint or for production eSIM operations.

## Build

Use Java 17 or later, Gradle Wrapper, Android SDK Platform 37, and Android Gradle Plugin 9.4.0. Build the debug APK with:

```shell
bash ./gradlew :android-client:assembleDebug
```

The APK output is under `android-client/build/outputs/apk/debug/`. CI builds and archives the debug APK for pull-request validation.

## Next milestones

1. Extract and share the remote protocol implementation between desktop and Android clients.
2. Add one reader/backend selector and structured eUICC/profile views. Investigate Android OMAPI, USB CCID, BLE, and remote readers as separate adapters, with multiple saved remote readers and optional auto-load.
3. Add profile operations and activation-code import with a safe download flow that distinguishes rejecting a download from postponing it; carrier behavior for postponement varies.
4. Design authenticated pairing and server authorization with the remote service before enabling any public deployment.
5. Add device/emulator coverage and prepare a signed release APK.

## Reference review

[NekokoLPA 2](https://github.com/iebb/NekokoLPA2) demonstrates a unified reader model across Android SIM slots, USB CCID, Bluetooth LE, and remote readers, plus QR/image/text activation-code input and profile management. Its [remote-reader adapter](https://github.com/iebb/NekokoLPA2/blob/master/lib/adapter/remote/remocard_adapter.dart) uses a separate HTTP RemoCard protocol; it is not wire-compatible with eSIM MiniLPA Remote's `/MiniLPA/` WebSocket contract. Its Android hardware implementations are Flutter plugins, so they cannot be dropped into this Kotlin app directly. The useful direction is to keep one main app and implement those connection types behind a shared reader interface. Its recent profile-download flow also distinguishes **Cancel** (reject) from **Later** (ask the carrier to retain the activation code, when supported); this distinction should be carried into our activation flow.
