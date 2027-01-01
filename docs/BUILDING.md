# Building Internet Hunter

## Toolchain pinned in this source package

| Component | Version |
|---|---:|
| Android Gradle Plugin | 9.4.1 |
| Gradle | 9.8.1 |
| Kotlin Compose compiler plugin | 2.5.0 |
| Android compile SDK | 37 |
| Android target SDK | 36 |
| Minimum SDK | 26 |
| JDK | 21 |
| Compose BOM | 2026.09.00 |
| sing-box libbox Android | 1.14.13 |

Gradle 9.8.1 stays inside the published Kotlin 2.5.0 support range. Android Gradle Plugin 9.4 requires at least Gradle 9.6. Use a newer compatible Gradle/Kotlin/AGP matrix only after updating and validating it together.

## GitHub Actions

`.github/workflows/android.yml` installs JDK 21 and Android SDK platform 37.0/build-tools 37.0.0 (compile SDK); targetSdk remains 36, provisions Gradle 9.8.1, runs `testDebugUnitTest` and `assembleDebug`, and uploads the debug APK. No release keystore is committed or required for this workflow.

## Local command

```bash
gradle --no-daemon testDebugUnitTest assembleDebug
```

The output path is `app/build/outputs/apk/debug/app-debug.apk`.

## Release signing

Release signing is intentionally not enabled in the initial workflow. Before adding it:

1. Create a dedicated release keystore outside the repository.
2. Store the keystore and passwords only as protected GitHub Actions secrets.
3. Add a release workflow that writes the keystore to a temporary runner path, signs the release variant, and removes the temporary file in an `always()` cleanup step.
4. Never print secret values, include a signing bundle in source ZIPs, or reuse the user's BULLX signing material.
5. Generate and publish a SHA-256 checksum beside every release APK.

## Architecture compatibility

The `libbox-android` 1.14.13 release declares minSdk 24 and supports ARM64, ARMv7, x86_64, and x86. This app selects minSdk 26 so the share-link parser can use the platform `java.util.Base64` implementation without extra compatibility dependencies. The app builds ARM64, ARMv7 and x86_64 variants; the Samsung A15 uses ARM64.
