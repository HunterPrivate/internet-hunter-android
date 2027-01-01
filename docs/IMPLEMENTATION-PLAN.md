# INTERNET HUNTER — implementation status and next steps

**Version:** 0.1.0 engineering preview  
**Platform:** Kotlin / Jetpack Compose, Android API 26–37  
**VPN engine:** sing-box libbox Android 1.14.13  
**Target device:** Samsung Galaxy A15 (ARM64)

## Implemented in this source package

1. **Android shell and CI** — app module, Android 17/API 37 compile and target, foreground service declaration, JDK 21 / Gradle 9.8.1 workflow, debug artifact upload.
2. **Profile management** — paste and file import for VLESS, VMess, Trojan, Hysteria2, TUIC, Shadowsocks and full sing-box JSON; explicit rejection of unsupported transports, plugin options, insecure TLS flags and legacy DNS schema.
3. **Encrypted storage** — AES-GCM encrypted profile JSON with a non-exportable Android Keystore key; non-secret profile metadata stored separately.
4. **Tunnel lifecycle** — explicit Android VPN consent, foreground `VpnService`, libbox initialization, TUN interface configuration, physical-network monitoring, protected engine sockets and clean stop hooks.
5. **Connectivity and recovery** — periodic HTTPS reachability check, three-failure threshold, priority-ordered profile trials, settle delay, cooldown and rollback to the previous profile if all backups fail.
6. **User interface and emergency guidance** — Persian RTL dashboard, real verified/unverified state, profile management, connect/disconnect and separate Tor Browser download page.
7. **Privacy and documentation** — GPL-3.0 and upstream notices, privacy notes, Persian guide, build instructions and release checklist.

## Remaining work before an installable preview can be certified

1. Create a **new private GitHub repository** named `internet-hunter-android` and push this source package. Do not reuse the unrelated BULLX repository.
2. Run `.github/workflows/android.yml`. The required result is a green `testDebugUnitTest` + `assembleDebug` job and the `internet-hunter-android-debug` artifact.
3. Install the downloaded debug APK on the Samsung A15. Verify VPN consent, Wi-Fi/mobile handover, stop/restart, background behavior, power restrictions and process death.
4. Test with at least two valid provider profiles and confirm real profile failover, rollback and accurate HTTPS status. No public test profile or server is bundled.
5. Review the dependency/license notices and security checklist before any signed release. Release signing is intentionally not configured in this preview.

## Local verification performed

- 19 Python contract tests pass.
- Kotlin failover coordinator was compiled and smoke-tested in isolation.
- Full Android Gradle build has **not** been run in the current container because Android SDK, `android.jar` and Gradle are unavailable. A successful CI run is still required.

## Non-goals and hard limits

- This app does not supply free VPN servers or generate working credentials.
- Failover can only move between profiles that the user has imported; it cannot invent a route when every provider is unreachable.
- A total upstream/international connectivity blackout cannot be repaired by an Android VPN app alone.
- Tor Browser is a separate browser route, not a simultaneous second full-device VPN.
