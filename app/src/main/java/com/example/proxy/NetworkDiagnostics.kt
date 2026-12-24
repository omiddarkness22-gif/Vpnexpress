package com.example.proxy

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Proxy
import java.net.Socket
import java.net.URL
import javax.net.ssl.HttpsURLConnection

data class CompanionVpnStatus(
    val isExpressInstalled: Boolean = false,
    val isOpenVpnInstalled: Boolean = false,
    val isAnyVpnActive: Boolean = false,
    val localLanIpv4: String? = null
)

object NetworkDiagnostics {
    const val EXPRESS_VPN_PACKAGE = "com.expressvpn.vpn"
    const val OPENVPN_CONNECT_PACKAGE = "net.openvpn.openvpn"

    fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }

    fun launchApp(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun isAnyVpnActive(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        return runCatching {
            cm.allNetworks.any { network ->
                cm.getNetworkCapabilities(network)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            }
        }.getOrDefault(false)
    }

    fun observeVpnActive(context: Context): Flow<Boolean> = callbackFlow {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        trySend(isAnyVpnActive(context))

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(isAnyVpnActive(context))
            }

            override fun onLost(network: Network) {
                trySend(isAnyVpnActive(context))
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                trySend(isAnyVpnActive(context))
            }
        }

        if (cm != null) {
            runCatching { cm.registerDefaultNetworkCallback(callback) }
            val vpnRequest = android.net.NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            val vpnCallback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    trySend(true)
                }

                override fun onLost(network: Network) {
                    trySend(isAnyVpnActive(context))
                }
            }
            runCatching { cm.registerNetworkCallback(vpnRequest, vpnCallback) }
            awaitClose {
                runCatching { cm.unregisterNetworkCallback(callback) }
                runCatching { cm.unregisterNetworkCallback(vpnCallback) }
            }
        } else {
            awaitClose {}
        }
    }.distinctUntilChanged()

    fun getLocalLanIpv4(): String? {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            val candidates = mutableListOf<String>()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback || iface.name.startsWith("tun") || iface.name.startsWith("ppp")) {
                    continue
                }
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                            // Prefer hotspot subnet (192.168.43.x / 192.168.x.x)
                            if (iface.name.contains("ap", true) || iface.name.contains("wlan", true)) {
                                return ip
                            }
                            candidates.add(ip)
                        }
                    }
                }
            }
            candidates.firstOrNull()
        }.getOrNull()
    }

    suspend fun measureTcpPing(host: String, port: Int, timeoutMs: Int = 4_500): Int? =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            return@withContext runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), timeoutMs)
                }
                (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
            }.getOrNull()
        }

    /**
     * Real end-to-end verification through the local SOCKS5 listener.
     * Fetches the public IP visible through the Shadowsocks/VLESS tunnel.
     */
    suspend fun probeThroughLocalProxy(socksPort: Int): ProxyProbeResult =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            return@withContext try {
                val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksPort))
                val url = URL("https://api.ipify.org")
                val conn = (url.openConnection(proxy) as HttpsURLConnection).apply {
                    connectTimeout = 9_000
                    readTimeout = 9_000
                    requestMethod = "GET"
                }
                val code = conn.responseCode
                val body = BufferedReader(InputStreamReader(conn.inputStream)).use {
                    it.readLine()?.trim()
                }
                val elapsed = (System.currentTimeMillis() - start).toInt()
                conn.disconnect()
                if (code == 200 && !body.isNullOrBlank()) {
                    BridgeStateHolder.log(LogLevel.SUCCESS, "تست تانل موفق بود — IP خروجی: $body (${elapsed}ms)")
                    ProxyProbeResult(
                        isTesting = false,
                        success = true,
                        rttMs = elapsed,
                        exitIp = body,
                        message = "تانل واقعی فعال است و ترافیک عبور می‌کند."
                    )
                } else {
                    ProxyProbeResult(
                        isTesting = false,
                        success = false,
                        rttMs = elapsed,
                        message = "پاسخ نامعتبر از سرور تست (کد $code)"
                    )
                }
            } catch (e: Exception) {
                BridgeStateHolder.log(LogLevel.ERROR, "تست تانل ناموفق: ${e.message ?: "خطای اتصال"}")
                ProxyProbeResult(
                    isTesting = false,
                    success = false,
                    message = e.message ?: "امکان عبور ترافیک از پروکسی محلی وجود ندارد."
                )
            }
        }
}
