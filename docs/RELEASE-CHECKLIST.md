# Release acceptance checklist

## Build and compatibility
- [ ] GitHub Actions completes `testDebugUnitTest` and `assembleDebug` without warnings treated as errors.
- [ ] APK installs on Android 8/API 26 and Android 17/API 37.
- [ ] Samsung A15 ARM64 connects and disconnects without crash.
- [ ] App resumes correctly after activity recreation and process restart.

## VPN lifecycle
- [ ] Android VPN consent accepted / denied flows are verified.
- [ ] VPN revoked from system settings stops the engine and updates UI.
- [ ] Another VPN / Orbot starting replaces the active tunnel safely.
- [ ] `openTun` correctly handles IPv4, IPv6, DNS, MTU and route exclusions.
- [ ] Wi-Fi to mobile-data handover updates the default interface.

## Profile import and storage
- [ ] Valid VLESS Reality/TLS, VMess WS/TLS, Trojan, Hysteria2, TUIC, Shadowsocks and full sing-box JSON cases tested against real providers.
- [ ] Invalid URI, unsupported scheme, malformed JSON, unknown outbound and oversized input are rejected safely.
- [ ] Encrypted profile payload cannot be read as plaintext from app preferences.
- [ ] Delete operation removes metadata and encrypted blob.

## Connectivity and failover
- [ ] DNS failure, TLS failure, captive portal, provider offline, and total upstream blackout show correct non-connected state.
- [ ] Three consecutive failures trigger failover, not one transient timeout.
- [ ] Cooldown prevents route switching loops.
- [ ] No candidate available remains visibly disconnected.
- [ ] A recovered active route does not oscillate rapidly.

## Privacy and release security
- [ ] No UUIDs, passwords, private keys, share links, or raw configs in Logcat or CI logs.
- [ ] Release signing keystore and credentials are only in GitHub Secrets.
- [ ] APK permissions are reviewed; no root, SMS, contacts, location, accessibility or background collection permissions are added.
- [ ] Dependency and license notices are checked.
- [ ] APK SHA-256 and release notes are published.
- [ ] User guide clearly states no bundled servers and the total-outage limitation.

## Current status

A subset of source-level checks passes locally. The Android Gradle build, device tests, real-provider tests, release signing and release checklist are **not yet completed**. Do not distribute this preview as a production VPN client until all relevant items are checked.
