package com.example.proxy

import android.os.Build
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
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-Kotlin Shadowsocks AEAD client supporting:
 * - aes-128-gcm
 * - aes-256-gcm
 * - chacha20-ietf-poly1305 / chacha20-poly1305 (Android API 28+)
 */
object ShadowsocksAead {
    private const val TAG_SIZE = 16
    private const val NONCE_SIZE = 12
    private const val MAX_CHUNK_SIZE = 0x3FFF
    private val SUBKEY_INFO = "ss-subkey".toByteArray(StandardCharsets.US_ASCII)
    private val secureRandom = SecureRandom()

    data class CipherSpec(
        val keySize: Int,
        val saltSize: Int,
        val transformation: String,
        val keyAlgorithm: String,
        val isChaCha: Boolean
    )

    fun resolveCipherSpec(method: String): CipherSpec {
        return when (method.lowercase().trim()) {
            "aes-128-gcm" -> CipherSpec(
                keySize = 16,
                saltSize = 16,
                transformation = "AES/GCM/NoPadding",
                keyAlgorithm = "AES",
                isChaCha = false
            )

            "aes-256-gcm" -> CipherSpec(
                keySize = 32,
                saltSize = 32,
                transformation = "AES/GCM/NoPadding",
                keyAlgorithm = "AES",
                isChaCha = false
            )

            "chacha20-ietf-poly1305", "chacha20-poly1305" -> {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                    throw IOException("الگوریتم ChaCha20-Poly1305 نیازمند اندروید ۹ یا بالاتر است.")
                }
                CipherSpec(
                    keySize = 32,
                    saltSize = 32,
                    transformation = "ChaCha20-Poly1305",
                    keyAlgorithm = "ChaCha20",
                    isChaCha = true
                )
            }

            else -> throw IOException("الگوریتم رمزنگاری پشتیبانی نمی‌شود: $method")
        }
    }

    fun openTunnel(
        serverHost: String,
        serverPort: Int,
        method: String,
        password: String,
        targetHost: String,
        targetPort: Int,
        connectTimeoutMs: Int = 10_000
    ): TunnelStream {
        val spec = resolveCipherSpec(method)
        val masterKey = evpBytesToKey(password.toByteArray(StandardCharsets.UTF_8), spec.keySize)

        val socket = Socket()
        socket.tcpNoDelay = true
        socket.soTimeout = 30_000
        socket.connect(InetSocketAddress(serverHost, serverPort), connectTimeoutMs)

        val rawOut = socket.getOutputStream()
        val rawIn = socket.getInputStream()

        // Generate client salt and derive write subkey
        val writeSalt = ByteArray(spec.saltSize).also { secureRandom.nextBytes(it) }
        val writeSubkey = hkdfSha1(masterKey, writeSalt, SUBKEY_INFO, spec.keySize)
        val writer = AeadWriter(rawOut, spec, writeSubkey, writeSalt)

        // Send target address header as the first AEAD chunk
        val targetAddr = encodeTargetAddress(targetHost, targetPort)
        writer.writeChunk(targetAddr)

        val reader = AeadReader(rawIn, spec, masterKey)
        return SsTunnelStream(socket, reader, writer)
    }

    private class SsTunnelStream(
        private val socket: Socket,
        private val reader: AeadReader,
        private val writer: AeadWriter
    ) : TunnelStream {
        override fun read(buffer: ByteArray): Int = reader.read(buffer)
        override fun write(buffer: ByteArray, offset: Int, length: Int) {
            writer.write(buffer, offset, length)
        }

        override fun close() {
            runCatching { socket.close() }
        }
    }

    private class AeadWriter(
        private val out: OutputStream,
        private val spec: CipherSpec,
        private val subkey: ByteArray,
        private val initialSalt: ByteArray
    ) {
        private val nonce = ByteArray(NONCE_SIZE)
        private var saltSent = false
        private val cipher = Cipher.getInstance(spec.transformation)
        private val keySpec = SecretKeySpec(subkey, spec.keyAlgorithm)

        @Synchronized
        fun write(buffer: ByteArray, offset: Int, length: Int) {
            var remaining = length
            var pos = offset
            while (remaining > 0) {
                val chunkLen = minOf(remaining, MAX_CHUNK_SIZE)
                val chunk = buffer.copyOfRange(pos, pos + chunkLen)
                writeChunk(chunk)
                pos += chunkLen
                remaining -= chunkLen
            }
        }

        @Synchronized
        fun writeChunk(payload: ByteArray) {
            if (!saltSent) {
                out.write(initialSalt)
                saltSent = true
            }
            val lenBytes = byteArrayOf(
                ((payload.size ushr 8) and 0x3F).toByte(),
                (payload.size and 0xFF).toByte()
            )
            val encLen = encrypt(lenBytes)
            val encPayload = encrypt(payload)
            out.write(encLen)
            out.write(encPayload)
            out.flush()
        }

        private fun encrypt(plain: ByteArray): ByteArray {
            if (spec.isChaCha) {
                cipher.init(Cipher.ENCRYPT_MODE, keySpec, IvParameterSpec(nonce))
            } else {
                cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(TAG_SIZE * 8, nonce))
            }
            val encrypted = cipher.doFinal(plain)
            incrementNonceLE(nonce)
            return encrypted
        }
    }

    private class AeadReader(
        input: InputStream,
        private val spec: CipherSpec,
        private val masterKey: ByteArray
    ) {
        private val dataIn = DataInputStream(input)
        private val nonce = ByteArray(NONCE_SIZE)
        private var cipher: Cipher? = null
        private var keySpec: SecretKeySpec? = null
        private var pendingPlain: ByteArray = ByteArray(0)
        private var pendingOffset: Int = 0

        fun read(buffer: ByteArray): Int {
            if (pendingOffset < pendingPlain.size) {
                val count = minOf(buffer.size, pendingPlain.size - pendingOffset)
                System.arraycopy(pendingPlain, pendingOffset, buffer, 0, count)
                pendingOffset += count
                return count
            }
            if (keySpec == null) {
                val salt = ByteArray(spec.saltSize)
                try {
                    dataIn.readFully(salt)
                } catch (_: EOFException) {
                    return -1
                }
                val subkey = hkdfSha1(masterKey, salt, SUBKEY_INFO, spec.keySize)
                keySpec = SecretKeySpec(subkey, spec.keyAlgorithm)
                cipher = Cipher.getInstance(spec.transformation)
            }
            val encLen = ByteArray(2 + TAG_SIZE)
            try {
                dataIn.readFully(encLen)
            } catch (_: EOFException) {
                return -1
            }
            val lenBytes = decrypt(encLen)
            val payloadLen = ((lenBytes[0].toInt() and 0x3F) shl 8) or (lenBytes[1].toInt() and 0xFF)
            if (payloadLen == 0) return 0

            val encPayload = ByteArray(payloadLen + TAG_SIZE)
            dataIn.readFully(encPayload)
            pendingPlain = decrypt(encPayload)
            pendingOffset = 0

            val count = minOf(buffer.size, pendingPlain.size)
            System.arraycopy(pendingPlain, 0, buffer, 0, count)
            pendingOffset = count
            return count
        }

        private fun decrypt(cipherText: ByteArray): ByteArray {
            val activeCipher = cipher ?: throw IOException("Cipher not initialized")
            val activeKey = keySpec ?: throw IOException("Subkey not initialized")
            if (spec.isChaCha) {
                activeCipher.init(Cipher.DECRYPT_MODE, activeKey, IvParameterSpec(nonce))
            } else {
                activeCipher.init(Cipher.DECRYPT_MODE, activeKey, GCMParameterSpec(TAG_SIZE * 8, nonce))
            }
            val decrypted = activeCipher.doFinal(cipherText)
            incrementNonceLE(nonce)
            return decrypted
        }
    }

    private fun incrementNonceLE(nonce: ByteArray) {
        for (i in nonce.indices) {
            nonce[i] = (nonce[i] + 1).toByte()
            if (nonce[i].toInt() != 0) break
        }
    }

    private fun evpBytesToKey(password: ByteArray, keyLen: Int): ByteArray {
        val md5 = MessageDigest.getInstance("MD5")
        val derived = ByteArrayOutputStream()
        var previous = ByteArray(0)
        while (derived.size() < keyLen) {
            md5.reset()
            if (previous.isNotEmpty()) md5.update(previous)
            md5.update(password)
            previous = md5.digest()
            derived.write(previous)
        }
        return derived.toByteArray().copyOf(keyLen)
    }

    private fun hkdfSha1(ikm: ByteArray, salt: ByteArray, info: ByteArray, outLen: Int): ByteArray {
        val hmac = Mac.getInstance("HmacSHA1")
        val realSalt = if (salt.isEmpty()) ByteArray(20) else salt
        hmac.init(SecretKeySpec(realSalt, "HmacSHA1"))
        val prk = hmac.doFinal(ikm)

        val result = ByteArrayOutputStream()
        var t = ByteArray(0)
        var counter = 1
        while (result.size() < outLen) {
            hmac.init(SecretKeySpec(prk, "HmacSHA1"))
            if (t.isNotEmpty()) hmac.update(t)
            hmac.update(info)
            hmac.update(counter.toByte())
            t = hmac.doFinal()
            result.write(t)
            counter++
        }
        return result.toByteArray().copyOf(outLen)
    }

    private fun encodeTargetAddress(host: String, port: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val ipv4 = parseIpv4(host)
        when {
            ipv4 != null -> {
                out.write(0x01)
                out.write(ipv4)
            }

            host.contains(':') -> {
                val ipv6 = InetAddress.getByName(host).address
                out.write(0x04)
                out.write(ipv6)
            }

            else -> {
                val domainBytes = host.toByteArray(StandardCharsets.US_ASCII)
                out.write(0x03)
                out.write(domainBytes.size and 0xFF)
                out.write(domainBytes)
            }
        }
        out.write((port ushr 8) and 0xFF)
        out.write(port and 0xFF)
        return out.toByteArray()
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
