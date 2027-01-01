# Open-source resilience review / بررسی پروژه‌های متن‌باز

**Reviewed:** 2027-01-02  
**Repository:** https://github.com/HunterPrivate/internet-hunter-android

این بررسی گزینشی و مبتنی بر کد و مجوز چند پروژهٔ شناخته‌شده است؛ ادعای بررسی تک‌تک مخازن GitHub نیست.

## Implemented: network-aware route memory

The current single sing-box `VpnService` remains the only full-device VPN owner. The new `AdaptiveRouteMemory` is an original implementation based on design lessons visible in MLMVPN's MAE/FLUX architecture:

- Learn outcomes separately for broad network buckets (Wi-Fi, cellular, Ethernet and address family).
- Rank backups using measured HTTPS latency and recent success/failure history.
- Apply exponential cooldown after repeated failure.
- Keep the user's explicit priority as the cold-start fallback.
- Persist only opaque profile IDs and aggregate health counters. Never persist profile endpoints, SSIDs, BSSIDs, IP addresses, credentials or traffic contents.
- Never mark a route healthy merely because the TUN started; a real HTTPS probe is required.

No MLMVPN source files were copied into this repository.

## Tor Project / Orbot

Official Tor guidance for Iran describes Connection Assist and the WebTunnel, obfs4 and Snowflake transports. Bridge reachability varies by ISP and network type; no transport is guaranteed during a full shutdown.

The app links to the official Persian Tor instructions rather than bundling another VPN service. This is deliberate: Android's full-device VPN slot is already owned by Internet Hunter; launching Orbot/Tor Browser's VPN while this service is active can conflict. Disconnect Internet Hunter before starting a separate full-device VPN.

Official instructions: https://support.torproject.org/fa/tor-browser/circumvention/connecting-from-censored-regions/

## Psiphon

The official Psiphon Android tunnel library exposes local HTTP/SOCKS proxy callbacks and a `HostService.bindToDevice(fileDescriptor)` hook. That makes a future adapter into the existing sing-box TUN plausible without shipping a second full-device `VpnService`.

It is **not enabled in this build**: a production adapter still needs a reviewed Psiphon configuration, correct socket protection, lifecycle/reconnect handling, license notices and device-level validation. The app links to Psiphon's official distribution page; it does not claim that Psiphon is embedded.

Official library: https://github.com/Psiphon-Labs/psiphon-tunnel-core  
Official Android download: https://psiphon.ca/download.html

## Briar

Briar is an emergency communications companion, not an internet-restoration tool. Its official manual says devices can synchronize directly over Bluetooth or Wi-Fi when the internet is down. The app links to the official Briar project; no Briar code is embedded.

Official manual: https://briarproject.org/manual/

## Meshtastic

Meshtastic Android is a client for open-source mesh radios. It is useful when compatible radio hardware is available; installing the Android app alone does not create a radio mesh or restore ordinary internet access.

Official Android client: https://github.com/meshtastic/Meshtastic-Android  
Downloads: https://meshtastic.org/downloads/

## MLMVPN and Bridge-Android

Reviewed repositories:

- https://github.com/mlmvpn/mlmvpn_android
- https://github.com/m4hdisa/Bridge-Android

Both are GPLv3 projects with additional attribution/derivative-work conditions. MLMVPN's own README describes its telemetry and redacted server assets; Bridge's additional terms require a specific attribution in the source description, release page and app UI, and restrict use of its name/logo for derivatives.

This repository does not copy their application code, bundled assets, server lists, bridge addresses or user-data collection. If code from either upstream is added in a later change, its complete license and additional terms must be included and the required in-app/source/release attribution must be honored before distributing a binary.

## Hiddify / sing-box forks

Hiddify's sing-box fork is technically interesting, but replacing the pinned libbox in this app would require a compatible Android AAR, ABI and API verification, and a full regression run. Its current license declaration was not sufficiently clear in the reviewed repository metadata, so no Hiddify fork code is copied or bundled here. Internet Hunter continues to use its pinned `libbox-android` dependency.

## Hard limits

A VPN client needs at least one reachable relay, proxy, bridge or other ingress path outside the filtered network. If all international routes and alternative transports are unavailable, an Android app alone cannot recreate them. Briar/Meshtastic can preserve local communication but do not provide general internet access.

## Validation state

The route-memory planner has JVM unit tests. GitHub Actions must pass Android SDK setup, Gradle unit tests and APK packaging before the resulting APK can be called build-verified. A physical-device test is still required for real networks in Iran and for the Samsung Android installation target.
