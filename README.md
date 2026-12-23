# eSIM MiniLPA

Independent cross-platform eSIM Local Profile Assistant based on [MiniLPA](https://github.com/EsimMoe/MiniLPA). The project keeps the upstream LPA workflow and develops its own branding, client improvements, and the eSIM MiniLPA Remote connection.

[Русская версия README](README_ru.md)

## Features

- Windows, Linux, and macOS desktop builds
- Android eSIM MiniLPA app with an optional remote backend (early development)
- eSIM profile, notification, and eUICC management through `lpac`
- Activation code parsing from text, pasted images, drag-and-drop images, and camera scans
- Search and quick navigation in profile and notification lists
- Configurable notification behavior
- Multiple themes with automatic day and night switching
- English, Russian, Chinese, German, and Japanese application interface translations
- A remote backend client with configurable host, port, and TLS connection

## eSIM MiniLPA Remote status

See the [WebSocket protocol documentation](docs/remote-protocol.md) for the client and integrated service contract.

The desktop app has an optional Remote server mode in **Settings → Backend**. It listens on loopback only and generates a new authentication token each time it starts. To connect Android or another device, put a TLS reverse proxy in front of it and enter the token in the Remote client. The desktop client supports WSS by default and WS for explicitly trusted networks. The service is under development and is not yet a release-ready hosted service.

The Android eSIM MiniLPA app is under active development. Remote is an optional backend inside the main app, not a separate Remote app. The current milestone covers authenticated WSS, profile search, nickname editing, profile toggling, confirmed deletion of disabled profiles, confirmed notification processing/removal, and confirmed Remote profile downloads from manually entered (`1$...`) or QR-scanned (`LPA:1$...`) activation codes. Codes with a non-empty SM-DP+ OID are blocked until the backend can pass and verify that value. Local mode can run LPAC operations through an experimental USB CCID backend; a separate reader-discovery and ATR probe remains available for diagnostics. The build packages pinned LPAC 2.3.0 executables for Android `arm64-v8a` and `x86_64`, with stdio drivers linked in. App-private extraction, serialized process dispatch, USB CCID APDU handling, an HTTPS Android HTTP callback, and the USB local backend for LPAC commands are implemented. Select the local backend by turning the Remote switch off. No physical reader/eUICC pair has been validated. See the [Android client notes](docs/android-client.md) and [eSIM reader adapter review](docs/esim-reader-adapters.md). It is not a release build yet.

## Installation

Download the build for your operating system from [GitHub Releases](https://github.com/evoll/eSIM-MiniLPA/releases). Packaged builds include a Java runtime. Manual builds require Java 21 or later.

CI also creates an all-platform standalone JAR for Java 21 or later. It bundles the app, its dependencies, and LPAC binaries for the supported desktop targets, but uses the Java runtime already installed on your system. Run it with `java -jar eSIM-MiniLPA-all.jar`. The JAR is published as a workflow artifact and used for canary distribution; it is not currently attached to GitHub Releases, which publish the native packages.

For local smart-card access, install and enable PC/SC. Windows and macOS normally include the service. Linux users can install [PCSC-Lite](https://pcsclite.apdu.fr/).

Package-manager listings for this fork are not published yet. AUR and similar listings will be added after the project reaches its ready-for-release milestone. Existing packages named `minilpa` may refer to the upstream project.

## Build

The project uses Gradle Wrapper and Java 21. For native installers, use the PowerShell build script:

```powershell
pwsh scripts/Build.ps1
```

Useful script parameters:

- `-NativeExecutable` builds a native installer or app image.
- `-NativeExecutableType` selects `app-image`, `exe`, `msi`, `rpm`, `deb`, `pkg`, or `dmg`.
- `-NativeWayland` enables native Wayland support on Linux.
- `-SkipSetupResources` skips resource initialization.
- `-GithubToken` supplies a GitHub token for resource initialization.

To run the test suite in a prepared checkout, use the same seeded-resource command as CI:

```shell
bash ./gradlew --no-daemon -Pskip-setup-resources=true -Ptarget=all test
```

To build the all-platform standalone JAR locally, run:

```powershell
pwsh scripts/Build.ps1 -Target all
```

## Project roadmap

- Complete deployment guidance and hardware validation for the integrated remote service.
- Complete the Android client, including local reader adapters, activation-code handling, and release packaging.
- Validate remote profile operations against a compatible service and eUICC hardware.
- Publish this fork to AUR and other package indexes after the ready-for-release milestone.
- Keep desktop releases and documentation aligned with the application version.

## Feedback

Report issues and suggestions in the [eSIM MiniLPA issue tracker](https://github.com/evoll/eSIM-MiniLPA/issues). Include the operating system, Java runtime, app version, steps to reproduce, and relevant log output.

For local LPAC failures, include any `lpac process exited with code ...` or `lpac operation failed with code ...` lines. `lpac operation started` only marks the beginning of an operation. Remove activation codes, tokens, and profile identifiers before sharing logs.

## Upstream and acknowledgements

This project is an independent fork of [EsimMoe/MiniLPA](https://github.com/EsimMoe/MiniLPA). See the upstream repository for its original project history and acknowledgements.
