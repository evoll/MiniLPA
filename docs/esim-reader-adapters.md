# eSIM reader and adapter review

[Русская версия](esim-reader-adapters_ru.md)

## Scope and findings

This review covers open-source LPAs and reader adapters relevant to a single eSIM MiniLPA application. Android supports the remote `/MiniLPA/` WebSocket client and an experimental local USB CCID backend that runs the pinned LPAC runtime, alongside a diagnostic reader-discovery/ATR probe. The backend is wired to profile and notification operations in the main UI, but has not been validated with physical hardware. Built-in Android eUICC access remains a separate integration.

| Project or transport | What the source documents | Implication for eSIM MiniLPA |
| --- | --- | --- |
| [NekokoLPA 2](https://github.com/iebb/NekokoLPA2) | Reader choices include OMAPI, USB CCID, BLE, Telephony/TMAPI through a helper, and remote readers. Its remote RemoCard adapter is a separate protocol. | Useful reference for reader selection and cross-platform UI. Do not treat RemoCard as compatible with `/MiniLPA/`. Inspect each adapter before reuse. |
| [{Open,Easy}EUICC](https://github.com/estkme-group/openeuicc) | Android LPA. EasyEUICC is unprivileged and supports external eUICCs and USB CCID, but not an internal eSIM; OpenEUICC is privileged/system integrated and can access internal eSIMs. OMAPI access can depend on eUICC ARA-M access rules; the documented USB path requires standard T=0 CCID. | A normal downloadable app cannot promise access to every phone's built-in eSIM. Keep system/privileged internal-eUICC support separate from the regular app target. Evaluate external adapter support by exact reader/card pair. |
| [Infineon Android LPA](https://github.com/Infineon/optiga-connect-consumer-lpa-android) | Reference Android LPAd aimed at Infineon OPTIGA Connect Consumer hardware. Its feature list includes profile operations and an Identiv USB CCID reader library. | Useful reference for OMAPI/system integration and USB CCID, but verify target eUICC, Android permissions and each third-party dependency before generalizing it to consumer phones. |
| [lpac](https://github.com/estkme-group/lpac) | Cross-platform LPA implementing profile download and profile/notification management through command-line drivers. | Continue using it as a tested protocol/backend reference. The Android app needs an explicit transport/driver integration; simply bundling the desktop executable is not a suitable Android reader implementation. |
| [ccid-android](https://github.com/omerbustun/ccid-android/tree/e9c03c606ac9926065083dc99fa6f2c30bd08738) | Reviewed and vendored revision `e9c03c6` (2026-08-31). Its README describes CCID framing, all 14 bulk-OUT commands, host-side T=0/T=1, discovery and permission handling, slot events, and PIN-pad readers; it includes JVM tests for protocol layers. It is Apache-2.0, has no published package, and multiple paths remain untested on hardware. | Used by an experimental USB local backend that discovers readers, requests permission, and provides card APDUs to LPAC. It remains a low-level card transport; no reader/eUICC pair has been validated. Source is pinned under `third_party/ccid-android/`. |
| [EasyLPAC](https://github.com/creamlike1024/EasyLPAC) | Desktop GUI frontend for `lpac`; documents PC/SC, AT, MBIM and QMI reader backends and a configurable 5ber ISD-R AID. | Relevant to desktop compatibility and diagnostics. The 5ber setting is a reminder that matching the transport alone does not guarantee every card firmware is compatible. |
| [9eSIM eLPA](https://github.com/9esim/eLPA) | External ESP32-S3 LPA described as a 9eSIM BLE smart-card reader and port of `lpac`; its repository states that some code follows `lpac` and cJSON licenses while other code is MIT. | A concrete BLE adapter candidate. Audit its current wire protocol, firmware and license boundaries before implementing a client or reusing code. |
| [RemoCard](https://github.com/iebb/remocard) | Android companion for NekokoLPA 2 Remote OMAPI. | A candidate pattern for a companion service, but not a wire-compatible drop-in. Our product requirement remains one main app with Remote as an optional backend. |
| [HyperLPA](https://github.com/FreeTeaspoon/HyperLPA) | Native Android LPA using OpenEUICC and `lpac`, with compatible internal, USB and Bluetooth reader paths. | A close Android product reference for native UX and backend separation. Its current hardware claims still need validation against exact adapters before we borrow compatibility labels. |
| [lpa-gtk / eSIM Manager](https://codeberg.org/lucaweiss/lpa-gtk) | Linux mobile GUI built around `lpac`, currently documented for Qualcomm phones with QMI/QRTR. | Useful reference for profile operations and Linux/mobile UI; it does not solve Android eUICC permissions or USB/BLE access. |
| [OpenUI for U60 Pro](https://github.com/acloudpeng/U60Pro-OpenUI) | Router UI and agent use `lpac` to manage removable eUICCs through modem access. | Relevant to future router/modem backends; keep it separate from Android OMAPI and do not assume all modem firmware passes APDUs. |
| [NekokoLPA features and release notes](https://lpa.nekoko.ee/en/features) | Lists USB CCID, BLE, OMAPI, remote and WebUSB SCRP/WebCard; recent notes also identify FOESIM/7eSIM BLE support and per-reader limitations. | Adapter support must be expressed as a capability matrix, with discovery, permissions, connection, card identity, APDU exchange, and disconnect behavior tested separately. |
| [eSIM Manager](https://github.com/hupochun/Esim-Manager) | A separate Android root-manager module advertises OpenEUICC-like profile operations and drivers for USB CCID, QMI, AT and OMAPI. | Study its driver/API boundaries and security model. It is a privileged system module, not a regular-app implementation or a dependency to adopt without independent source and security review. |

## Physical cards, reader modules, and privileged modules

“eSIM adapter” covers several different products. A removable programmable eUICC card (for example 5ber, eSIM.me, eSTK.me, or 9eSIM) is the card holding profiles. A USB CCID reader or BLE reader is the transport that lets an LPA send APDUs to that card. A modem interface (AT, QMI, or MBIM) is another transport. A Magisk/APatch/KernelSU module changes privileged access on a rooted phone; it is not itself an eUICC card or a generic reader protocol.

| Adapter / module family | Access path evidenced in upstream projects | Compatibility implications |
| --- | --- | --- |
| 5ber removable eUICC | SIM-slot path or USB/PC/SC reader; `lpac` exposes a custom ISD-R AID setting and its issue tracker records a 5ber-specific AID. | Probe the card and use a configurable AID; do not assume the default AID or that every 5ber card revision behaves the same. |
| eSIM.me removable eUICC | Standard card transport through a phone/modem or PC/SC reader is reported by `lpac` ecosystem projects. | Test card revision, ARA-M access rules, modem passthrough and ISD-R selection independently. Vendor app compatibility does not prove third-party LPA access. |
| eSTK.me removable eUICC and RED reader | NekokoLPA2 lists the ESTKme-RED dual-mode reader; the project also reports an eSTK.me USB/BLE path. | USB and BLE are separate transports. BLE pairing/protocol and card access must each be tested; do not infer them from CCID support. |
| 9eSIM cards and readers | The vendor documents USB-C PC/SC readers and an open-source ESP32-S3 BLE LPA/reader project. NekokoLPA2 release notes list legacy 9eSIM BLE and FOESIM/7eSIM BLE support. | Keep USB PC/SC, legacy BLE and newer BLE/ECP targets as distinct adapter implementations until wire compatibility is verified. |
| Generic USB CCID | OpenEUICC documents standard USB CCID with T=0; Infineon documents specific Identiv models; desktop `lpac` can use PC/SC. | “CCID” alone is not enough: protocol level, T=0/T=1, reader firmware, Android USB host support, and card AID all matter. |
| Root/system Android modules | OpenEUICC system integration, Nekoko OTBridge/rooted flavors, and third-party eSIM Manager expose paths unavailable to normal apps. | Keep privileged builds optional and isolated from the normal APK. Root access does not bypass all ARA-M, vendor firmware, or modem restrictions. |

These are upstream-documented paths, not eSIM MiniLPA compatibility claims. No physical adapter has been validated by this project yet. Record exact card/reader model, hardware revision, firmware, host OS, transport, LPA version, and tested operations before marking a combination supported.

NekokoLPA also provides useful product ideas beyond connectivity: profile tags and notes, richer profile details, batch activation-code downloads with retry/export, notification processing and reminders, QR image/text import, and privacy controls for sharing the screen. These belong after the reader and profile operations are reliable; they should use the existing desktop product model where possible rather than creating a second Android-only model.

## Adapter architecture and remaining work

Keep the Android application as one app. Put each transport behind a small reader interface, then expose only capabilities supported by the selected reader:

1. **Remote backend** — existing MiniLPA WebSocket contract; keep it distinct from RemoCard and other HTTP protocols.
2. **USB CCID** — the experimental probe checks `FEATURE_USB_HOST`, discovers devices with Android `UsbManager`, requests per-device user permission, and reads ATR through the vendored CCID transport. The local backend is connected to LPAC APDU and HTTPS callbacks and to profile/notification operations in the main UI. Android grants USB permission only until the device disconnects, so replug requires discovery and authorization again. No physical reader/eUICC pair has been validated; validate a named pair before claiming compatibility.
3. **Android OMAPI** — check the OMAPI UICC feature on Android 11+ and use the platform secure-element service only where the phone exposes the eUICC and grants access. An available OMAPI reader does not by itself grant LPA profile-management rights: `EuiccManager` operations require the relevant system permission or carrier privileges, and UICC access rules can restrict channels and APDUs. ARA-M rules, app signing identity, carrier/system policy, and OS changes can deny access. Report a precise unsupported/permission state rather than retrying indefinitely.
4. **BLE adapter modules** — implement named adapters for documented device protocols. BLE is not one universal eSIM-reader protocol; pairing, authentication, APDU framing, and firmware update behavior are device-specific. Start with one available target and add a compatibility record for each tested model.
5. **Internal Telephony API** — treat as a separate privileged/vendor integration. Do not promise access through an ordinary third-party app without verifying the device API and authorization requirements.

Each adapter must expose discovery, connect, disconnect, reader identity, APDU capability, and a typed failure result. The LPA/profile layer should not depend on USB, BLE, OMAPI, or network classes. Keep connection credentials in Android Keystore-backed storage when authenticated adapters are introduced; do not persist activation codes in logs or analytics.

Do not copy an adapter implementation until its dependency and license boundary has been reviewed. OpenEUICC is GPL-3.0, `lpac` is multi-licensed, and 9eSIM eLPA documents separate `lpac`, cJSON, and MIT-covered areas.

## Android LPAC process bridge

The pinned LPAC `2.3.0` revision [`c2fcf5e4b21c712d54e35a11da2ad9ad134fb821`](https://github.com/estkme-group/lpac/tree/c2fcf5e4b21c712d54e35a11da2ad9ad134fb821) contains both `stdio` APDU and HTTP drivers. With `LPAC_APDU=stdio` and `LPAC_HTTP=stdio`, LPAC exchanges newline-delimited JSON over its standard input/output. In this revision, both drivers are statically linked into the `lpac` executable; they are not separate shared libraries. A reproducible PowerShell build script cross-compiles this executable for Android `arm64-v8a` and `x86_64`, and Gradle checks it and its license texts before APK assembly. Android extracts the runtime to app-private storage and exposes one serialized JSONL process dispatcher.

The APDU driver sends `type: "apdu"` with `payload.func` (`connect`, `disconnect`, `logic_channel_open`, `logic_channel_close`, or `transmit`) and hex-encoded `payload.param`; Android replies with `type: "apdu"`, an `ecode`, and response `data` in hex when present. The HTTP driver sends `type: "http"` with `url`, hex `tx`, and `headers`; Android replies with `rcode` and hex `rx`. The two drivers share the process streams, so one serialized dispatcher must read each line, route by `type`, perform one operation, and write exactly one matching response line. Keep stdout exclusively for protocol messages and do not persist APDUs, HTTP bodies, activation codes, or tokens in logs.

The Android app extracts the packaged executable into app-private storage and has a process supervisor with one serialized JSONL dispatcher. An internal USB CCID handler now maps LPAC connect/disconnect, logical-channel and transmit requests onto a retained reader session, including ISO logical-channel CLA encoding. The combined APDU/HTTP dispatcher is used by a USB local `LpaBackend`, which invokes LPAC operations and is selectable by turning the Remote switch off. Its HTTP callback uses HTTPS with platform certificate validation and bounded request/response sizes. Permission lifecycle, APDU round trips and profile operations still require validation with a named reader/eUICC pair. The pinned LPAC 2.3.0 source also has a documented stdio APDU Boolean-return regression; the reproducible build script corrects and checks the three affected conditionals before building.

## Implementation order

1. Validate the authenticated Remote transport against the integrated service.
2. Improve reader selection based on USB CCID hardware validation; keep Remote as a toggleable option.
3. Improve reader/backend selection; test permission lifecycle, APDU round trips, cancellation, and unplug/replug with one documented reader/eUICC pair.
4. Prototype OMAPI separately on a device with a known accessible eUICC and record signing/ARA-M constraints. Do not make it a dependency for Remote or USB.
5. Add BLE only against an identified adapter and public protocol or vendor SDK with compatible licensing.
6. Add local-reader activation-code import and profile downloads only after the selected reader path passes tests. Remote accepts pasted or QR-scanned activation codes through the authenticated backend. Distinguish reject from later/postpone, and verify carrier support before claiming postponement.

## Sources

- [NekokoLPA 2 source](https://github.com/iebb/NekokoLPA2), [feature matrix](https://lpa.nekoko.ee/en/features), and [release notes](https://github.com/iebb/NekokoLPA2/releases)
- [NekokoLPA 2 reader compatibility notes](https://github.com/iebb/NekokoLPA2/wiki/Getting-Started) and [root integration](https://github.com/iebb/NekokoLPA2/blob/master/docs/android-root.md)
- [{Open,Easy}EUICC source and compatibility notes](https://github.com/estkme-group/openeuicc)
- [Infineon Android LPA source](https://github.com/Infineon/optiga-connect-consumer-lpa-android)
- [lpac source and supported LPA operations](https://github.com/estkme-group/lpac)
- [lpac stdio APDU driver at reviewed revision `b93436b`](https://github.com/estkme-group/lpac/blob/b93436bd0cf3729f4553bffebce360137468c087/driver/apdu/stdio.c), [stdio HTTP driver](https://github.com/estkme-group/lpac/blob/b93436bd0cf3729f4553bffebce360137468c087/driver/http/stdio.c), and [usage documentation](https://github.com/estkme-group/lpac/blob/b93436bd0cf3729f4553bffebce360137468c087/docs/USAGE.md)
- [ccid-android source at reviewed revision `e9c03c6`, usage, and Apache-2.0 license](https://github.com/omerbustun/ccid-android/tree/e9c03c606ac9926065083dc99fa6f2c30bd08738)
- [EasyLPAC source](https://github.com/creamlike1024/EasyLPAC)
- [9eSIM eLPA source and license notes](https://github.com/9esim/eLPA)
- [RemoCard source](https://github.com/iebb/remocard)
- [HyperLPA source](https://github.com/FreeTeaspoon/HyperLPA)
- [lpa-gtk source](https://codeberg.org/lucaweiss/lpa-gtk)
- [OpenUI eSIM implementation](https://github.com/acloudpeng/U60Pro-OpenUI/blob/main/docs/ESIM.md)
- [eSIM Manager source](https://github.com/hupochun/Esim-Manager) (root module; advertised feature claims have not been independently validated by eSIM MiniLPA)
- [GSMA SGP.22 v2.6.1](https://www.gsma.com/solutions-and-impact/technologies/esim/gsma_resources/sgp-22-technical-specification-v2-6-1/) (Activation Code and zero-length MatchingID rules)
- [GSMA SGP.22 v2.7](https://www.gsma.com/solutions-and-impact/technologies/esim/gsma_resources/sgp-22-v2-7/) (current consumer RSP specification)
- [Android Open Mobile API reference](https://developer.android.com/reference/android/se/omapi/package-summary)
- [Android OMAPI reader support](https://developer.android.com/guide/topics/connectivity/omapi), [USB host permissions](https://developer.android.com/develop/connectivity/usb/host), and [`EuiccManager` authorization requirements](https://developer.android.com/reference/android/telephony/euicc/EuiccManager)
- [eUICC and eSIM developer manual: Android OMAPI](https://euicc-manual.osmocom.org/docs/android/open-mobile-api/)
