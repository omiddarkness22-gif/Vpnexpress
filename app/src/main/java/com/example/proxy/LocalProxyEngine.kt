package com.example.proxy

import com.example.data.EngineSupportLevel
import com.example.data.TunnelProfile
import com.example.data.TunnelProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets

/**
 * Dual-listener local proxy engine running WITHOUT claiming Android VpnService,
 * allowing ExpressVPN (or any second VPN app) to run concurrently.
 *
 * Exposes:
 * - SOCKS5 proxy (RFC 1928 CONNECT) on socksPort
 * - HTTP/HTTPS CONNECT proxy on httpPort
 */
class LocalProxyEngine(
    private val profile: TunnelProfile,
    private val socksPort: Int,
    private val httpPort: Int,
    private val allowLan: Boolean
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var socksServer: ServerSocket? = null
    private var httpServer: ServerSocket? = null
    private var socksJob: Job? = null
    private var httpJob: Job? = null

    fun start() {
        val bindHost = if (allowLan) "0.0.0.0" else "127.0.0.1"
        BridgeStateHolder.setStarting(
            profileId = profile.id,
            profileName = profile.name,
            protocolBadge = profile.protocolEnum.shortBadge,
            bindAddress = bindHost,
            socksPort = socksPort,
            httpPort = httpPort,
            allowLan = allowLan
        )

        if (profile.supportLevel == EngineSupportLevel.EXPORT_REQUIRED) {
            val msg = "این کانفیگ (${profile.transportSummary}) نیازمند هسته بومی Xray/sing-box است. از تب «اکسپرس» خروجی JSON بگیرید."
            BridgeStateHolder.setError(msg)
            throw IOException(msg)
        }

        val inetAddress = InetAddress.getByName(bindHost)
        val sServer = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(inetAddress, socksPort), 64)
        }
        val hServer = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(inetAddress, httpPort), 64)
        }
        socksServer = sServer
        httpServer = hServer

        BridgeStateHolder.setRunning()
        BridgeStateHolder.log(
            LogLevel.SUCCESS,
            "پل ارتباطی روی $bindHost راه‌اندازی شد (SOCKS5:$socksPort | HTTP:$httpPort)"
        )
        BridgeStateHolder.log(
            LogLevel.INFO,
            "سرور خروجی: ${profile.protocolEnum.label} ← ${profile.host}:${profile.port}"
        )

        socksJob = scope.launch {
            while (isActive && !sServer.isClosed) {
                try {
                    val client = sServer.accept()
                    launch { handleSocks5Client(client) }
                } catch (e: IOException) {
                    if (!sServer.isClosed) {
                        BridgeStateHolder.log(LogLevel.WARN, "خطای سوکت SOCKS5: ${e.message}")
                    }
                    break
                }
            }
        }

        httpJob = scope.launch {
            while (isActive && !hServer.isClosed) {
                try {
                    val client = hServer.accept()
                    launch { handleHttpProxyClient(client) }
                } catch (e: IOException) {
                    if (!hServer.isClosed) {
                        BridgeStateHolder.log(LogLevel.WARN, "خطای سوکت HTTP: ${e.message}")
                    }
                    break
                }
            }
        }
    }

    fun stop(resetState: Boolean = true) {
        if (resetState) BridgeStateHolder.setStopping()
        runCatching { socksServer?.close() }
        runCatching { httpServer?.close() }
        socksJob?.cancel()
        httpJob?.cancel()
        scope.cancel()
        if (resetState) {
            BridgeStateHolder.setDisconnected()
            BridgeStateHolder.log(LogLevel.INFO, "پل ارتباطی متوقف شد.")
        }
    }

    private suspend fun handleSocks5Client(client: Socket) {
        client.tcpNoDelay = true
        client.soTimeout = 30_000
        var tunnel: TunnelStream? = null
        BridgeStateHolder.onConnectionOpened()
        try {
            val rawIn = DataInputStream(BufferedInputStream(client.getInputStream()))
            val out = client.getOutputStream()

            // Greeting: VER, NMETHODS, METHODS...
            val version = rawIn.readUnsignedByte()
            if (version != 0x05) return
            val nMethods = rawIn.readUnsignedByte()
            val methods = ByteArray(nMethods)
            rawIn.readFully(methods)

            // Reply: no authentication required
            out.write(byteArrayOf(0x05, 0x00))
            out.flush()

            // Request: VER, CMD, RSV, ATYP, DST.ADDR, DST.PORT
            val reqVer = rawIn.readUnsignedByte()
            val cmd = rawIn.readUnsignedByte()
            rawIn.readUnsignedByte() // reserved
            val atyp = rawIn.readUnsignedByte()
            if (reqVer != 0x05 || cmd != 0x01) {
                out.write(byteArrayOf(0x05, 0x07, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                out.flush()
                return
            }

            val targetHost = when (atyp) {
                0x01 -> {
                    val ip = ByteArray(4)
                    rawIn.readFully(ip)
                    InetAddress.getByAddress(ip).hostAddress ?: return
                }

                0x03 -> {
                    val len = rawIn.readUnsignedByte()
                    val domain = ByteArray(len)
                    rawIn.readFully(domain)
                    String(domain, StandardCharsets.US_ASCII)
                }

                0x04 -> {
                    val ip6 = ByteArray(16)
                    rawIn.readFully(ip6)
                    InetAddress.getByAddress(ip6).hostAddress ?: return
                }

                else -> return
            }
            val targetPort = rawIn.readUnsignedShort()

            tunnel = openUpstreamTunnel(targetHost, targetPort)

            // Reply success
            out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
            out.flush()

            relayBidirectional(rawIn, out, tunnel)
        } catch (e: Exception) {
            BridgeStateHolder.log(LogLevel.WARN, "SOCKS5 خطا: ${e.message ?: "قطع ارتباط"}")
            runCatching {
                client.getOutputStream().write(byteArrayOf(0x05, 0x05, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                client.getOutputStream().flush()
            }
        } finally {
            runCatching { tunnel?.close() }
            runCatching { client.close() }
            BridgeStateHolder.onConnectionClosed()
        }
    }

    private suspend fun handleHttpProxyClient(client: Socket) {
        client.tcpNoDelay = true
        client.soTimeout = 30_000
        var tunnel: TunnelStream? = null
        BridgeStateHolder.onConnectionOpened()
        try {
            val rawIn = BufferedInputStream(client.getInputStream())
            val out = client.getOutputStream()

            val headerBytes = readHttpHeader(rawIn) ?: return
            val headerStr = String(headerBytes, StandardCharsets.ISO_8859_1)
            val firstLine = headerStr.lineSequence().firstOrNull()?.trim().orEmpty()
            val tokens = firstLine.split(' ')
            if (tokens.size < 2) return

            val method = tokens[0].uppercase()
            val target = tokens[1]

            if (method == "CONNECT") {
                val (host, port) = parseConnectTarget(target) ?: return
                tunnel = openUpstreamTunnel(host, port)
                out.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
                out.flush()
                relayBidirectional(rawIn, out, tunnel)
            } else {
                val (host, port) = parseHttpUrlTarget(target, headerStr) ?: return
                tunnel = openUpstreamTunnel(host, port)
                tunnel.write(headerBytes, 0, headerBytes.size)
                BridgeStateHolder.addTraffic(upDelta = headerBytes.size.toLong(), downDelta = 0L)
                relayBidirectional(rawIn, out, tunnel)
            }
        } catch (e: Exception) {
            BridgeStateHolder.log(LogLevel.WARN, "HTTP خطا: ${e.message ?: "قطع ارتباط"}")
            runCatching {
                client.getOutputStream()
                    .write("HTTP/1.1 502 Bad Gateway\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
                client.getOutputStream().flush()
            }
        } finally {
            runCatching { tunnel?.close() }
            runCatching { client.close() }
            BridgeStateHolder.onConnectionClosed()
        }
    }

    private fun openUpstreamTunnel(targetHost: String, targetPort: Int): TunnelStream {
        return when (profile.protocolEnum) {
            TunnelProtocol.SHADOWSOCKS -> ShadowsocksAead.openTunnel(
                serverHost = profile.host,
                serverPort = profile.port,
                method = profile.method,
                password = profile.passwordOrUuid,
                targetHost = targetHost,
                targetPort = targetPort
            )

            TunnelProtocol.VLESS -> VlessClient.openTunnel(
                profile = profile,
                targetHost = targetHost,
                targetPort = targetPort
            )
        }
    }

    private suspend fun relayBidirectional(
        clientIn: InputStream,
        clientOut: OutputStream,
        tunnel: TunnelStream
    ) {
        val upJob = scope.launch(Dispatchers.IO) {
            val buf = ByteArray(16 * 1024)
            try {
                while (isActive) {
                    val n = clientIn.read(buf)
                    if (n <= 0) break
                    tunnel.write(buf, 0, n)
                    BridgeStateHolder.addTraffic(upDelta = n.toLong(), downDelta = 0L)
                }
            } catch (_: IOException) {
            }
        }

        val downJob = scope.launch(Dispatchers.IO) {
            val buf = ByteArray(16 * 1024)
            try {
                while (isActive) {
                    val n = tunnel.read(buf)
                    if (n <= 0) break
                    clientOut.write(buf, 0, n)
                    clientOut.flush()
                    BridgeStateHolder.addTraffic(upDelta = 0L, downDelta = n.toLong())
                }
            } catch (_: IOException) {
            }
        }

        upJob.invokeOnCompletion { cause ->
            if (cause != null) downJob.cancel()
        }
        downJob.invokeOnCompletion {
            upJob.cancel()
        }

        downJob.join()
        upJob.cancel()
        runCatching { upJob.join() }
    }

    private fun readHttpHeader(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        var state = 0
        while (out.size() < 32_768) {
            val b = input.read()
            if (b == -1) return if (out.size() == 0) null else out.toByteArray()
            out.write(b)
            state = when {
                state == 0 && b == '\r'.code -> 1
                state == 1 && b == '\n'.code -> 2
                state == 2 && b == '\r'.code -> 3
                state == 3 && b == '\n'.code -> return out.toByteArray()
                b == '\r'.code -> 1
                else -> 0
            }
        }
        return null
    }

    private fun parseConnectTarget(target: String): Pair<String, Int>? {
        val idx = target.lastIndexOf(':')
        if (idx <= 0) return null
        val host = target.substring(0, idx).removePrefix("[").removeSuffix("]")
        val port = target.substring(idx + 1).toIntOrNull() ?: return null
        return host to port
    }

    private fun parseHttpUrlTarget(target: String, headerStr: String): Pair<String, Int>? {
        return try {
            val hostPortFromUrl = if (target.startsWith("http://", ignoreCase = true)) {
                val uri = java.net.URI(target)
                val h = uri.host ?: return null
                val p = if (uri.port > 0) uri.port else 80
                h to p
            } else {
                val hostLine = headerStr.lineSequence()
                    .firstOrNull { it.startsWith("Host:", ignoreCase = true) }
                    ?.substringAfter(':')
                    ?.trim()
                    ?: return null
                val idx = hostLine.lastIndexOf(':')
                if (idx > 0 && !hostLine.endsWith(']')) {
                    hostLine.substring(0, idx) to (hostLine.substring(idx + 1).toIntOrNull() ?: 80)
                } else {
                    hostLine to 80
                }
            }
            hostPortFromUrl
        } catch (_: Exception) {
            null
        }
    }
}
