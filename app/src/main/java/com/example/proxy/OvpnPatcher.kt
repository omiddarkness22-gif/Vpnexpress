package com.example.proxy

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetAddress

data class OvpnPatchResult(
    val patchedContent: String,
    val suggestedFileName: String,
    val bypassedIps: List<String>,
    val switchedUdpToTcp: Boolean,
    val hadUdpPort1195: Boolean,
    val summaryFa: String
)

object OvpnPatcher {

    suspend fun patchForDualBridge(
        originalContent: String,
        originalFileName: String,
        upstreamHost: String,
        proxyHost: String,
        proxyPort: Int,
        useHttpProxy: Boolean
    ): Result<OvpnPatchResult> = withContext(Dispatchers.IO) {
        val normalized = originalContent.replace("\r\n", "\n").replace("\r", "\n")
        val looksValid = normalized.contains("remote ", ignoreCase = true) ||
            normalized.contains("<ca>", ignoreCase = true) ||
            normalized.lines().any { it.trim().equals("client", ignoreCase = true) }

        if (!looksValid) {
            return@withContext Result.failure(
                IllegalArgumentException("این فایل یک کانفیگ معتبر OpenVPN (.ovpn) نیست.")
            )
        }

        // Resolve VLESS/SS server IPv4 so OpenVPN routes it outside tun0 (prevents routing loop)
        val bypassedIps = resolveIpv4Addresses(upstreamHost)

        var switchedUdpToTcp = false
        var hadUdpPort1195 = false
        var hasRedirectGateway = false

        val cleanedLines = mutableListOf<String>()
        var insideXmlBlock = false

        for (line in normalized.lines()) {
            val trimmed = line.trim()

            if (trimmed.startsWith("<") && !trimmed.startsWith("</") && trimmed.endsWith(">")) {
                insideXmlBlock = true
                cleanedLines.add(line)
                continue
            }
            if (trimmed.startsWith("</") && trimmed.endsWith(">")) {
                insideXmlBlock = false
                cleanedLines.add(line)
                continue
            }
            if (insideXmlBlock) {
                cleanedLines.add(line)
                continue
            }

            val lower = trimmed.lowercase()

            when {
                lower.startsWith("socks-proxy") ||
                    lower.startsWith("http-proxy") ||
                    lower.startsWith("explicit-exit-notify") ||
                    lower == "fast-io" ||
                    lower.startsWith("# dualbridge") -> {
                    continue
                }

                lower.startsWith("proto ") -> {
                    if (lower.contains("udp")) {
                        switchedUdpToTcp = true
                    }
                    // Replaced by injected `proto tcp` below
                    continue
                }

                lower.startsWith("remote ") -> {
                    val tokens = trimmed.split(Regex("\\s+")).toMutableList()
                    if (tokens.size >= 3 && tokens[2] == "1195") {
                        hadUdpPort1195 = true
                    }
                    if (tokens.size >= 4 && tokens[3].lowercase().startsWith("udp")) {
                        tokens[3] = "tcp"
                        switchedUdpToTcp = true
                        cleanedLines.add(tokens.joinToString(" "))
                    } else {
                        cleanedLines.add(line)
                    }
                }

                lower.startsWith("redirect-gateway") -> {
                    hasRedirectGateway = true
                    cleanedLines.add(line)
                }

                else -> cleanedLines.add(line)
            }
        }

        val headerBlock = buildList {
            add("# DualBridge Chained ExpressVPN Profile")
            add("# Tunnel proxy: ${if (useHttpProxy) "HTTP" else "SOCKS5"} $proxyHost:$proxyPort")
            add("proto tcp")
            if (useHttpProxy) {
                add("http-proxy $proxyHost $proxyPort")
                add("http-proxy-retry")
            } else {
                add("socks-proxy $proxyHost $proxyPort")
                add("socks-proxy-retry")
            }
            bypassedIps.forEach { ip ->
                add("route $ip 255.255.255.255 net_gateway")
            }
            if (!hasRedirectGateway) {
                add("redirect-gateway def1")
            }
            add("keepalive 10 60")
            add("")
        }

        val patched = (headerBlock + cleanedLines).joinToString("\n")
        val baseName = originalFileName
            .substringBeforeLast('.')
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .ifBlank { "expressvpn" }
        val suggested = "${baseName}_dualbridge.ovpn"

        val summary = buildString {
            append("پروکسی ")
            append(if (useHttpProxy) "HTTP" else "SOCKS5")
            append(" روی $proxyHost:$proxyPort اضافه شد.")
            if (bypassedIps.isNotEmpty()) {
                append(" ضدلوپ برای ${bypassedIps.joinToString(", ")} فعال شد.")
            }
            if (switchedUdpToTcp) {
                append(" پروتکل UDP به TCP تبدیل شد.")
            }
        }

        Result.success(
            OvpnPatchResult(
                patchedContent = patched,
                suggestedFileName = suggested,
                bypassedIps = bypassedIps,
                switchedUdpToTcp = switchedUdpToTcp,
                hadUdpPort1195 = hadUdpPort1195,
                summaryFa = summary
            )
        )
    }

    private fun resolveIpv4Addresses(host: String): List<String> {
        if (host.isBlank()) return emptyList()
        return runCatching {
            InetAddress.getAllByName(host)
                .filterIsInstance<Inet4Address>()
                .mapNotNull { it.hostAddress }
                .distinct()
        }.getOrElse {
            if (Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(host.trim())) listOf(host.trim()) else emptyList()
        }
    }
}
