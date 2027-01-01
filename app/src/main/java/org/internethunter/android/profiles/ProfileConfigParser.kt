package org.internethunter.android.profiles

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.UUID

/** Converts common proxy share links or a full sing-box JSON document to a TUN-ready config. */
object ProfileConfigParser {
    private const val MAX_INPUT_CHARS = 2 * 1024 * 1024
    private val supportedSchemes = setOf("vless", "vmess", "trojan", "hysteria2", "hy2", "tuic", "ss")

    data class ImportedProfile(val id: String, val name: String, val protocol: String, val configJson: String)

    fun parse(input: String): List<ImportedProfile> {
        require(input.length <= MAX_INPUT_CHARS) { "حجم کانفیگ بیشتر از ۲ مگابایت است." }
        val trimmed = input.trim()
        require(trimmed.isNotEmpty()) { "کانفیگ خالی است." }

        if (trimmed.startsWith("{")) {
            val json = JSONObject(trimmed)
            validateAndAddTun(json)
            val outbounds = json.optJSONArray("outbounds")
            val protocol = outbounds?.optJSONObject(0)?.optString("type")?.takeIf { it.isNotBlank() } ?: "sing-box"
            return listOf(ImportedProfile(UUID.randomUUID().toString(), "کانفیگ sing-box", protocol, json.toString()))
        }

        val links = trimmed.lineSequence()
            .map(String::trim)
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toList()
        require(links.isNotEmpty()) { "هیچ لینک کانفیگی پیدا نشد." }
        return links.map { parseLink(it) }
    }

    private fun parseLink(link: String): ImportedProfile {
        require(link.length <= 16_384) { "طول لینک کانفیگ غیرمجاز است." }
        val scheme = link.substringBefore("://", "").lowercase()
        require(scheme in supportedSchemes) { "پروتکل $scheme پشتیبانی نمی‌شود. لینک یا JSON کامل sing-box وارد کنید." }
        val outbound = when (scheme) {
            "vmess" -> parseVmess(link)
            "ss" -> parseShadowsocks(link)
            else -> parseUriOutbound(link, scheme)
        }
        val name = outbound.optString("_display_name", scheme.uppercase()).ifBlank { scheme.uppercase() }
        outbound.remove("_display_name")
        val config = baseConfig(outbound)
        return ImportedProfile(UUID.randomUUID().toString(), name, scheme, config.toString())
    }

    private fun parseUriOutbound(link: String, scheme: String): JSONObject {
        val uri = URI(link)
        val host = uri.host ?: throw IllegalArgumentException("آدرس سرور در لینک وجود ندارد.")
        val port = if (uri.port > 0) uri.port else 443
        require(port in 1..65535) { "پورت سرور نامعتبر است." }
        val q = query(uri.rawQuery)
        val label = decode(uri.rawFragment ?: "").ifBlank { host }
        val security = q["security"]?.lowercase()
        require(q["allowInsecure"]?.lowercase() != "1" && q["allowInsecure"]?.lowercase() != "true" &&
            q["insecure"]?.lowercase() != "1" && q["insecure"]?.lowercase() != "true") {
            "غیرفعال‌کردن اعتبارسنجی گواهی TLS پشتیبانی نمی‌شود."
        }
        if (scheme == "vless") {
            require(security in setOf(null, "", "none", "false", "tls", "reality")) {
                "روش امنیتی $security در این نسخه پشتیبانی نمی‌شود."
            }
        }
        val tlsEnabled = security !in setOf(null, "none", "", "false") || scheme in setOf("trojan", "hysteria2", "hy2", "tuic")
        val tls = JSONObject().put("enabled", tlsEnabled)
        q["sni"]?.takeIf { it.isNotBlank() }?.let { tls.put("server_name", it) }
        q["alpn"]?.takeIf { it.isNotBlank() }?.let { value ->
            tls.put("alpn", JSONArray().apply {
                value.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { put(it) }
            })
        }
        q["fp"]?.takeIf { it.isNotBlank() }?.let { tls.put("utls", JSONObject().put("enabled", true).put("fingerprint", it)) }
        if (q["security"]?.equals("reality", ignoreCase = true) == true) {
            val publicKey = q["pbk"] ?: q["public-key"]
            require(!publicKey.isNullOrBlank()) { "کلید عمومی Reality در کانفیگ وجود ندارد." }
            tls.put("reality", JSONObject().put("enabled", true).put("public_key", publicKey).put("short_id", q["sid"] ?: ""))
        }

        val user = uri.rawUserInfo?.let(::decode).orEmpty()
        val outbound = JSONObject()
            .put("type", if (scheme == "hy2") "hysteria2" else scheme)
            .put("tag", "proxy")
            .put("server", host)
            .put("server_port", port)
            .put("tls", tls)
            .put("domain_resolver", "local-dns")
            .put("_display_name", label)

        when (scheme) {
            "vless" -> {
                require(user.isNotBlank()) { "شناسه UUID در لینک VLESS وجود ندارد." }
                outbound.put("uuid", user.substringBefore(':'))
                q["flow"]?.takeIf { it.isNotBlank() }?.let { outbound.put("flow", it) }
            }
            "trojan" -> {
                require(user.isNotBlank()) { "رمز Trojan در لینک وجود ندارد." }
                outbound.put("password", user)
            }
            "hysteria2", "hy2" -> {
                require(user.isNotBlank()) { "رمز Hysteria2 در لینک وجود ندارد." }
                outbound.put("password", user)
                q["obfs"]?.takeIf { it.isNotBlank() }?.let { obfsType ->
                    require(obfsType.equals("salamander", ignoreCase = true)) { "نوع Obfuscation برابر $obfsType پشتیبانی نمی‌شود." }
                    val obfsPassword = q["obfs-password"]
                        ?: throw IllegalArgumentException("رمز Obfuscation در لینک Hysteria2 وجود ندارد.")
                    outbound.put("obfs", JSONObject().put("type", obfsType).put("password", obfsPassword))
                }
            }
            "tuic" -> {
                val parts = user.split(':', limit = 2)
                require(parts.size == 2 && parts.all { it.isNotBlank() }) { "شناسه و رمز TUIC ناقص است." }
                outbound.put("uuid", parts[0]).put("password", parts[1])
                    .put("congestion_control", q["congestion_control"] ?: "bbr")
                    .put("udp_relay_mode", q["udp_relay_mode"] ?: "native")
            }
        }
        addTransport(outbound, q)
        return outbound
    }

    private fun parseVmess(link: String): JSONObject {
        val encoded = link.removePrefix("vmess://").substringBefore('#').trim()
        val raw = decodeShareBase64(encoded)
        val source = JSONObject(String(raw, StandardCharsets.UTF_8))
        val host = source.optString("add")
        val port = source.optInt("port", 443)
        val id = source.optString("id")
        require(host.isNotBlank() && id.isNotBlank() && port in 1..65535) { "اطلاعات VMess ناقص است." }
        val network = source.optString("net", "tcp").lowercase()
        require(network in setOf("tcp", "ws", "grpc", "http", "h2", "httpupgrade", "xhttp")) {
            "انتقال VMess با نوع $network در این نسخه پشتیبانی نمی‌شود."
        }
        val tlsEnabled = source.optString("tls").equals("tls", true)
        val tls = JSONObject().put("enabled", tlsEnabled)
        source.optString("sni").takeIf { it.isNotBlank() }?.let { tls.put("server_name", it) }
        if (tlsEnabled) tls.put("utls", JSONObject().put("enabled", true).put("fingerprint", "chrome"))
        val out = JSONObject()
            .put("type", "vmess").put("tag", "proxy").put("server", host)
            .put("server_port", port).put("uuid", id).put("security", source.optString("scy", "auto"))
            .put("alter_id", source.optInt("aid", 0)).put("tls", tls)
            .put("domain_resolver", "local-dns")
            .put("_display_name", source.optString("ps").ifBlank { host })
        when (network) {
            "ws", "grpc", "http", "h2", "httpupgrade", "xhttp" -> {
                val transportType = if (network == "h2") "http" else network
                val transport = JSONObject().put("type", transportType)
                if (network == "grpc") {
                    source.optString("path").takeIf { it.isNotBlank() }?.let { transport.put("service_name", it) }
                } else {
                    source.optString("path").takeIf { it.isNotBlank() }?.let { transport.put("path", it) }
                }
                source.optString("host").takeIf { it.isNotBlank() }?.let { transport.put("headers", JSONObject().put("Host", it)) }
                out.put("transport", transport)
            }
        }
        return out
    }

    private fun parseShadowsocks(link: String): JSONObject {
        val uri = URI(link)
        require(query(uri.rawQuery)["plugin"].isNullOrBlank()) {
            "افزونه‌های Shadowsocks در این نسخه پشتیبانی نمی‌شوند؛ کانفیگ JSON کامل sing-box وارد کنید."
        }
        val host = uri.host ?: throw IllegalArgumentException("آدرس سرور Shadowsocks نامعتبر است.")
        val port = uri.port
        require(port in 1..65535) { "پورت Shadowsocks نامعتبر است." }
        val rawUser = uri.rawUserInfo ?: throw IllegalArgumentException("اطلاعات رمزگذاری Shadowsocks وجود ندارد.")
        val decoded = if (rawUser.contains(':')) {
            decode(rawUser)
        } else {
            try {
                String(decodeShareBase64(rawUser), StandardCharsets.UTF_8)
            } catch (_: IllegalArgumentException) {
                decode(rawUser)
            }
        }
        val method = decoded.substringBefore(':')
        val password = decoded.substringAfter(':', "")
        require(method.isNotBlank() && password.isNotBlank()) { "روش رمزگذاری یا رمز Shadowsocks ناقص است." }
        return JSONObject().put("type", "shadowsocks").put("tag", "proxy")
            .put("server", host).put("server_port", port).put("method", method)
            .put("password", password).put("domain_resolver", "local-dns")
            .put("_display_name", decode(uri.rawFragment ?: "").ifBlank { host })
    }

    private fun addTransport(outbound: JSONObject, q: Map<String, String>) {
        val type = q["type"]?.lowercase() ?: return
        require(type in setOf("tcp", "ws", "grpc", "httpupgrade", "xhttp", "http", "h2")) {
            "نوع انتقال $type پشتیبانی نمی‌شود؛ لینک با این نوع انتقال ذخیره نشد."
        }
        if (type == "tcp") return
        val normalizedType = if (type == "h2") "http" else type
        val transport = JSONObject().put("type", normalizedType)
        val path = q["serviceName"] ?: q["service_name"] ?: q["path"]
        path?.let { transport.put(if (normalizedType == "grpc") "service_name" else "path", it) }
        q["host"]?.let { transport.put("headers", JSONObject().put("Host", it)) }
        q["mode"]?.let { transport.put("mode", it) }
        outbound.put("transport", transport)
    }

    private fun baseConfig(outbound: JSONObject) = JSONObject()
        .put("log", JSONObject().put("level", "warn"))
        .put("dns", JSONObject()
            .put("servers", JSONArray()
                .put(JSONObject().put("type", "https").put("tag", "remote-dns")
                    .put("server", "1.1.1.1").put("server_port", 443).put("path", "/dns-query")
                    .put("tls", JSONObject().put("enabled", true).put("server_name", "cloudflare-dns.com"))
                    .put("detour", "proxy"))
                .put(JSONObject().put("type", "local").put("tag", "local-dns")))
            .put("final", "remote-dns"))
        .put("inbounds", JSONArray().put(JSONObject()
            .put("type", "tun").put("tag", "tun-in").put("interface_name", "ih-tun")
            .put("address", JSONArray().put("172.19.0.1/30").put("fdfe:dcba:9876::1/126"))
            .put("mtu", 1400).put("auto_route", true).put("strict_route", true).put("stack", "mixed")))
        .put("outbounds", JSONArray()
            .put(outbound)
            .put(JSONObject().put("type", "direct").put("tag", "direct"))
            .put(JSONObject().put("type", "block").put("tag", "block")))
        .put("route", JSONObject().put("auto_detect_interface", true).put("final", "proxy"))

    private fun validateAndAddTun(config: JSONObject) {
        val dns = config.optJSONObject("dns")
        if (dns?.has("fakeip") == true) {
            throw IllegalArgumentException("قالب DNS شامل fakeip قدیمی است که در sing-box 1.14 پشتیبانی نمی‌شود؛ کانفیگ را به قالب جدید تبدیل کن.")
        }
        val dnsServers = dns?.optJSONArray("servers")
        if (dnsServers != null) {
            for (i in 0 until dnsServers.length()) {
                val server = dnsServers.optJSONObject(i) ?: continue
                if (server.has("address") && !server.has("type")) {
                    throw IllegalArgumentException("قالب DNS این فایل قدیمی است؛ هر DNS server در sing-box 1.14 باید type و server داشته باشد.")
                }
            }
        }
        val outbounds = config.optJSONArray("outbounds")
        require(outbounds != null && outbounds.length() > 0) { "فهرست outbounds در JSON خالی است." }
        for (i in 0 until outbounds.length()) {
            val item = outbounds.optJSONObject(i) ?: continue
            if (item.optString("tag").isBlank()) item.put("tag", "outbound-$i")
        }
        val inbounds = config.optJSONArray("inbounds") ?: JSONArray().also { config.put("inbounds", it) }
        val hasTun = (0 until inbounds.length()).any { inbounds.optJSONObject(it)?.optString("type") == "tun" }
        if (!hasTun) {
            inbounds.put(JSONObject().put("type", "tun").put("tag", "tun-in")
                .put("interface_name", "ih-tun").put("address", JSONArray().put("172.19.0.1/30").put("fdfe:dcba:9876::1/126"))
                .put("mtu", 1400).put("auto_route", true).put("strict_route", true).put("stack", "mixed"))
        }
        if (!config.has("route")) config.put("route", JSONObject().put("auto_detect_interface", true).put("final", outbounds.optJSONObject(0)?.optString("tag") ?: "direct"))
        val route = config.optJSONObject("route")
        if (route != null && route.optString("final").isBlank()) route.put("final", outbounds.optJSONObject(0)?.optString("tag") ?: "direct")
        if (!config.has("log")) config.put("log", JSONObject().put("level", "warn"))
    }

    private fun query(raw: String?): Map<String, String> = raw.orEmpty().split('&')
        .filter { it.isNotBlank() }
        .associate { part ->
            val key = decode(part.substringBefore('='))
            val value = decode(part.substringAfter('=', ""))
            key to value
        }

    private fun decode(value: String): String = URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")

    private fun decodeShareBase64(value: String): ByteArray {
        val compact = value.filterNot(Char::isWhitespace)
        return try {
            Base64.getUrlDecoder().decode(compact)
        } catch (_: IllegalArgumentException) {
            Base64.getDecoder().decode(compact)
        }
    }
}
