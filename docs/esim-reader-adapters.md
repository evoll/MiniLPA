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
| [ccid-android](https://github.com/omerbustun/ccid-android/tree/e9c03c606ac9926065083dc99fa6f2c30bd08738) | The reviewed upstream revision is `e9c03c6` (2026-08-31). Its README describes CCID framing, all 14 bulk-OUT commands, host-side T=0/T=1, discovery and permission handling, slot events, and PIN-pad readers; it includes JVM tests for protocol layers. It is Apache-2.0, but no package is published and multiple paths remain untested on hardware. | The closest language and platform fit for a USB prototype. It is a low-level card transport, not an LPA; do not adopt it as a dependency until the exact source revision and API are reviewed and a real CCID/eUICC pair is tested. A future integration must vendor or include the pinned source rather than depend on the unpublished Maven coordinate. |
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

## Adapter architecture to implement

Keep the Android application as one app. Put each transport behind a small reader interface, then expose only capabilities supported by the selected reader:

1. **Remote backend** — existing MiniLPA WebSocket contract; keep it distinct from RemoCard and other HTTP protocols.
2. **USB CCID** — check `FEATURE_USB_HOST`, discover devices with Android `UsbManager`, and request user permission for each device. Android grants that permission only until the device disconnects, so replug must repeat discovery and authorization. Implement or integrate standard CCID/APDU transport. Evaluate [ccid-android](https://github.com/omerbustun/ccid-android) as a prototype candidate, not an assumed production dependency: its source describes missing publication and unexercised hardware paths. Start with one standard T=0 CCID reader/card pair; add T=1 only after validating actual reader/card pairs.
3. **Android OMAPI** — check the OMAPI UICC feature on Android 11+ and use the platform secure-element service only where the phone exposes the eUICC and grants access. An available OMAPI reader does not by itself grant LPA profile-management rights: `EuiccManager` operations require the relevant system permission or carrier privileges, and UICC access rules can restrict channels and APDUs. ARA-M rules, app signing identity, carrier/system policy, and OS changes can deny access. Report a precise unsupported/permission state rather than retrying indefinitely.
4. **BLE adapter modules** — implement named adapters for documented device protocols. BLE is not one universal eSIM-reader protocol; pairing, authentication, APDU framing, and firmware update behavior are device-specific. Start with one available target and add a compatibility record for each tested model.
5. **Internal Telephony API** — treat as a separate privileged/vendor integration. Do not promise access through an ordinary third-party app without verifying the device API and authorization requirements.

Each adapter must expose discovery, connect, disconnect, reader identity, APDU capability, and a typed failure result. The LPA/profile layer should not depend on USB, BLE, OMAPI, or network classes. Keep connection credentials in Android Keystore-backed storage when authenticated adapters are introduced; do not persist activation codes in logs or analytics.

Do not copy an adapter implementation until its dependency and license boundary has been reviewed. OpenEUICC is GPL-3.0, `lpac` is multi-licensed, and 9eSIM eLPA documents separate `lpac`, cJSON, and MIT-covered areas.

## Implementation order

1. Add transport-level validation for the shared `/MiniLPA/` protocol module.
2. Add a backend/reader selector to the main app and keep Remote as a toggleable option.
3. Prototype USB CCID with one documented adapter and one external eUICC; test USB permission lifecycle, APDU round trips, cancellation, and unplug/replug.
4. Prototype OMAPI separately on a device with a known accessible eUICC and record signing/ARA-M constraints. Do not make it a dependency for Remote or USB.
5. Add BLE only against an identified adapter and public protocol or vendor SDK with compatible licensing.
6. Add local-reader activation-code import and profile downloads only after the selected reader path passes tests. Remote accepts pasted or QR-scanned activation codes through the authenticated backend. Distinguish reject from later/postpone, and verify carrier support before claiming postponement.

## Sources

- [NekokoLPA 2 source](https://github.com/iebb/NekokoLPA2), [feature matrix](https://lpa.nekoko.ee/en/features), and [release notes](https://github.com/iebb/NekokoLPA2/releases)
- [NekokoLPA 2 reader compatibility notes](https://github.com/iebb/NekokoLPA2/wiki/Getting-Started) and [root integration](https://github.com/iebb/NekokoLPA2/blob/master/docs/android-root.md)
- [{Open,Easy}EUICC source and compatibility notes](https://github.com/estkme-group/openeuicc)
- [Infineon Android LPA source](https://github.com/Infineon/optiga-connect-consumer-lpa-android)
- [lpac source and supported LPA operations](https://github.com/estkme-group/lpac)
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
