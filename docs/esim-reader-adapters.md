# eSIM reader and adapter review

[Русская версия](esim-reader-adapters_ru.md)

## Scope and findings

This review covers open-source LPAs and reader adapters relevant to a single eSIM MiniLPA application. The current Android app is only a remote `/MiniLPA/` WebSocket client. The desktop app runs `lpac` and its reader interface; that does not make the Android app an OMAPI, USB, or BLE LPA yet.

| Project or transport | What the source documents | Implication for eSIM MiniLPA |
| --- | --- | --- |
| [NekokoLPA 2](https://github.com/iebb/NekokoLPA2) | Reader choices include OMAPI, USB CCID, BLE, Telephony/TMAPI through a helper, and remote readers. Its remote RemoCard adapter is a separate protocol. | Useful reference for reader selection and cross-platform UI. Do not treat RemoCard as compatible with `/MiniLPA/`. Inspect each adapter before reuse. |
| [{Open,Easy}EUICC](https://github.com/estkme-group/openeuicc) | Android LPA. EasyEUICC is unprivileged and supports external eUICCs and USB CCID, but not an internal eSIM; OpenEUICC is privileged/system integrated and can access internal eSIMs. OMAPI access can depend on eUICC ARA-M access rules; the documented USB path requires standard T=0 CCID. | A normal downloadable app cannot promise access to every phone's built-in eSIM. Keep system/privileged internal-eUICC support separate from the regular app target. Evaluate external adapter support by exact reader/card pair. |
| [Infineon Android LPA](https://github.com/Infineon/optiga-connect-consumer-lpa-android) | Reference Android LPAd aimed at Infineon OPTIGA Connect Consumer hardware. Its feature list includes profile operations and an Identiv USB CCID reader library. | Useful reference for OMAPI/system integration and USB CCID, but verify target eUICC, Android permissions and each third-party dependency before generalizing it to consumer phones. |
| [lpac](https://github.com/estkme-group/lpac) | Cross-platform LPA implementing profile download and profile/notification management through command-line drivers. | Continue using it as a tested protocol/backend reference. The Android app needs an explicit transport/driver integration; simply bundling the desktop executable is not a suitable Android reader implementation. |
| [EasyLPAC](https://github.com/creamlike1024/EasyLPAC) | Desktop GUI frontend for `lpac`; documents PC/SC, AT, MBIM and QMI reader backends and a configurable 5ber ISD-R AID. | Relevant to desktop compatibility and diagnostics. The 5ber setting is a reminder that matching the transport alone does not guarantee every card firmware is compatible. |
| [9eSIM eLPA](https://github.com/9esim/eLPA) | External ESP32-S3 LPA described as a 9eSIM BLE smart-card reader and port of `lpac`; its repository states that some code follows `lpac` and cJSON licenses while other code is MIT. | A concrete BLE adapter candidate. Audit its current wire protocol, firmware and license boundaries before implementing a client or reusing code. |
| [RemoCard](https://github.com/iebb/remocard) | Android companion for NekokoLPA 2 Remote OMAPI. | A candidate pattern for a companion service, but not a wire-compatible drop-in. Our product requirement remains one main app with Remote as an optional backend. |
| [NekokoLPA features and release notes](https://lpa.nekoko.ee/en/features) | Lists USB CCID, BLE, OMAPI, remote and WebUSB SCRP/WebCard; recent notes also identify FOESIM/7eSIM BLE support and per-reader limitations. | Adapter support must be expressed as a capability matrix, with discovery, permissions, connection, card identity, APDU exchange, and disconnect behavior tested separately. |

NekokoLPA also provides useful product ideas beyond connectivity: profile tags and notes, richer profile details, batch activation-code downloads with retry/export, notification processing and reminders, QR image/text import, and privacy controls for sharing the screen. These belong after the reader and profile operations are reliable; they should use the existing desktop product model where possible rather than creating a second Android-only model.

## Adapter architecture to implement

Keep the Android application as one app. Put each transport behind a small reader interface, then expose only capabilities supported by the selected reader:

1. **Remote backend** — existing MiniLPA WebSocket contract; keep it distinct from RemoCard and other HTTP protocols.
2. **USB CCID** — discover USB devices with Android `UsbManager`, request permission per device, and implement or integrate standard CCID/APDU transport. Validate T=0 and T=1 behavior against actual reader/card pairs before claiming compatibility.
3. **Android OMAPI** — use the platform secure-element service only where the phone exposes the eUICC and grants access. ARA-M rules, app signing identity, carrier/system policy, and OS changes can deny access. Report a precise unsupported/permission state rather than retrying indefinitely.
4. **BLE adapter modules** — implement named adapters for documented device protocols. BLE is not one universal eSIM-reader protocol; pairing, authentication, APDU framing, and firmware update behavior are device-specific. Start with one available target and add a compatibility record for each tested model.
5. **Internal Telephony API** — treat as a separate privileged/vendor integration. Do not promise access through an ordinary third-party app without verifying the device API and authorization requirements.

Each adapter must expose discovery, connect, disconnect, reader identity, APDU capability, and a typed failure result. The LPA/profile layer should not depend on USB, BLE, OMAPI, or network classes. Keep connection credentials in Android Keystore-backed storage when authenticated adapters are introduced; do not persist activation codes in logs or analytics.

Do not copy an adapter implementation until its dependency and license boundary has been reviewed. OpenEUICC is GPL-3.0, `lpac` is multi-licensed, and 9eSIM eLPA documents separate `lpac`, cJSON, and MIT-covered areas.

## Implementation order

1. Extract the current `/MiniLPA/` envelope and timeout behavior into a reusable protocol module and add transport-level tests.
2. Add a backend/reader selector to the main app and keep Remote as a toggleable option.
3. Prototype USB CCID with one documented adapter and one external eUICC; test USB permission lifecycle, APDU round trips, cancellation, and unplug/replug.
4. Prototype OMAPI separately on a device with a known accessible eUICC and record signing/ARA-M constraints. Do not make it a dependency for Remote or USB.
5. Add BLE only against an identified adapter and public protocol or vendor SDK with compatible licensing.
6. Add activation-code QR/text import and profile downloads only after the selected reader path passes tests. Distinguish reject from later/postpone, and verify carrier support before claiming postponement.

## Sources

- [NekokoLPA 2 source](https://github.com/iebb/NekokoLPA2), [feature matrix](https://lpa.nekoko.ee/en/features), and [release notes](https://github.com/iebb/NekokoLPA2/releases)
- [{Open,Easy}EUICC source and compatibility notes](https://github.com/estkme-group/openeuicc)
- [Infineon Android LPA source](https://github.com/Infineon/optiga-connect-consumer-lpa-android)
- [lpac source and supported LPA operations](https://github.com/estkme-group/lpac)
- [EasyLPAC source](https://github.com/creamlike1024/EasyLPAC)
- [9eSIM eLPA source and license notes](https://github.com/9esim/eLPA)
- [RemoCard source](https://github.com/iebb/remocard)
- [Android Open Mobile API reference](https://developer.android.com/reference/android/se/omapi/package-summary)
- [eUICC and eSIM developer manual: Android OMAPI](https://euicc-manual.osmocom.org/docs/android/open-mobile-api/)
