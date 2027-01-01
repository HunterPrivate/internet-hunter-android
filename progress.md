# INTERNET HUNTER — implementation ledger

- Workspace: `/mnt/data/internet-hunter-project`.
- Product: Android-only VPN profile manager and failover client for Samsung A15 / Android 17.
- Server model: no VPS, VPN account, or default server is bundled. The user must import trusted, working profiles.
- Android engine: official `com.github.singbox-libbox:libbox-android:1.14.13` dependency; GPL-3.0 notices are included.
- Implemented: Compose RTL interface, profile import/parser, AES-GCM profile vault backed by Android Keystore, foreground `VpnService`, libbox setup and lifecycle, live HTTPS reachability probes, failover with rollback/cooldown, separate Tor download guidance, and GitHub Actions debug APK workflow.
- Hardening: legacy sing-box DNS config and unsupported/unsafe share-link options are rejected instead of silently rewritten; stale service state expires; disconnect remains available while a tunnel is unverified.
- Local verification: 19 Python contract tests pass. Kotlin core smoke verification passed in the working environment. XML and workflow syntax checks are run before packaging.
- Not verified: full Gradle Android compilation, libbox binary linkage on an Android runner, installation on a Samsung A15, real-provider connectivity, and a release-signed APK.
- Environment limitation: the current container has no Android SDK, no `android.jar`, and no Gradle executable. The CI workflow is provided to compile/tests/upload the debug APK in a new private repository.
- Repository limitation: no GitHub repository-creation operation is exposed to this session; the only accessible repo is the unrelated private BULLX project. It was not modified. Create a separate private `internet-hunter-android` repository before pushing this package.
