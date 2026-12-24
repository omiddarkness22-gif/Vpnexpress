package com.example.proxy

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.TunnelDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Real Android VpnService that creates a system-wide TUN interface (tun0)
 * and hands its file descriptor to Xray-core's native `tun` inbound (`xray.tun.fd`).
 *
 * Excludes this app's own package via addDisallowedApplication so Xray's outbound
 * VLESS/Shadowsocks sockets connect directly over cellular/Wi-Fi without looping.
 */
class DualBridgeVpnService : VpnService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tunInterface: ParcelFileDescriptor? = null
    private var xrayEngine: XrayCoreEngine? = null
    @Volatile
    private var failedWithError = false

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                failedWithError = false
                stopVpn(resetState = true)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                failedWithError = false
                val profileId = intent.getLongExtra(EXTRA_PROFILE_ID, -1L)
                val socksPort = intent.getIntExtra(EXTRA_SOCKS_PORT, 10808)
                val httpPort = intent.getIntExtra(EXTRA_HTTP_PORT, 10809)
                val allowLan = intent.getBooleanExtra(EXTRA_ALLOW_LAN, false)

                try {
                    startForeground(
                        NOTIFICATION_ID,
                        buildNotification("در حال برقراری VPN کل سیستم...")
                    )
                } catch (e: Exception) {
                    failAndStop("خطای شروع سرویس VPN: ${e.message ?: "نامشخص"}")
                    return START_NOT_STICKY
                }

                if (!XrayCoreEngine.isAvailable) {
                    failAndStop("حالت VPN کل سیستم نیازمند هسته Xray (libv2ray.aar) است.")
                    return START_NOT_STICKY
                }

                if (profileId <= 0L) {
                    failAndStop("ابتدا یک کانفیگ Shadowsocks یا VLESS انتخاب کنید.")
                    return START_NOT_STICKY
                }

                serviceScope.launch {
                    try {
                        stopVpn(resetState = false)
                        val profile = TunnelDatabase.getInstance(applicationContext)
                            .tunnelDao()
                            .getById(profileId)
                        if (profile == null) {
                            failAndStop("کانفیگ انتخاب‌شده پیدا نشد.")
                            return@launch
                        }

                        val builder = Builder()
                            .setSession("DualBridge VPN")
                            .setMtu(1500)
                            .addAddress("10.10.14.1", 30)
                            .addRoute("0.0.0.0", 0)
                            .addDnsServer("1.1.1.1")
                            .addDnsServer("8.8.8.8")

                        runCatching { builder.addDisallowedApplication(packageName) }

                        val pfd = builder.establish()
                            ?: throw IllegalStateException("اجازه ساخت رابط VPN توسط اندروید داده نشد.")
                        tunInterface = pfd

                        val engine = XrayCoreEngine(
                            context = applicationContext,
                            profile = profile,
                            socksPort = socksPort,
                            httpPort = httpPort,
                            allowLan = allowLan,
                            enableTun = true,
                            tunFd = pfd.fd
                        )
                        xrayEngine = engine
                        engine.start()

                        updateNotification("متصل (VPN کل سیستم) • ${profile.name}")
                    } catch (e: Exception) {
                        failAndStop(e.message ?: "خطا در برقراری VPN کل سیستم")
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onRevoke() {
        // Triggered when another VPN (such as ExpressVPN) takes over the Android VPN slot
        failedWithError = false
        BridgeStateHolder.log(LogLevel.WARN, "رابط VPN سیستم توسط یک برنامه VPN دیگر گرفته شد.")
        stopVpn(resetState = true)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopVpn(resetState = !failedWithError)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun failAndStop(message: String) {
        failedWithError = true
        stopVpn(resetState = false)
        BridgeStateHolder.setError(message)
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun stopVpn(resetState: Boolean) {
        xrayEngine?.stop(resetState = resetState)
        xrayEngine = null
        runCatching { tunInterface?.close() }
        tunInterface = null
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                DualBridgeService.CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(content: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID, buildNotification(content))
    }

    private fun buildNotification(subtitle: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, DualBridgeVpnService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            2,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, DualBridgeService.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle("DualBridge VPN فعال است")
            .setContentText(subtitle)
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.notif_action_stop),
                stopPending
            )
            .build()
    }

    companion object {
        const val NOTIFICATION_ID = 4402
        const val ACTION_START = "com.example.dualbridge.VPN_START"
        const val ACTION_STOP = "com.example.dualbridge.VPN_STOP"
        const val EXTRA_PROFILE_ID = "extra_profile_id"
        const val EXTRA_SOCKS_PORT = "extra_socks_port"
        const val EXTRA_HTTP_PORT = "extra_http_port"
        const val EXTRA_ALLOW_LAN = "extra_allow_lan"

        fun start(
            context: Context,
            profileId: Long,
            socksPort: Int,
            httpPort: Int,
            allowLan: Boolean
        ) {
            val intent = Intent(context, DualBridgeVpnService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PROFILE_ID, profileId)
                putExtra(EXTRA_SOCKS_PORT, socksPort)
                putExtra(EXTRA_HTTP_PORT, httpPort)
                putExtra(EXTRA_ALLOW_LAN, allowLan)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, DualBridgeVpnService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
