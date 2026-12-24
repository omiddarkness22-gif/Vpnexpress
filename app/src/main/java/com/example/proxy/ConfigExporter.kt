package com.example.proxy

import com.example.data.TunnelProfile
import com.example.data.TunnelProtocol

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

    fun xrayJson(
        profile: TunnelProfile,
        socksPort: Int,
        httpPort: Int,
        listenHost: String = "127.0.0.1"
    ): String {
        val outbound = when (profile.protocolEnum) {
            TunnelProtocol.SHADOWSOCKS -> """
                {
                  "tag": "proxy",
                  "protocol": "shadowsocks",
                  "settings": {
                    "servers": [
                      {
                        "address": "${escapeJson(profile.host)}",
                        "port": ${profile.port},
                        "method": "${escapeJson(profile.method)}",
                        "password": "${escapeJson(profile.passwordOrUuid)}"
                      }
                    ]
                  }
                }
            """.trimIndent()

            TunnelProtocol.VLESS -> {
                val streamSettings = buildVlessStreamSettingsJson(profile)
                val flowField = if (profile.flow.isNotBlank()) {
                    ",\n                            \"flow\": \"${escapeJson(profile.flow)}\""
                } else {
                    ""
                }
                """
                {
                  "tag": "proxy",
                  "protocol": "vless",
                  "settings": {
                    "vnext": [
                      {
                        "address": "${escapeJson(profile.host)}",
                        "port": ${profile.port},
                        "users": [
                          {
                            "id": "${escapeJson(profile.passwordOrUuid)}",
                            "encryption": "none"$flowField
                          }
                        ]
                      }
                    ]
                  },
                  "streamSettings": $streamSettings
                }
                """.trimIndent()
            }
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
                {
                  "tag": "socks-in",
                  "port": $socksPort,
                  "listen": "$listenHost",
                  "protocol": "socks",
                  "settings": { "auth": "noauth", "udp": true },
                  "sniffing": {
                    "enabled": true,
                    "destOverride": ["http", "tls", "quic"]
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
              ]
            }
        """.trimIndent()
    }

    private fun buildVlessStreamSettingsJson(profile: TunnelProfile): String {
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
            sb.append(
                ",\n    \"realitySettings\": { " +
                    "\"show\": false, " +
                    "\"fingerprint\": \"$fp\", " +
                    "\"serverName\": \"$sni\", " +
                    "\"publicKey\": \"$pbk\", " +
                    "\"shortId\": \"$sid\" }"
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
                sb.append(
                    ",\n    \"grpcSettings\": { \"serviceName\": \"${escapeJson(profile.grpcServiceName)}\" }"
                )
            }

            "xhttp", "splithttp" -> {
                val path = escapeJson(profile.wsPath.ifBlank { "/" })
                val h = escapeJson(profile.wsHost.ifBlank { profile.sni.ifBlank { profile.host } })
                sb.append(
                    ",\n    \"xhttpSettings\": { \"path\": \"$path\", \"host\": \"$h\" }"
                )
            }
        }

        sb.append("\n  }")
        return sb.toString()
    }

    private fun escapeJson(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
    }
}
