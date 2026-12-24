package com.example.proxy

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.EngineSupportLevel
import com.example.data.TunnelDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DualBridgeService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var localEngine: LocalProxyEngine? = null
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
                stopEngines(resetState = true)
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
                        buildNotification("در حال راه‌اندازی پل ارتباطی...", socksPort, httpPort)
                    )
                } catch (e: Exception) {
                    failAndStop("خطای شروع سرویس پس‌زمینه: ${e.message ?: "نامشخص"}")
                    return START_NOT_STICKY
                }

                if (profileId <= 0L) {
                    failAndStop("ابتدا یک کانفیگ Shadowsocks یا VLESS انتخاب کنید.")
                    return START_NOT_STICKY
                }

                serviceScope.launch {
                    try {
                        stopEngines(resetState = false)
                        val profile = TunnelDatabase.getInstance(applicationContext)
                            .tunnelDao()
                            .getById(profileId)
                        if (profile == null) {
                            failAndStop("کانفیگ انتخاب‌شده پیدا نشد.")
                            return@launch
                        }

                        val useXrayCore = XrayCoreEngine.isAvailable
                        if (useXrayCore) {
                            val engine = XrayCoreEngine(
                                context = applicationContext,
                                profile = profile,
                                socksPort = socksPort,
                                httpPort = httpPort,
                                allowLan = allowLan
                            )
                            xrayEngine = engine
                            engine.start()
                        } else {
                            if (profile.supportLevel == EngineSupportLevel.EXPORT_REQUIRED) {
                                failAndStop(
                                    "کانفیگ ${profile.transportSummary} نیازمند هسته Xray است. از تب «اکسپرس» خروجی JSON بگیرید یا APK جدید را از گیتهاب (با هسته Xray) نصب کنید."
                                )
                                return@launch
                            }
                            val engine = LocalProxyEngine(
                                profile = profile,
                                socksPort = socksPort,
                                httpPort = httpPort,
                                allowLan = allowLan
                            )
                            localEngine = engine
                            engine.start()
                        }

                        val bindLabel = if (allowLan) "0.0.0.0" else "127.0.0.1"
                        val engineTag = if (useXrayCore) "Xray" else "Native"
                        updateNotification(
                            "[$engineTag] ${profile.name} • $bindLabel",
                            socksPort,
                            httpPort
                        )
                    } catch (e: Exception) {
                        failAndStop(e.message ?: "خطا در راه‌اندازی پل ارتباطی")
                    }
                }
            }
        }
        return START_STICKY
    }

    private fun failAndStop(message: String) {
        failedWithError = true
        stopEngines(resetState = false)
        BridgeStateHolder.setError(message)
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        stopEngines(resetState = !failedWithError)
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun stopEngines(resetState: Boolean) {
        xrayEngine?.stop(resetState = resetState)
        xrayEngine = null
        localEngine?.stop(resetState = resetState)
        localEngine = null
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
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

    private fun updateNotification(content: String, socksPort: Int, httpPort: Int) {
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID, buildNotification(content, socksPort, httpPort))
    }

    private fun buildNotification(subtitle: String, socksPort: Int, httpPort: Int): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, DualBridgeService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle(getString(R.string.notif_title_active))
            .setContentText("$subtitle • S:$socksPort H:$httpPort")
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
        const val CHANNEL_ID = "dualbridge_tunnel_channel"
        const val NOTIFICATION_ID = 4401
        const val ACTION_START = "com.example.dualbridge.ACTION_START"
        const val ACTION_STOP = "com.example.dualbridge.ACTION_STOP"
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
            val intent = Intent(context, DualBridgeService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PROFILE_ID, profileId)
                putExtra(EXTRA_SOCKS_PORT, socksPort)
                putExtra(EXTRA_HTTP_PORT, httpPort)
                putExtra(EXTRA_ALLOW_LAN, allowLan)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, DualBridgeService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
