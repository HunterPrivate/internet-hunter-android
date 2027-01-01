# Privacy and security notes

## Data stored on the device

- Profile label, protocol name, priority and creation timestamp are stored as metadata.
- The profile's complete JSON configuration is encrypted before persistence using AES-GCM.
- The AES key is generated in Android Keystore and is not placed in the repository or exported by the app.
- Android Auto Backup is disabled in the application manifest.
- Adaptive route learning stores only a broad network bucket (Wi-Fi/cellular/Ethernet, metering class and address-family class), opaque local profile IDs, aggregate success/failure counts, average latency and cooldown timestamps in app-private SharedPreferences.
- It does not store SSIDs, BSSIDs, IP addresses, DNS values, server hostnames, proxy credentials, location or packet/traffic contents. Route-learning data remains on the device and is not uploaded.

## Network activity

- The selected profile is sent to the embedded sing-box engine to establish the VPN tunnel.
- The app performs HTTPS checks against Cloudflare and Google connectivity endpoints. It uses no credentials for these probes and does not upload the profile configuration.
- The currently selected public test endpoints are visible in `ConnectivityProbe.kt` and can be changed in source.
- Tor, Psiphon, Briar and Meshtastic are not bundled as active tunnel engines in this preview. The emergency card opens official guidance/download pages.
- A separate Tor/Psiphon VPN app may replace or conflict with Internet Hunter because Android allows only one active full-device VPN service per user/profile. Disconnect this app before starting another VPN.

## Logs and diagnostics

The app does not intentionally write profile payloads, user/password fields, UUIDs, subscription URLs, or cryptographic keys to logs. The current preview does not implement a diagnostics export function.

## Threats and limitations

- A VPN provider can observe traffic metadata and, for unencrypted application traffic, may observe content. Use a provider you trust and prefer end-to-end HTTPS.
- A malicious or malformed configuration may route traffic unexpectedly. Import only profiles from trusted providers and inspect full sing-box JSON before use.
- AES-GCM protects local profile blobs at rest, but it does not protect an unlocked device from a malicious app or a person who has access to the unlocked phone.
- The app does not defeat a complete loss of upstream connectivity. If the device has no route to an external network, no tunnel profile can create one.
- Android permits only one active VPN service per user/profile. Another full-device VPN may replace or conflict with this app.

## Deletion

Use the delete icon beside a profile to delete its encrypted record. Clearing app storage or uninstalling the app removes the local profile repository and its Keystore key according to Android's app-data lifecycle.
