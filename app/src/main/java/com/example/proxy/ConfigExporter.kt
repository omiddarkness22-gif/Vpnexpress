package com.example.proxy

import com.example.data.TunnelProfile
import com.example.data.TunnelProtocol
import org.json.JSONObject
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

object ConfigExporter {

    fun openVpnSocksSnippet(host: String, socksPort: Int): String = """
        # این دو خط را به فایل .ovpn رسمی ExpressVPN اضافه کنید:
        proto tcp
        socks-proxy $host $socksPort
        socks-proxy-retry
    """.trimIndent()

    fun openVpnHttpSnippet(host: String, httpPort: Int): String = """
        # جایگزین HTTP Proxy برای فایل .ovpn رسمی ExpressVPN:
        proto tcp
        http-proxy $host $httpPort
        http-proxy-retry
    """.trimIndent()

    /**
     * Generates Xray-core v26+ compatible JSON using the required flat outbound
     * settings format (no deprecated settings.vnext / settings.servers arrays).
     */
    fun xrayJson(
        profile: TunnelProfile,
        socksPort: Int,
        httpPort: Int,
        listenHost: String = "127.0.0.1",
        enableTun: Boolean = false
    ): String {
        val rawParams = parseRawUriQuery(profile.rawUri)

        val outbound = when (profile.protocolEnum) {
            TunnelProtocol.SHADOWSOCKS -> """
                {
                  "tag": "proxy",
                  "protocol": "shadowsocks",
                  "settings": {
                    "address": "${escapeJson(profile.host)}",
                    "port": ${profile.port},
                    "method": "${escapeJson(profile.method)}",
                    "password": "${escapeJson(profile.passwordOrUuid)}"
                  }
                }
            """.trimIndent()

            TunnelProtocol.VLESS -> {
                val streamSettings = buildVlessStreamSettingsJson(profile, rawParams)
                val encryption = profile.method.ifBlank { rawParams["encryption"].orEmpty() }.ifBlank { "none" }
                val flowField = if (profile.flow.isNotBlank()) {
                    ",\n                    \"flow\": \"${escapeJson(profile.flow)}\""
                } else {
                    ""
                }
                """
                {
                  "tag": "proxy",
                  "protocol": "vless",
                  "settings": {
                    "address": "${escapeJson(profile.host)}",
                    "port": ${profile.port},
                    "id": "${escapeJson(profile.passwordOrUuid)}",
                    "encryption": "${escapeJson(encryption)}"$flowField
                  },
                  "streamSettings": $streamSettings
                }
                """.trimIndent()
            }
        }

        val tunInbound = if (enableTun) {
            """
                {
                  "tag": "tun-in",
                  "protocol": "tun",
                  "settings": {
                    "name": "tun0",
                    "mtu": 1500,
                    "userLevel": 0
                  },
                  "sniffing": {
                    "enabled": true,
                    "destOverride": ["http", "tls", "quic"],
                    "routeOnly": true
                  }
                },
            """.trimIndent() + "\n                "
        } else {
            ""
        }

        val routingBlock = if (enableTun) {
            """
              "routing": {
                "domainStrategy": "AsIs",
                "rules": [
                  {
                    "type": "field",
                    "ip": [
                      "127.0.0.0/8",
                      "10.0.0.0/8",
                      "172.16.0.0/12",
                      "192.168.0.0/16",
                      "169.254.0.0/16",
                      "fc00::/7"
                    ],
                    "outboundTag": "direct"
                  }
                ]
              },
            """.trimIndent() + "\n"
        } else {
            ""
        }

        return """
            {
              "log": { "loglevel": "warning" },
              "stats": {},
              "policy": {
                "system": {
                  "statsOutboundUplink": true,
                  "statsOutboundDownlink": true
                }
              },
              "inbounds": [
                $tunInbound{
                  "tag": "socks-in",
                  "port": $socksPort,
                  "listen": "$listenHost",
                  "protocol": "socks",
                  "settings": { "auth": "noauth", "udp": true },
                  "sniffing": {
                    "enabled": true,
                    "destOverride": ["http", "tls", "quic"],
                    "routeOnly": true
                  }
                },
                {
                  "tag": "http-in",
                  "port": $httpPort,
                  "listen": "$listenHost",
                  "protocol": "http"
                }
              ],
              "outbounds": [
                ${outbound.replace("\n", "\n                ")},
                { "tag": "direct", "protocol": "freedom" },
                { "tag": "block", "protocol": "blackhole" }
              ],
              ${if (routingBlock.isNotBlank()) routingBlock.trimEnd().removeSuffix(",") else "\"routing\": { \"rules\": [] }"}
            }
        """.trimIndent()
    }

    private fun buildVlessStreamSettingsJson(
        profile: TunnelProfile,
        rawParams: Map<String, String>
    ): String {
        val net = profile.network.lowercase().ifBlank { "tcp" }
        val sec = profile.security.lowercase().ifBlank { "none" }
        val alpnList = profile.alpn
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val sb = StringBuilder()
        sb.append("{\n    \"network\": \"$net\",\n    \"security\": \"$sec\"")

        if (sec == "tls") {
            val sni = escapeJson(profile.sni.ifBlank { profile.wsHost.ifBlank { profile.host } })
            val fp = if (profile.fingerprint.isNotBlank()) ", \"fingerprint\": \"${escapeJson(profile.fingerprint)}\"" else ""
            val alpnJson = if (alpnList.isNotEmpty()) {
                ", \"alpn\": [${alpnList.joinToString(", ") { "\"${escapeJson(it)}\"" }}]"
            } else {
                ""
            }
            sb.append(",\n    \"tlsSettings\": { \"serverName\": \"$sni\"$fp$alpnJson }")
        } else if (sec == "reality") {
            val sni = escapeJson(profile.sni)
            val pbk = escapeJson(profile.publicKey)
            val sid = escapeJson(profile.shortId)
            val fp = escapeJson(profile.fingerprint.ifBlank { "chrome" })
            val spxRaw = rawParams["spx"].orEmpty().let(::urlDecode)
            val spxField = if (spxRaw.isNotBlank()) ", \"spiderX\": \"${escapeJson(spxRaw)}\"" else ""
            sb.append(
                ",\n    \"realitySettings\": { " +
                    "\"show\": false, " +
                    "\"fingerprint\": \"$fp\", " +
                    "\"serverName\": \"$sni\", " +
                    "\"publicKey\": \"$pbk\", " +
                    "\"shortId\": \"$sid\"$spxField }"
            )
        }

        when (net) {
            "ws" -> {
                val path = escapeJson(profile.wsPath.ifBlank { "/" })
                val wsHost = escapeJson(profile.wsHost.ifBlank { profile.sni.ifBlank { profile.host } })
                sb.append(
                    ",\n    \"wsSettings\": { " +
                        "\"path\": \"$path\", " +
                        "\"headers\": { \"Host\": \"$wsHost\" } }"
                )
            }

            "grpc" -> {
                val mode = rawParams["mode"].orEmpty().ifBlank { "" }
                val modeField = if (mode.equals("multi", true)) ", \"multiMode\": true" else ""
                sb.append(
                    ",\n    \"grpcSettings\": { \"serviceName\": \"${escapeJson(profile.grpcServiceName)}\"$modeField }"
                )
            }

            "xhttp", "splithttp" -> {
                val path = escapeJson(profile.wsPath.ifBlank { "/" })
                val parts = mutableListOf("\"path\": \"$path\"")
                if (profile.wsHost.isNotBlank()) {
                    parts.add("\"host\": \"${escapeJson(profile.wsHost)}\"")
                }
                val mode = rawParams["mode"].orEmpty().ifBlank { "auto" }
                parts.add("\"mode\": \"${escapeJson(mode)}\"")

                val extraRaw = rawParams["extra"].orEmpty().let(::urlDecode).trim()
                if (extraRaw.startsWith("{") && extraRaw.endsWith("}")) {
                    val validated = runCatching { JSONObject(extraRaw).toString() }.getOrNull()
                    if (validated != null) {
                        parts.add("\"extra\": $validated")
                    }
                }

                sb.append(",\n    \"xhttpSettings\": { ${parts.joinToString(", ")} }")
            }
        }

        sb.append("\n  }")
        return sb.toString()
    }

    private fun parseRawUriQuery(rawUri: String): Map<String, String> {
        val beforeHash = rawUri.substringBefore('#')
        val query = beforeHash.substringAfter('?', missingDelimiterValue = "")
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

    private fun escapeJson(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
    }
}
