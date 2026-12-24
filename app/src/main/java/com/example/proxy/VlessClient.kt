package com.example.proxy

import android.os.Build
import android.util.Base64
import com.example.data.TunnelProfile
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.UUID
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

interface TunnelStream {
    fun read(buffer: ByteArray): Int
    fun write(buffer: ByteArray, offset: Int, length: Int)
    fun close()
}

/**
 * Pure-Kotlin VLESS v0 client supporting:
 * - TCP (plain or TLS with SNI/ALPN)
 * - WebSocket (RFC 6455 binary framing, plain or TLS)
 */
object VlessClient {
    private val secureRandom = SecureRandom()

    fun openTunnel(
        profile: TunnelProfile,
        targetHost: String,
        targetPort: Int,
        connectTimeoutMs: Int = 10_000
    ): TunnelStream {
        val security = profile.security.lowercase().ifBlank { "none" }
        val network = profile.network.lowercase().ifBlank { "tcp" }

        if (security == "reality") {
            throw IOException("VLESS Reality نیازمند هسته بومی Xray/sing-box است. از تب اکسپرس خروجی JSON بگیرید.")
        }
        if (network != "tcp" && network != "ws") {
            throw IOException("حالت انتقال $network در موتور بومی پشتیبانی نمی‌شود. از خروجی Xray استفاده کنید.")
        }

        val tcpSocket = Socket()
        tcpSocket.tcpNoDelay = true
        tcpSocket.soTimeout = 30_000
        tcpSocket.connect(InetSocketAddress(profile.host, profile.port), connectTimeoutMs)

        val effectiveSocket: Socket = if (security == "tls") {
            val sniHost = profile.sni.ifBlank { profile.wsHost }.ifBlank { profile.host }
            val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val sslSocket = sslFactory.createSocket(tcpSocket, sniHost, profile.port, true) as SSLSocket
            val params = sslSocket.sslParameters
            runCatching { params.serverNames = listOf(SNIHostName(sniHost)) }
            if (profile.alpn.isNotBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val protocols = profile.alpn.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toTypedArray()
                if (protocols.isNotEmpty()) {
                    params.applicationProtocols = protocols
                }
            }
            sslSocket.sslParameters = params
            sslSocket.startHandshake()
            sslSocket
        } else {
            tcpSocket
        }

        val rawIn = BufferedInputStream(effectiveSocket.getInputStream())
        val rawOut = effectiveSocket.getOutputStream()

        val stream: TunnelStream = if (network == "ws") {
            val wsHost = profile.wsHost.ifBlank { profile.sni }.ifBlank { profile.host }
            val wsPath = profile.wsPath.ifBlank { "/" }.let { if (it.startsWith("/")) it else "/$it" }
            performWebSocketUpgrade(rawIn, rawOut, wsHost, wsPath)
            WebSocketTunnelStream(effectiveSocket, rawIn, rawOut)
        } else {
            RawSocketTunnelStream(effectiveSocket, rawIn, rawOut)
        }

        // Write VLESS v0 request header
        val header = buildVlessRequestHeader(profile.passwordOrUuid, targetHost, targetPort)
        stream.write(header, 0, header.size)

        return VlessResponseStrippingStream(stream)
    }

    private fun buildVlessRequestHeader(uuidStr: String, targetHost: String, targetPort: Int): ByteArray {
        val uuid = parseUuidBytes(uuidStr)
        val out = ByteArrayOutputStream()
        out.write(0x00) // VLESS version 0
        out.write(uuid) // 16-byte UUID
        out.write(0x00) // Addons length = 0
        out.write(0x01) // Command: TCP
        out.write((targetPort ushr 8) and 0xFF)
        out.write(targetPort and 0xFF)

        val ipv4 = parseIpv4(targetHost)
        when {
            ipv4 != null -> {
                out.write(0x01) // ATYP IPv4
                out.write(ipv4)
            }

            targetHost.contains(':') -> {
                val ipv6 = InetAddress.getByName(targetHost).address
                out.write(0x03) // ATYP IPv6 (VLESS uses 0x03 for IPv6, 0x02 for domain!)
                out.write(ipv6)
            }

            else -> {
                val domainBytes = targetHost.toByteArray(StandardCharsets.US_ASCII)
                out.write(0x02) // ATYP Domain
                out.write(domainBytes.size and 0xFF)
                out.write(domainBytes)
            }
        }
        return out.toByteArray()
    }

    private fun parseUuidBytes(uuidStr: String): ByteArray {
        val uuid = UUID.fromString(uuidStr.trim())
        val bytes = ByteArray(16)
        var msb = uuid.mostSignificantBits
        var lsb = uuid.leastSignificantBits
        for (i in 7 downTo 0) {
            bytes[i] = (msb and 0xFF).toByte()
            msb = msb ushr 8
        }
        for (i in 15 downTo 8) {
            bytes[i] = (lsb and 0xFF).toByte()
            lsb = lsb ushr 8
        }
        return bytes
    }

    private fun performWebSocketUpgrade(
        input: BufferedInputStream,
        output: OutputStream,
        hostHeader: String,
        path: String
    ) {
        val keyBytes = ByteArray(16).also { secureRandom.nextBytes(it) }
        val wsKey = Base64.encodeToString(keyBytes, Base64.NO_WRAP)
        val request = buildString {
            append("GET ").append(path).append(" HTTP/1.1\r\n")
            append("Host: ").append(hostHeader).append("\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Key: ").append(wsKey).append("\r\n")
            append("Sec-WebSocket-Version: 13\r\n")
            append("\r\n")
        }
        output.write(request.toByteArray(StandardCharsets.US_ASCII))
        output.flush()

        val headerBytes = ByteArrayOutputStream()
        var matched = 0
        val terminator = byteArrayOf('\r'.code.toByte(), '\n'.code.toByte(), '\r'.code.toByte(), '\n'.code.toByte())
        while (headerBytes.size() < 16_384) {
            val b = input.read()
            if (b == -1) throw IOException("ارتباط WebSocket توسط سرور بسته شد.")
            headerBytes.write(b)
            if (b.toByte() == terminator[matched]) {
                matched++
                if (matched == terminator.size) break
            } else {
                matched = if (b.toByte() == terminator[0]) 1 else 0
            }
        }
        val responseText = headerBytes.toString(StandardCharsets.US_ASCII.name())
        val firstLine = responseText.lineSequence().firstOrNull().orEmpty()
        if (!firstLine.contains("101")) {
            throw IOException("عدم پذیرش WebSocket Upgrade: $firstLine")
        }
    }

    private class VlessResponseStrippingStream(
        private val delegate: TunnelStream
    ) : TunnelStream {
        private var headerStripped = false
        private val temp = ByteArray(1024)
        private var carry = ByteArray(0)
        private var carryPos = 0

        override fun read(buffer: ByteArray): Int {
            if (carryPos < carry.size) {
                val n = minOf(buffer.size, carry.size - carryPos)
                System.arraycopy(carry, carryPos, buffer, 0, n)
                carryPos += n
                return n
            }
            if (headerStripped) {
                return delegate.read(buffer)
            }
            val collected = ByteArrayOutputStream()
            while (collected.size() < 2) {
                val n = delegate.read(temp)
                if (n <= 0) return -1
                collected.write(temp, 0, n)
            }
            var raw = collected.toByteArray()
            val addonsLen = raw[1].toInt() and 0xFF
            val totalHeaderLen = 2 + addonsLen
            while (collected.size() < totalHeaderLen) {
                val n = delegate.read(temp)
                if (n <= 0) return -1
                collected.write(temp, 0, n)
            }
            raw = collected.toByteArray()
            headerStripped = true
            val remaining = raw.size - totalHeaderLen
            if (remaining <= 0) {
                return delegate.read(buffer)
            }
            carry = raw.copyOfRange(totalHeaderLen, raw.size)
            carryPos = 0
            val copyLen = minOf(buffer.size, carry.size)
            System.arraycopy(carry, 0, buffer, 0, copyLen)
            carryPos = copyLen
            return copyLen
        }

        override fun write(buffer: ByteArray, offset: Int, length: Int) {
            delegate.write(buffer, offset, length)
        }

        override fun close() = delegate.close()
    }

    private class RawSocketTunnelStream(
        private val socket: Socket,
        private val input: InputStream,
        private val output: OutputStream
    ) : TunnelStream {
        override fun read(buffer: ByteArray): Int = input.read(buffer)
        override fun write(buffer: ByteArray, offset: Int, length: Int) {
            output.write(buffer, offset, length)
            output.flush()
        }

        override fun close() {
            runCatching { socket.close() }
        }
    }

    private class WebSocketTunnelStream(
        private val socket: Socket,
        input: InputStream,
        private val output: OutputStream
    ) : TunnelStream {
        private val dataIn = DataInputStream(input)
        private var pending = ByteArray(0)
        private var pendingOffset = 0

        override fun read(buffer: ByteArray): Int {
            if (pendingOffset < pending.size) {
                val count = minOf(buffer.size, pending.size - pendingOffset)
                System.arraycopy(pending, pendingOffset, buffer, 0, count)
                pendingOffset += count
                return count
            }
            while (true) {
                val b0: Int
                val b1: Int
                try {
                    b0 = dataIn.readUnsignedByte()
                    b1 = dataIn.readUnsignedByte()
                } catch (_: EOFException) {
                    return -1
                }
                val opcode = b0 and 0x0F
                val masked = (b1 and 0x80) != 0
                var len = (b1 and 0x7F).toLong()
                if (len == 126L) {
                    len = dataIn.readUnsignedShort().toLong()
                } else if (len == 127L) {
                    len = dataIn.readLong()
                }
                if (len < 0 || len > 16 * 1024 * 1024) {
                    throw IOException("Invalid WebSocket frame length: $len")
                }
                val maskKey = if (masked) ByteArray(4).also { dataIn.readFully(it) } else null
                val payload = ByteArray(len.toInt())
                if (payload.isNotEmpty()) {
                    dataIn.readFully(payload)
                    if (maskKey != null) {
                        for (i in payload.indices) {
                            payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
                        }
                    }
                }
                when (opcode) {
                    0x08 -> return -1 // Close frame
                    0x09 -> sendFrame(0x0A, payload) // Ping -> Pong
                    0x0A -> continue // Ignore Pong
                    0x01, 0x02, 0x00 -> {
                        if (payload.isEmpty()) continue
                        pending = payload
                        pendingOffset = 0
                        val count = minOf(buffer.size, payload.size)
                        System.arraycopy(payload, 0, buffer, 0, count)
                        pendingOffset = count
                        return count
                    }
                }
            }
        }

        override fun write(buffer: ByteArray, offset: Int, length: Int) {
            val payload = buffer.copyOfRange(offset, offset + length)
            sendFrame(0x02, payload)
        }

        @Synchronized
        private fun sendFrame(opcode: Int, payload: ByteArray) {
            val mask = ByteArray(4).also { secureRandom.nextBytes(it) }
            output.write(0x80 or (opcode and 0x0F))
            val len = payload.size
            when {
                len < 126 -> output.write(0x80 or len)
                len <= 65535 -> {
                    output.write(0x80 or 126)
                    output.write((len ushr 8) and 0xFF)
                    output.write(len and 0xFF)
                }

                else -> {
                    output.write(0x80 or 127)
                    val l = len.toLong()
                    for (shift in 56 downTo 0 step 8) {
                        output.write(((l ushr shift) and 0xFF).toInt())
                    }
                }
            }
            output.write(mask)
            val masked = ByteArray(len)
            for (i in 0 until len) {
                masked[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
            }
            output.write(masked)
            output.flush()
        }

        override fun close() {
            runCatching { socket.close() }
        }
    }

    private fun parseIpv4(host: String): ByteArray? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val bytes = ByteArray(4)
        for (i in 0..3) {
            val v = parts[i].toIntOrNull() ?: return null
            if (v !in 0..255) return null
            bytes[i] = v.toByte()
        }
        return bytes
    }
}
