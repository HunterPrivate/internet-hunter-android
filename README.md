# INTERNET HUNTER — Android

**Version:** 0.1.0 (engineering preview)  
**Language/UI:** Kotlin + Jetpack Compose  
**VPN engine:** sing-box `libbox-android` 1.14.13  
**Compile SDK:** Android API 37.0  
**Target SDK:** Android API 36; minimum Android 8.0 / API 26  
**License:** GPL-3.0-or-later

Internet Hunter is an Android VPN profile manager with an embedded sing-box engine, encrypted local profile storage, end-to-end HTTPS reachability checks, and cautious failover between user-imported profiles.

> **This app does not provide VPN servers, free proxy accounts, or guaranteed connectivity.** It can only connect through a working profile that the user supplies. A full international network blackout cannot be repaired by a VPN application alone.

## Current preview capabilities

- Import one or more proxy share links by paste, or import a full sing-box JSON file.
- Supported share links: VLESS, VMess, Trojan, Hysteria2/Hy2, TUIC, and Shadowsocks.
- Add a TUN inbound to compatible full sing-box JSON documents when one is absent.
- Store profile payloads encrypted with AES-GCM; encryption keys are held by Android Keystore.
- Request Android's explicit VPN permission and run one foreground `VpnService` tunnel.
- Test real HTTPS endpoints through the active tunnel before showing a verified-online state.
- After three consecutive HTTPS failures, rank backup profiles by recent, network-specific success, latency and cooldown; verify each path before promotion and restore the previous profile if every alternate fails. Health learning stores only profile IDs and aggregate metrics, never server addresses or credentials.
- Open official Tor bridge guidance for Iran, Psiphon downloads, and separate Briar/Meshtastic emergency-communications resources.

## Not yet included / not yet certified

- No bundled VPN server or public free profile list.
- No automatic subscription URL updater, QR scanner, clipboard watcher, or configuration scraper.
- No embedded Tor/Orbot tunnel. Android allows one active VPN service per user/profile; stop Internet Hunter before starting another full-device VPN.
- No release signing key, signed release APK, or Play Store publication.
- No physical Samsung A15 / Android 17 QA report yet.
- The complete Android Gradle build has not yet been executed in this local environment. GitHub Actions is configured to compile, run unit tests, and upload a debug APK; a green CI run is still required before treating the APK as tested.

## Build in GitHub Actions

1. Use the existing public repository `HunterPrivate/internet-hunter-android`.
2. Upload/push this source tree to its default branch.
3. Open **Actions → Android build and test** and run the workflow, or push a commit.
4. After the run succeeds, download the `internet-hunter-android-debug` artifact and install `app-debug.apk` on an ARM64 Android device.
5. The first connection requires importing a trusted profile, selecting it, and approving Android's VPN prompt.

The workflow uses JDK 21, Android SDK platform 37.0 and build-tools 37.0.0, Gradle 9.8.1, and uploads a debug-only APK. It does not use or print signing secrets.

## Build locally

Requirements: JDK 21, Android SDK platform 36 and build-tools 36.0.0, Gradle 9.8.1, and network access to Google Maven, Maven Central, Gradle Plugin Portal, and JitPack.

```bash
gradle --no-daemon testDebugUnitTest assembleDebug
```

Expected output:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## First-use guidance

1. Install the debug APK.
2. Obtain a configuration from a provider or administrator you trust. Do not copy unknown credentials from public channels.
3. In Internet Hunter, paste a share link or import a sing-box JSON file.
4. Select the profile and press **Connect**.
5. Approve the Android VPN permission prompt.
6. Wait for the HTTPS test. “Tunnel started” without a successful HTTPS probe is not presented as verified internet access.

## Security model

- Profile payloads are encrypted using AES/GCM/NoPadding with a random IV and a non-exportable Android Keystore key.
- Android Auto Backup is disabled to avoid copying profile metadata/secrets to cloud backup unintentionally.
- Full profile contents are not written to logs or analytics.
- The VPN service does not request root access, SSH agent access, or privileged bridge functionality.
- Only HTTPS health checks are used; redirects are disabled to avoid treating a captive portal as successful connectivity.

Read [Privacy](docs/PRIVACY.md), [Persian user guide](docs/USER-GUIDE-FA.md), [open-source resilience research](docs/OPEN-SOURCE-RESILIENCE.md), and [release checklist](docs/RELEASE-CHECKLIST.md) before distribution.

## Upstream notices

The embedded libbox library is the official prebuilt sing-box Android AAR distributed by `singbox-libbox/libbox-android` under GPL-3.0. Its 1.14.13 release lists Android ABIs and the artifact SHA-256. See [Third-party notices](THIRD-PARTY-NOTICES.md).
