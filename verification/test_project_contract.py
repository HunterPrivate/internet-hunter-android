from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]

class ProjectContractTest(unittest.TestCase):
    def test_android_vpn_service_is_declared_and_not_exported_without_permission(self):
        manifest = (ROOT / "app/src/main/AndroidManifest.xml").read_text(encoding="utf-8")
        self.assertIn('android:name=".vpn.HunterVpnService"', manifest)
        self.assertIn('android:permission="android.permission.BIND_VPN_SERVICE"', manifest)
        self.assertIn('android:allowBackup="false"', manifest)

    def test_profile_secrets_use_android_keystore_and_gcm(self):
        store = (ROOT / "app/src/main/java/org/internethunter/android/profiles/EncryptedProfileStore.kt").read_text(encoding="utf-8")
        self.assertIn('"AndroidKeyStore"', store)
        self.assertIn('"AES/GCM/NoPadding"', store)
        self.assertIn('KeyProperties.BLOCK_MODE_GCM', store)
        self.assertNotIn('putString("config", imported.configJson)', store)

    def test_libbox_setup_is_process_scoped_and_not_service_instance_scoped(self):
        app = (ROOT / "app/src/main/java/org/internethunter/android/InternetHunterApplication.kt").read_text(encoding="utf-8")
        service = (ROOT / "app/src/main/java/org/internethunter/android/vpn/HunterVpnService.kt").read_text(encoding="utf-8")
        self.assertIn("fun ensureLibboxInitialized()", app)
        self.assertIn("@Synchronized", app)
        self.assertIn("ensureLibboxInitialized()", service)
        self.assertIn("Libbox.setup(options)", app)
        self.assertNotIn("import io.nekohasekai.libbox.setup", app)
        self.assertNotIn("libboxSetupCompleted", service)

    def test_connection_status_depends_on_live_https_probe(self):
        service = (ROOT / "app/src/main/java/org/internethunter/android/vpn/HunterVpnService.kt").read_text(encoding="utf-8")
        probe = (ROOT / "app/src/main/java/org/internethunter/android/health/ConnectivityProbe.kt").read_text(encoding="utf-8")
        self.assertIn("ConnectivityProbe.check()", service)
        self.assertIn("connection.responseCode", probe)

    def test_toolchain_versions_are_compatible_and_pinned(self):
        root_build = (ROOT / "build.gradle.kts").read_text(encoding="utf-8")
        app_build = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
        workflow = (ROOT / ".github/workflows/android.yml").read_text(encoding="utf-8")
        self.assertIn('version "9.4.1"', root_build)
        self.assertIn('version "2.5.0"', root_build)
        self.assertIn('compileSdk = 37', app_build)
        self.assertIn('targetSdk = 36', app_build)
        self.assertIn('libbox-android:1.14.13', app_build)
        self.assertIn('gradle-version: "9.8.1"', workflow)

    def test_generated_sing_box_dns_uses_114_schema_and_bootstrap_resolution(self):
        parser = (ROOT / "app/src/main/java/org/internethunter/android/profiles/ProfileConfigParser.kt").read_text(encoding="utf-8")
        self.assertIn('.put("type", "https")', parser)
        self.assertIn('.put("server", "1.1.1.1")', parser)
        self.assertIn('.put("domain_resolver", "local-dns")', parser)
        self.assertNotIn('.put("address", "https://1.1.1.1/dns-query")', parser)

    def test_parser_uses_jvm_base64_and_rejects_unhandled_share_link_features(self):
        parser = (ROOT / "app/src/main/java/org/internethunter/android/profiles/ProfileConfigParser.kt").read_text(encoding="utf-8")
        self.assertIn("import java.util.Base64", parser)
        self.assertNotIn("import android.util.Base64", parser)
        self.assertIn("انتقال VMess با نوع", parser)
        self.assertIn("افزونه‌های Shadowsocks در این نسخه پشتیبانی نمی‌شوند", parser)

    def test_minimum_android_api_matches_java_base64_runtime(self):
        app_build = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
        self.assertIn("minSdk = 26", app_build)

    def test_libbox_adapter_matches_the_pinned_11413_android_api(self):
        service = (ROOT / "app/src/main/java/org/internethunter/android/vpn/HunterVpnService.kt").read_text(encoding="utf-8")
        self.assertIn("import io.nekohasekai.libbox.InterfaceUpdateListener", service)
        self.assertIn("override fun getInterfaces(): NetworkInterfaceIterator", service)
        self.assertIn("override fun startNeighborMonitor(listener: NeighborUpdateListener?)", service)
        self.assertIn("val server = CommandServer(this, this)", service)
        self.assertNotIn("AutoRedirectHandlerRef", service)
        self.assertNotIn("InterfaceUpdateListenerRef", service)
        self.assertNotIn("newCommandServer(", service)
        self.assertNotIn("goClose()", service)

    def test_default_network_tracker_excludes_the_vpn_interface(self):
        monitor = (ROOT / "app/src/main/java/org/internethunter/android/vpn/DefaultNetworkMonitor.kt").read_text(encoding="utf-8")
        listener = (ROOT / "app/src/main/java/org/internethunter/android/vpn/DefaultNetworkListener.kt").read_text(encoding="utf-8")
        self.assertIn("TRANSPORT_VPN", monitor)
        self.assertIn("registerBestMatchingNetworkCallback", listener)
        self.assertIn("requestNetwork(request, Callback, callbackHandler)", listener)

    def test_failed_failover_attempts_restore_the_previous_profile(self):
        coordinator = (ROOT / "app/src/main/java/org/internethunter/android/core/FailoverCoordinator.kt").read_text(encoding="utf-8")
        self.assertIn('val previous = allProfiles.firstOrNull { it.id == activeId }', coordinator)
        self.assertIn('switchTo(previous)', coordinator)


    def test_parser_rejects_legacy_dns_and_unhandled_vless_transports(self):
        parser = (ROOT / "app/src/main/java/org/internethunter/android/profiles/ProfileConfigParser.kt").read_text(encoding="utf-8")
        self.assertIn("قالب DNS این فایل قدیمی است", parser)
        self.assertIn("نوع انتقال $type پشتیبانی نمی‌شود", parser)
        self.assertIn('if (type == "tcp") return', parser)

    def test_disconnect_remains_available_when_tunnel_has_no_verified_internet(self):
        activity = (ROOT / "app/src/main/java/org/internethunter/android/MainActivity.kt").read_text(encoding="utf-8")
        self.assertIn("enabled = connected || currentId != null", activity)

    def test_runtime_state_expires_even_when_connected_flag_is_already_false(self):
        activity = (ROOT / "app/src/main/java/org/internethunter/android/MainActivity.kt").read_text(encoding="utf-8")
        self.assertIn('(connected || currentId != null)', activity)
        self.assertIn('.remove(HunterVpnService.KEY_PROFILE_ID)', activity)

    def test_connectivity_probe_uses_bounded_https_attempts_without_blocking_dns_lookup(self):
        probe = (ROOT / "app/src/main/java/org/internethunter/android/health/ConnectivityProbe.kt").read_text(encoding="utf-8")
        self.assertIn("connectTimeout = 5_000", probe)
        self.assertIn("readTimeout = 5_000", probe)
        self.assertNotIn("InetAddress.getAllByName", probe)

    def test_no_root_or_background_key_material(self):
        service = (ROOT / "app/src/main/java/org/internethunter/android/vpn/HunterVpnService.kt").read_text(encoding="utf-8")
        self.assertIn('override fun usePlatformShell(): Boolean = false', service)
        self.assertIn('override fun usePlatformBridge(): Boolean = false', service)
        self.assertNotIn("PRIVATE KEY", "\n".join(p.read_text(encoding="utf-8") for p in ROOT.rglob("*.kt")))

if __name__ == "__main__":
    unittest.main()
