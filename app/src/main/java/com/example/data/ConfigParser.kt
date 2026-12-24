package com.example.data

import android.util.Base64
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

sealed class ParseResult {
    data class Success(val profile: TunnelProfile) : ParseResult()
    data class Error(val messageFa: String) : ParseResult()
}

object ConfigParser {

    fun parseSingle(rawInput: String): ParseResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return ParseResult.Error("متن کانفیگ خالی است.")
        }
        return when {
            trimmed.startsWith("ss://", ignoreCase = true) -> parseShadowsocks(trimmed)
            trimmed.startsWith("vless://", ignoreCase = true) -> parseVless(trimmed)
            else -> ParseResult.Error("فرمت لینک پشتیبانی نمی‌شود. لینک باید با ss:// یا vless:// شروع شود.")
        }
    }

    fun parseMultiple(rawInput: String): List<TunnelProfile> {
        val lines = rawInput
            .lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("ss://", true) || it.startsWith("vless://", true) }
            .toList()
        return lines.mapNotNull { line ->
            (parseSingle(line) as? ParseResult.Success)?.profile
        }
    }

    private fun parseShadowsocks(uriString: String): ParseResult {
        return try {
            val withoutScheme = uriString.substring(5)
            val hashIdx = withoutScheme.indexOf('#')
            val tag = if (hashIdx >= 0) {
                urlDecode(withoutScheme.substring(hashIdx + 1))
            } else {
                ""
            }
            val beforeHash = if (hashIdx >= 0) withoutScheme.substring(0, hashIdx) else withoutScheme
            val queryIdx = beforeHash.indexOf('?')
            val queryMap = if (queryIdx >= 0) parseQuery(beforeHash.substring(queryIdx + 1)) else emptyMap()
            val body = if (queryIdx >= 0) beforeHash.substring(0, queryIdx) else beforeHash

            val atIdx = body.lastIndexOf('@')
            val method: String
            val password: String
            val hostPortPart: String

            if (atIdx >= 0) {
                // SIP002 format: ss://userinfo@host:port
                val userInfoRaw = body.substring(0, atIdx)
                hostPortPart = body.substring(atIdx + 1)
                val decodedUserInfo = if (userInfoRaw.contains(':')) {
                    urlDecode(userInfoRaw)
                } else {
                    decodeBase64Flexible(userInfoRaw)
                }
                val colonIdx = decodedUserInfo.indexOf(':')
                if (colonIdx <= 0) {
                    return ParseResult.Error("اطلاعات رمزنگاری (method:password) در لینک Shadowsocks معتبر نیست.")
                }
                method = decodedUserInfo.substring(0, colonIdx).trim()
                password = decodedUserInfo.substring(colonIdx + 1)
            } else {
                // Legacy format: ss://BASE64(method:password@host:port)
                val decodedAll = decodeBase64Flexible(body)
                val legacyAt = decodedAll.lastIndexOf('@')
                if (legacyAt <= 0) {
                    return ParseResult.Error("ساختار لینک Shadowsocks نامعتبر است.")
                }
                val userInfo = decodedAll.substring(0, legacyAt)
                hostPortPart = decodedAll.substring(legacyAt + 1)
                val colonIdx = userInfo.indexOf(':')
                if (colonIdx <= 0) {
                    return ParseResult.Error("نام الگوریتم رمزنگاری در لینک Shadowsocks یافت نشد.")
                }
                method = userInfo.substring(0, colonIdx).trim()
                password = userInfo.substring(colonIdx + 1)
            }

            val (host, port) = parseHostPort(hostPortPart)
                ?: return ParseResult.Error("آدرس سرور یا پورت در لینک Shadowsocks نامعتبر است.")

            val plugin = queryMap["plugin"].orEmpty()
            val name = tag.ifBlank { "SS - $host:$port" }

            ParseResult.Success(
                TunnelProfile(
                    name = name,
                    protocol = TunnelProtocol.SHADOWSOCKS.name,
                    host = host,
                    port = port,
                    passwordOrUuid = password,
                    method = method.lowercase(),
                    network = "tcp",
                    security = "none",
                    plugin = plugin,
                    rawUri = uriString
                )
            )
        } catch (e: Exception) {
            ParseResult.Error("خطا در تحلیل لینک Shadowsocks: ${e.message ?: "نامشخص"}")
        }
    }

    private fun parseVless(uriString: String): ParseResult {
        return try {
            val withoutScheme = uriString.substring(8)
            val hashIdx = withoutScheme.indexOf('#')
            val tag = if (hashIdx >= 0) {
                urlDecode(withoutScheme.substring(hashIdx + 1))
            } else {
                ""
            }
            val beforeHash = if (hashIdx >= 0) withoutScheme.substring(0, hashIdx) else withoutScheme
            val queryIdx = beforeHash.indexOf('?')
            val queryMap = if (queryIdx >= 0) parseQuery(beforeHash.substring(queryIdx + 1)) else emptyMap()
            val authority = if (queryIdx >= 0) beforeHash.substring(0, queryIdx) else beforeHash

            val atIdx = authority.lastIndexOf('@')
            if (atIdx <= 0) {
                return ParseResult.Error("شناسه UUID در لینک VLESS یافت نشد.")
            }
            val uuid = urlDecode(authority.substring(0, atIdx)).trim()
            if (uuid.length < 8) {
                return ParseResult.Error("شناسه UUID نامعتبر است.")
            }
            val hostPortPart = authority.substring(atIdx + 1)
            val (host, port) = parseHostPort(hostPortPart)
                ?: return ParseResult.Error("آدرس سرور یا پورت در لینک VLESS نامعتبر است.")

            val network = queryMap["type"]?.lowercase()?.ifBlank { "tcp" } ?: "tcp"
            val security = queryMap["security"]?.lowercase()?.ifBlank { "none" } ?: "none"
            val sni = queryMap["sni"].orEmpty().ifBlank { queryMap["peer"].orEmpty() }
            val wsPath = urlDecode(queryMap["path"].orEmpty())
            val wsHost = urlDecode(queryMap["host"].orEmpty())
            val flow = queryMap["flow"].orEmpty()
            val pbk = queryMap["pbk"].orEmpty()
            val sid = queryMap["sid"].orEmpty()
            val fp = queryMap["fp"].orEmpty()
            val alpn = urlDecode(queryMap["alpn"].orEmpty())
            val serviceName = urlDecode(queryMap["serviceName"].orEmpty())

            val name = tag.ifBlank { "VLESS - $host:$port" }

            ParseResult.Success(
                TunnelProfile(
                    name = name,
                    protocol = TunnelProtocol.VLESS.name,
                    host = host,
                    port = port,
                    passwordOrUuid = uuid,
                    method = queryMap["encryption"]?.ifBlank { "none" } ?: "none",
                    network = network,
                    security = security,
                    sni = sni,
                    wsPath = wsPath,
                    wsHost = wsHost,
                    flow = flow,
                    publicKey = pbk,
                    shortId = sid,
                    fingerprint = fp,
                    alpn = alpn,
                    grpcServiceName = serviceName,
                    rawUri = uriString
                )
            )
        } catch (e: Exception) {
            ParseResult.Error("خطا در تحلیل لینک VLESS: ${e.message ?: "نامشخص"}")
        }
    }

    private fun parseHostPort(raw: String): Pair<String, Int>? {
        val cleaned = raw.trim().trimEnd('/')
        if (cleaned.isEmpty()) return null
        return if (cleaned.startsWith("[")) {
            val closeBracket = cleaned.indexOf(']')
            if (closeBracket <= 1) return null
            val host = cleaned.substring(1, closeBracket)
            val rest = cleaned.substring(closeBracket + 1)
            if (!rest.startsWith(":")) return null
            val port = rest.substring(1).toIntOrNull() ?: return null
            if (port !in 1..65535) return null
            host to port
        } else {
            val colonIdx = cleaned.lastIndexOf(':')
            if (colonIdx <= 0) return null
            val host = cleaned.substring(0, colonIdx).trim()
            val port = cleaned.substring(colonIdx + 1).toIntOrNull() ?: return null
            if (host.isEmpty() || port !in 1..65535) return null
            host to port
        }
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split('&')
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) null
                else pair.substring(0, idx).trim() to pair.substring(idx + 1).trim()
            }
            .toMap()
    }

    private fun urlDecode(value: String): String {
        return runCatching {
            URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        }.getOrDefault(value)
    }

    fun decodeBase64Flexible(input: String): String {
        val cleaned = input.trim()
            .replace('-', '+')
            .replace('_', '/')
            .let { str ->
                val rem = str.length % 4
                if (rem == 0) str else str + "=".repeat(4 - rem)
            }
        val bytes = try {
            Base64.decode(cleaned, Base64.DEFAULT)
        } catch (_: IllegalArgumentException) {
            Base64.decode(cleaned, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }
        return String(bytes, StandardCharsets.UTF_8)
    }

    fun buildRawUri(profile: TunnelProfile): String {
        if (profile.rawUri.isNotBlank()) return profile.rawUri
        return when (profile.protocolEnum) {
            TunnelProtocol.SHADOWSOCKS -> {
                val userInfo = "${profile.method}:${profile.passwordOrUuid}"
                val encoded = Base64.encodeToString(
                    userInfo.toByteArray(StandardCharsets.UTF_8),
                    Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
                )
                val tag = URI(null, null, null, null, profile.name).rawFragment ?: profile.name
                "ss://$encoded@${profile.host}:${profile.port}#$tag"
            }

            TunnelProtocol.VLESS -> {
                val params = mutableListOf(
                    "encryption=${profile.method.ifBlank { "none" }}",
                    "security=${profile.security.ifBlank { "none" }}",
                    "type=${profile.network.ifBlank { "tcp" }}"
                )
                if (profile.sni.isNotBlank()) params.add("sni=${profile.sni}")
                if (profile.wsHost.isNotBlank()) params.add("host=${profile.wsHost}")
                if (profile.wsPath.isNotBlank()) params.add("path=${profile.wsPath}")
                if (profile.flow.isNotBlank()) params.add("flow=${profile.flow}")
                if (profile.publicKey.isNotBlank()) params.add("pbk=${profile.publicKey}")
                if (profile.shortId.isNotBlank()) params.add("sid=${profile.shortId}")
                if (profile.fingerprint.isNotBlank()) params.add("fp=${profile.fingerprint}")
                if (profile.alpn.isNotBlank()) params.add("alpn=${profile.alpn}")
                "vless://${profile.passwordOrUuid}@${profile.host}:${profile.port}?${params.joinToString("&")}#${profile.name}"
            }
        }
    }
}
