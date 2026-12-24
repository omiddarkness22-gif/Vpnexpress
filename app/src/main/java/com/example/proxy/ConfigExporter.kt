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

    fun xrayJson(profile: TunnelProfile, socksPort: Int, httpPort: Int): String {
        val outbound = when (profile.protocolEnum) {
            TunnelProtocol.SHADOWSOCKS -> """
                {
                  "tag": "proxy",
                  "protocol": "shadowsocks",
                  "settings": {
                    "servers": [
                      {
                        "address": "${profile.host}",
                        "port": ${profile.port},
                        "method": "${profile.method}",
                        "password": "${escapeJson(profile.passwordOrUuid)}"
                      }
                    ]
                  }
                }
            """.trimIndent()

            TunnelProtocol.VLESS -> {
                val streamSettings = buildVlessStreamSettingsJson(profile)
                """
                {
                  "tag": "proxy",
                  "protocol": "vless",
                  "settings": {
                    "vnext": [
                      {
                        "address": "${profile.host}",
                        "port": ${profile.port},
                        "users": [
                          {
                            "id": "${escapeJson(profile.passwordOrUuid)}",
                            "encryption": "none"${if (profile.flow.isNotBlank()) ",\n                            \"flow\": \"${escapeJson(profile.flow)}\"" else ""}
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
              "inbounds": [
                {
                  "tag": "socks-in",
                  "port": $socksPort,
                  "listen": "127.0.0.1",
                  "protocol": "socks",
                  "settings": { "auth": "noauth", "udp": true }
                },
                {
                  "tag": "http-in",
                  "port": $httpPort,
                  "listen": "127.0.0.1",
                  "protocol": "http"
                }
              ],
              "outbounds": [
                ${outbound.replace("\n", "\n                ")},
                { "tag": "direct", "protocol": "freedom" }
              ]
            }
        """.trimIndent()
    }

    private fun buildVlessStreamSettingsJson(profile: TunnelProfile): String {
        val net = profile.network.lowercase().ifBlank { "tcp" }
        val sec = profile.security.lowercase().ifBlank { "none" }

        val sb = StringBuilder()
        sb.append("{\n    \"network\": \"$net\",\n    \"security\": \"$sec\"")

        if (sec == "tls") {
            sb.append(",\n    \"tlsSettings\": { \"serverName\": \"${escapeJson(profile.sni.ifBlank { profile.host })}\" }")
        } else if (sec == "reality") {
            sb.append(
                ",\n    \"realitySettings\": { " +
                    "\"serverName\": \"${escapeJson(profile.sni)}\", " +
                    "\"publicKey\": \"${escapeJson(profile.publicKey)}\", " +
                    "\"shortId\": \"${escapeJson(profile.shortId)}\", " +
                    "\"fingerprint\": \"${escapeJson(profile.fingerprint.ifBlank { "chrome" })}\" }"
            )
        }

        if (net == "ws") {
            sb.append(
                ",\n    \"wsSettings\": { " +
                    "\"path\": \"${escapeJson(profile.wsPath.ifBlank { "/" })}\", " +
                    "\"headers\": { \"Host\": \"${escapeJson(profile.wsHost.ifBlank { profile.sni.ifBlank { profile.host } })}\" } }"
            )
        } else if (net == "grpc") {
            sb.append(
                ",\n    \"grpcSettings\": { \"serviceName\": \"${escapeJson(profile.grpcServiceName)}\" }"
            )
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
