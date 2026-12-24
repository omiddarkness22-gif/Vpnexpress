package com.example.proxy

import android.content.Context
import com.example.data.TunnelProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.lang.reflect.Proxy

/**
 * Runtime bridge to bundled Xray-core (libv2ray.aar from 2dust/AndroidLibXrayLite).
 * When app/libs/libv2ray.aar is packaged into the APK (automatically done in GitHub Actions),
 * this engine natively handles VLESS Reality, XTLS Vision, gRPC, xhttp, WS, TLS, and SS-2022
 * in pure non-VPN local proxy mode (tunFd = 0) so ExpressVPN can run simultaneously.
 *
 * Uses reflection so the project compiles cleanly even when libv2ray.aar is absent.
 */
class XrayCoreEngine(
    private val context: Context,
    private val profile: TunnelProfile,
    private val socksPort: Int,
    private val httpPort: Int,
    private val allowLan: Boolean,
    private val enableTun: Boolean = false,
    private val tunFd: Int = 0
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var controller: Any? = null
    private var statsJob: Job? = null

    fun start() {
        val bindHost = if (allowLan) "0.0.0.0" else "127.0.0.1"
        BridgeStateHolder.setStarting(
            profileId = profile.id,
            profileName = profile.name,
            protocolBadge = profile.protocolEnum.shortBadge,
            bindAddress = bindHost,
            socksPort = socksPort,
            httpPort = httpPort,
            allowLan = allowLan,
            isVpnMode = enableTun
        )

        val libClass = try {
            Class.forName("libv2ray.Libv2ray")
        } catch (_: Throwable) {
            throw IOException("هسته بومی Xray (libv2ray.aar) در این نسخه بیلد وجود ندارد.")
        }

        val callbackClass = Class.forName("libv2ray.CoreCallbackHandler")
        val callbackProxy = Proxy.newProxyInstance(
            callbackClass.classLoader,
            arrayOf(callbackClass)
        ) { _, method, args ->
            when (method.name) {
                "startup" -> {
                    BridgeStateHolder.log(LogLevel.INFO, "هسته Xray راه‌اندازی شد.")
                    0L
                }

                "shutdown" -> {
                    BridgeStateHolder.log(LogLevel.INFO, "هسته Xray متوقف شد.")
                    0L
                }

                "onEmitStatus" -> {
                    val msg = args?.getOrNull(1)?.toString().orEmpty()
                    if (msg.isNotBlank()) {
                        BridgeStateHolder.log(LogLevel.INFO, "Xray: $msg")
                    }
                    0L
                }

                else -> 0L
            }
        }

        // Initialize Xray environment directory if supported by this AAR version
        runCatching {
            val initMethod = libClass.methods.firstOrNull {
                it.name == "initCoreEnv" && it.parameterTypes.size == 2
            }
            initMethod?.invoke(null, context.filesDir.absolutePath, "")
        }

        val newControllerMethod = libClass.getMethod("newCoreController", callbackClass)
        val instance = newControllerMethod.invoke(null, callbackProxy)
            ?: throw IOException("ساخت CoreController در هسته Xray ناموفق بود.")
        controller = instance

        val configJson = ConfigExporter.xrayJson(
            profile = profile,
            socksPort = socksPort,
            httpPort = httpPort,
            listenHost = bindHost,
            enableTun = enableTun
        )

        try {
            val startLoop2 = instance.javaClass.methods.firstOrNull {
                it.name == "startLoop" && it.parameterTypes.size == 2
            }
            val startLoop1 = instance.javaClass.methods.firstOrNull {
                it.name == "startLoop" && it.parameterTypes.size == 1
            }

            when {
                startLoop2 != null -> {
                    val secondType = startLoop2.parameterTypes[1]
                    val tunArg: Any = if (secondType == Long::class.javaPrimitiveType || secondType == Long::class.java) {
                        tunFd.toLong()
                    } else {
                        tunFd
                    }
                    startLoop2.invoke(instance, configJson, tunArg)
                }

                startLoop1 != null -> {
                    if (enableTun) {
                        throw IOException("نسخه libv2ray.aar فعلی از ورودی tunFd پشتیبانی نمی‌کند.")
                    }
                    startLoop1.invoke(instance, configJson)
                }

                else -> throw IOException("متد startLoop در libv2ray پیدا نشد.")
            }
        } catch (e: java.lang.reflect.InvocationTargetException) {
            val causeMsg = e.targetException?.message ?: e.message ?: "خطای نامشخص در هسته Xray"
            throw IOException("خطای شروع Xray: $causeMsg", e.targetException ?: e)
        }

        BridgeStateHolder.setRunning()
        val modeLabel = if (enableTun) "VPN کل سیستم (tun0) + " else ""
        BridgeStateHolder.log(
            LogLevel.SUCCESS,
            "${modeLabel}هسته Xray روی $bindHost فعال شد (SOCKS5:$socksPort | HTTP:$httpPort)"
        )
        BridgeStateHolder.log(
            LogLevel.INFO,
            "مسیر خروجی: ${profile.protocolEnum.label} (${profile.transportSummary}) ← ${profile.host}:${profile.port}"
        )

        startTrafficPolling(instance)
    }

    private fun startTrafficPolling(instance: Any) {
        val queryAllMethod = instance.javaClass.methods.firstOrNull {
            it.name == "queryAllOutboundTrafficStats" && it.parameterTypes.isEmpty()
        }
        val queryStatsMethod = instance.javaClass.methods.firstOrNull {
            it.name == "queryStats" && it.parameterTypes.size == 2
        }

        statsJob = scope.launch {
            while (isActive) {
                delay(1000L)
                runCatching {
                    var up = 0L
                    var down = 0L
                    if (queryAllMethod != null) {
                        val raw = queryAllMethod.invoke(instance)?.toString().orEmpty()
                        raw.split(';').forEach { entry ->
                            val parts = entry.split(',')
                            if (parts.size == 3 && parts[0] == "proxy") {
                                val value = parts[2].toLongOrNull() ?: 0L
                                if (parts[1] == "uplink") up += value
                                else if (parts[1] == "downlink") down += value
                            }
                        }
                    } else if (queryStatsMethod != null) {
                        up = (queryStatsMethod.invoke(instance, "proxy", "uplink") as? Number)?.toLong() ?: 0L
                        down = (queryStatsMethod.invoke(instance, "proxy", "downlink") as? Number)?.toLong() ?: 0L
                    }
                    if (up > 0L || down > 0L) {
                        BridgeStateHolder.addTraffic(up, down)
                    }
                }
            }
        }
    }

    fun stop(resetState: Boolean = true) {
        statsJob?.cancel()
        statsJob = null
        controller?.let { instance ->
            runCatching {
                instance.javaClass.methods
                    .firstOrNull { it.name == "stopLoop" && it.parameterTypes.isEmpty() }
                    ?.invoke(instance)
            }
        }
        controller = null
        scope.cancel()
        if (resetState) {
            BridgeStateHolder.setDisconnected()
            BridgeStateHolder.log(LogLevel.INFO, "هسته Xray متوقف شد.")
        }
    }

    companion object {
        val isAvailable: Boolean by lazy {
            runCatching {
                Class.forName("libv2ray.Libv2ray")
                true
            }.getOrDefault(false)
        }
    }
}
