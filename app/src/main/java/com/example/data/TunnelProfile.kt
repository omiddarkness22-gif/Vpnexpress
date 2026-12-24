package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class TunnelProtocol(val label: String, val shortBadge: String) {
    SHADOWSOCKS("Shadowsocks", "SS"),
    VLESS("VLESS", "VLESS")
}

enum class EngineSupportLevel {
    FULL_NATIVE,
    EXPORT_REQUIRED
}

@Entity(tableName = "tunnel_profiles")
data class TunnelProfile(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val protocol: String, // "SHADOWSOCKS" or "VLESS"
    val host: String,
    val port: Int,
    val passwordOrUuid: String,
    val method: String = "",
    val network: String = "tcp",
    val security: String = "none",
    val sni: String = "",
    val wsPath: String = "",
    val wsHost: String = "",
    val flow: String = "",
    val publicKey: String = "",
    val shortId: String = "",
    val fingerprint: String = "",
    val alpn: String = "",
    val grpcServiceName: String = "",
    val plugin: String = "",
    val rawUri: String = "",
    val lastPingMs: Int? = null,
    val lastTestedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
) {
    val protocolEnum: TunnelProtocol
        get() = runCatching { TunnelProtocol.valueOf(protocol) }.getOrDefault(TunnelProtocol.SHADOWSOCKS)

    val supportLevel: EngineSupportLevel
        get() = when (protocolEnum) {
            TunnelProtocol.SHADOWSOCKS -> {
                val normalized = method.lowercase()
                val supportedCipher = normalized in setOf(
                    "aes-128-gcm",
                    "aes-256-gcm",
                    "chacha20-ietf-poly1305",
                    "chacha20-poly1305"
                )
                if (supportedCipher && plugin.isBlank()) {
                    EngineSupportLevel.FULL_NATIVE
                } else {
                    EngineSupportLevel.EXPORT_REQUIRED
                }
            }

            TunnelProtocol.VLESS -> {
                val net = network.lowercase().ifBlank { "tcp" }
                val sec = security.lowercase().ifBlank { "none" }
                val netOk = net == "tcp" || net == "ws"
                val secOk = sec == "none" || sec == "tls"
                val noXtlsFlow = flow.isBlank()
                if (netOk && secOk && noXtlsFlow) {
                    EngineSupportLevel.FULL_NATIVE
                } else {
                    EngineSupportLevel.EXPORT_REQUIRED
                }
            }
        }

    val transportSummary: String
        get() = when (protocolEnum) {
            TunnelProtocol.SHADOWSOCKS -> {
                val base = method.uppercase().ifBlank { "UNKNOWN" }
                if (plugin.isNotBlank()) "$base • PLUGIN" else base
            }

            TunnelProtocol.VLESS -> {
                val parts = mutableListOf(network.uppercase().ifBlank { "TCP" })
                val sec = security.lowercase()
                if (sec.isNotBlank() && sec != "none") parts.add(sec.uppercase())
                if (flow.isNotBlank()) parts.add("XTLS")
                parts.joinToString(" • ")
            }
        }
}
