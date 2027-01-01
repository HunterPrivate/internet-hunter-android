package org.internethunter.android.profiles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.json.JSONObject
import java.util.Base64

class ProfileConfigParserTest {
    @Test
    fun parsesVlessRealityAndCreatesTunInbound() {
        val input = "vless://11111111-1111-4111-8111-111111111111@example.net:443?security=reality&sni=cdn.example.net&fp=chrome&pbk=PUBLIC_KEY&sid=abcd&type=ws&path=%2Fedge#Primary"
        val imported = ProfileConfigParser.parse(input).single()
        val config = JSONObject(imported.configJson)
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("Primary", imported.name)
        assertEquals("vless", outbound.getString("type"))
        assertEquals("11111111-1111-4111-8111-111111111111", outbound.getString("uuid"))
        assertEquals("PUBLIC_KEY", outbound.getJSONObject("tls").getJSONObject("reality").getString("public_key"))
        assertEquals("tun", config.getJSONArray("inbounds").getJSONObject(0).getString("type"))
    }

    @Test
    fun parsesVmessBase64ShareLink() {
        val json = """{"v":"2","ps":"Tokyo","add":"edge.example.net","port":"8443","id":"22222222-2222-4222-8222-222222222222","aid":"0","net":"ws","type":"none","host":"cdn.example.net","path":"/ws","tls":"tls","sni":"cdn.example.net"}"""
        val encoded = Base64.getEncoder().withoutPadding().encodeToString(json.toByteArray())
        val imported = ProfileConfigParser.parse("vmess://$encoded").single()
        val outbound = JSONObject(imported.configJson).getJSONArray("outbounds").getJSONObject(0)
        assertEquals("Tokyo", imported.name)
        assertEquals("vmess", outbound.getString("type"))
        assertEquals("edge.example.net", outbound.getString("server"))
        assertEquals("ws", outbound.getJSONObject("transport").getString("type"))
    }

    @Test
    fun fullSingBoxJsonGetsTunWhenMissing() {
        val imported = ProfileConfigParser.parse("""{"outbounds":[{"type":"direct","tag":"direct"}],"route":{"final":"direct"}}""").single()
        val config = JSONObject(imported.configJson)
        assertEquals(1, config.getJSONArray("inbounds").length())
        assertEquals("tun", config.getJSONArray("inbounds").getJSONObject(0).getString("type"))
    }


    @Test
    fun parsesHysteria2WithSalamanderObfuscationAndV114Dns() {
        val imported = ProfileConfigParser.parse(
            "hysteria2://secret@example.net:443?obfs=salamander&obfs-password=obfs-secret&sni=cdn.example.net#Backup",
        ).single()
        val config = JSONObject(imported.configJson)
        val outbound = config.getJSONArray("outbounds").getJSONObject(0)
        val remoteDns = config.getJSONObject("dns").getJSONArray("servers").getJSONObject(0)
        assertEquals("hysteria2", outbound.getString("type"))
        assertEquals("salamander", outbound.getJSONObject("obfs").getString("type"))
        assertEquals("obfs-secret", outbound.getJSONObject("obfs").getString("password"))
        assertEquals("https", remoteDns.getString("type"))
        assertEquals("1.1.1.1", remoteDns.getString("server"))
        assertEquals("local-dns", outbound.getString("domain_resolver"))
    }

    @Test
    fun parsesTuicAndPlainShadowsocksShareLinks() {
        val tuic = ProfileConfigParser.parse(
            "tuic://33333333-3333-4333-8333-333333333333:pass@example.net:443?sni=cdn.example.net#TUIC",
        ).single()
        val tuicOutbound = JSONObject(tuic.configJson).getJSONArray("outbounds").getJSONObject(0)
        assertEquals("tuic", tuicOutbound.getString("type"))
        assertEquals("33333333-3333-4333-8333-333333333333", tuicOutbound.getString("uuid"))

        val ss = ProfileConfigParser.parse("ss://aes-128-gcm:secret@example.net:8388#SS").single()
        val ssOutbound = JSONObject(ss.configJson).getJSONArray("outbounds").getJSONObject(0)
        assertEquals("shadowsocks", ssOutbound.getString("type"))
        assertEquals("aes-128-gcm", ssOutbound.getString("method"))
        assertEquals("secret", ssOutbound.getString("password"))
    }

    @Test
    fun rejectsVmessNetworkTypesThatWouldSilentlyLoseTheirTransport() {
        val json = """{"add":"edge.example.net","port":"443","id":"44444444-4444-4444-8444-444444444444","net":"kcp"}"""
        val encoded = Base64.getEncoder().withoutPadding().encodeToString(json.toByteArray())
        assertRejected("vmess://$encoded")
    }

    @Test
    fun rejectsShadowsocksPluginLinksInsteadOfDroppingPluginSettings() {
        assertRejected("ss://aes-128-gcm:secret@example.net:8388?plugin=obfs-local%3Bobfs%3Dhttp")
    }

    @Test
    fun rejectsUnsupportedAndMalformedLinksWithoutSavingThem() {
        assertRejected("https://example.net/subscription")
        assertRejected("vless://not-a-valid-uri")
    }


    @Test
    fun rejectsLegacyDnsSchemaRemovedInSingBox114() {
        val legacy = """{"dns":{"servers":[{"address":"https://dns.example/dns-query"}]},"outbounds":[{"type":"direct","tag":"direct"}]}"""
        assertRejected(legacy)
    }

    @Test
    fun rejectsUnsupportedVlessTransportInsteadOfSilentlyDroppingIt() {
        assertRejected("vless://11111111-1111-4111-8111-111111111111@example.net:443?security=none&type=kcp")
    }

    @Test
    fun mapsVlessGrpcServiceNameToSingBoxField() {
        val imported = ProfileConfigParser.parse(
            "vless://11111111-1111-4111-8111-111111111111@example.net:443?security=tls&type=grpc&serviceName=grpc-edge",
        ).single()
        val outbound = JSONObject(imported.configJson).getJSONArray("outbounds").getJSONObject(0)
        assertEquals("grpc", outbound.getJSONObject("transport").getString("type"))
        assertEquals("grpc-edge", outbound.getJSONObject("transport").getString("service_name"))
        assertTrue(!outbound.getJSONObject("transport").has("path"))
    }


    @Test
    fun parsesVlessAlpnAndRejectsInsecureTlsAndUnknownSecurity() {
        val good = ProfileConfigParser.parse(
            "vless://11111111-1111-4111-8111-111111111111@example.net:443?security=tls&sni=cdn.example.net&alpn=h2%2Chttp%2F1.1",
        ).single()
        val tls = JSONObject(good.configJson).getJSONArray("outbounds").getJSONObject(0).getJSONObject("tls")
        assertEquals(2, tls.getJSONArray("alpn").length())
        assertRejected("vless://11111111-1111-4111-8111-111111111111@example.net:443?security=xtls")
        assertRejected("vless://11111111-1111-4111-8111-111111111111@example.net:443?security=tls&allowInsecure=1")
        assertRejected("trojan://secret@example.net:443?allowInsecure=true")
    }

    private fun assertRejected(input: String) {
        try {
            ProfileConfigParser.parse(input)
            fail("Expected invalid input to be rejected")
        } catch (_: IllegalArgumentException) {
            assertTrue(true)
        }
    }
}
