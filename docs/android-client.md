# Android client

[Русская версия](android-client_ru.md)

The Android eSIM MiniLPA app is in beta development. Remote is an optional backend inside the main app, not a separate Remote application. The app uses the same `/MiniLPA/` WebSocket message envelope as the desktop client.

## Current scope

- Stores the remote host and port in app preferences and encrypts the server token with an AES-GCM key held by Android Keystore.
- Uses the eSIM MiniLPA project logo for the Android adaptive launcher icon.
- Keeps Remote as an optional backend that can be enabled or disabled in the main app.
- In local mode, lists attached USB CCID readers, requests per-device permission, and connects to an eUICC through the Android LPAC runtime. A separate probe action reads ATR for diagnostics.
- Routes profile and notification operations through a transport-independent `LpaBackend` contract. Both the authenticated Remote client and an experimental USB CCID local backend are implemented.
- Connects over WSS with a 10-second connection-establishment timeout and 15-second pairing/command response timeout, checks the remote `lpac` version, and clears stale chip/profile data before a connection attempt, on disconnect, or when the connection is lost.
- Reads chip information and lists eSIM profiles with search by name, provider, or ICCID.
- Renames profiles and deletes disabled profiles after explicit confirmation; ICCIDs are masked in the delete confirmation.
- Lists remote profile-management notifications, masks ICCIDs in the display, and offers confirmed processing or removal. Processing warns that the profile or mobile connection may change.
- Parses a manually entered activation code (`1$...`) or a QR activation code (`LPA:1$...`), including a zero-length MatchingID, and can request profile download through the authenticated Remote backend after explicit confirmation; activation codes, search text, and backend error text are kept in memory only.
- Enforces the 255-character activation-code limit, validates MatchingID characters, and ignores parameters after the fields defined by the current format, as required for forward-compatible parsing.
- Passes the full activation code, including an SM-DP+ OID, to pinned LPAC 2.3.0 with `profile download -a`; LPAC handles the OID as part of the activation code.
- Enables or disables a profile after an explicit confirmation; this can change the active mobile network.
- Shows chip, profile, and notification data returned by the selected backend.

The USB CCID backend is experimental and has not been validated with physical reader/eUICC combinations. Android access to a phone's built-in eUICC and certificate pinning are not implemented. QR scanning delegates to Google Play services and does not request camera permission in this app; its scanner module must be available. Pasted-code entry remains available if the module is unavailable. Remote profile download and notification actions require a compatible authenticated server and an active connection; local USB operations require an attached, permitted CCID reader and compatible eUICC. The integrated server requires a separately configured TLS reverse proxy for remote access. The app is not a release build for production eSIM operations.

Release APK signing is opt-in. Set all four environment variables `ANDROID_RELEASE_KEYSTORE_PATH`, `ANDROID_RELEASE_STORE_PASSWORD`, `ANDROID_RELEASE_KEY_ALIAS`, and `ANDROID_RELEASE_KEY_PASSWORD` to sign `assembleRelease`; leave all four unset to build an unsigned APK for CI validation. Keep the keystore and passwords outside source control and use protected CI secrets for an actual release build.

## Build

Use Java 17 or later, PowerShell 7, Git, Android SDK Platform 37, NDK `30.0.16248370`, and SDK CMake `3.31.6`. Build the pinned LPAC `2.3.0` runtime and then the debug APK:

```shell
pwsh ./scripts/Build-AndroidLpac.ps1
bash ./gradlew :android-client:verifyAndroidLpacAssets :android-client:assembleDebug
```

The LPAC script checks out the exact upstream revision `c2fcf5e4b21c712d54e35a11da2ad9ad134fb821`, cross-builds `arm64-v8a` and `x86_64`, and places the executable and applicable license texts under `android-client/src/main/assets/lpac/`. LPAC 2.3.0 statically links its APDU and HTTP stdio drivers into the executable; it does not install separate driver shared libraries. The pinned release has a confirmed stdio APDU bug: `json_request()` changed to a Boolean return convention, while the three checked call sites for connect, logical-channel open, and transmit retained the old condition. The build script applies and checks the three-condition correction in the preserved source checkout before compiling. It fails on unexpected checkout changes. The script preserves source and build directories under `build/android-lpac/`; inspect and resolve local source modifications instead of deleting that checkout. The generated runtime assets are ignored by Git. Gradle verifies the expected files for both ABIs before assembling.

The APK output is under `android-client/build/outputs/apk/debug/`. CI builds the LPAC runtime first and archives the debug APK for pull-request validation. Android extracts the selected ABI executable into app-private storage and provides a single JSONL process dispatcher. A USB CCID APDU handler now maps LPAC connect/disconnect, logical-channel and transmit requests onto a retained reader session, including ISO logical-channel CLA encoding. A USB local `LpaBackend` now invokes the process for LPAC operations, and is selectable by turning the Remote switch off. Local profile operations have not been validated on hardware. HTTP requests use HTTPS with platform certificate validation and bounded request/response sizes. USB permission must already be granted when the handler opens a reader.

## Next milestones

1. Validate the authenticated Remote transport against the integrated desktop service.
2. The adapter/client comparison is recorded in the [bilingual reader review](esim-reader-adapters.md). Validate USB permission lifecycle, APDU round trips, cancellation, unplug/replug, and profile operations with a named reader/eUICC pair; improve reader selection based on those results. Implement Android OMAPI/UICC behind the existing `LpaBackend` contract only after checking device authorization. Add BLE only for a named, documented reader.
3. Validate Remote profile download and notification actions against a compatible service and eUICC. Keep rejecting a download distinct from postponing it; carrier behavior for postponement varies.
4. Expand device and emulator coverage and complete production-readiness checks for Android releases.

## Reference review

QR scanning uses the [Google Code Scanner API](https://developers.google.com/ml-kit/vision/barcode-scanning/code-scanner), which returns the recognized code to the app through Google Play services.

[NekokoLPA 2](https://github.com/iebb/NekokoLPA2) demonstrates a unified reader model across Android SIM slots, USB CCID, Bluetooth LE, and remote readers, plus QR/image/text activation-code input and profile management. Its [remote-reader adapter](https://github.com/iebb/NekokoLPA2/blob/master/lib/adapter/remote/remocard_adapter.dart) uses a separate HTTP RemoCard protocol; it is not wire-compatible with eSIM MiniLPA Remote's `/MiniLPA/` WebSocket contract. Its Android hardware implementations are Flutter plugins, so they cannot be dropped into this Kotlin app directly. The comparison now includes OpenEUICC/EasyEUICC, Infineon LPA, lpac/EasyLPAC, HyperLPA, RemoCard, reader hardware, and root modules. NekokoLPA's profile-download flow distinguishes **Cancel** (reject) from **Later** (ask the carrier to retain the activation code, when supported); preserve that distinction in our future activation flow.
