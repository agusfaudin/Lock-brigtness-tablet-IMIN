package com.imin.brightnesslock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Persistent foreground service that monitors Android system brightness changes
 * in real time and immediately clamps values above the configured maximum cap.
 */
class BrightnessLockService : Service() {

    companion object {
        const val CHANNEL_ID = "brightness_lock_channel"
        const val NOTIFICATION_ID = 1001

        const val ACTION_START = "com.imin.brightnesslock.ACTION_START"
        const val ACTION_ENFORCE_NOW = "com.imin.brightnesslock.ACTION_ENFORCE_NOW"
        const val ACTION_STOP = "com.imin.brightnesslock.ACTION_STOP"
        const val ACTION_STATUS_CHANGED = "com.imin.brightnesslock.ACTION_STATUS_CHANGED"

        private const val WATCHDOG_INTERVAL_MS = 3000L

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            try {
                val intent = Intent(context, BrightnessLockService::class.java).apply {
                    action = ACTION_START
                }
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                // Prevent startup crash if system temporarily blocks foreground service launch.
            }
        }

        fun enforceNow(context: Context) {
            try {
                val intent = Intent(context, BrightnessLockService::class.java).apply {
                    action = ACTION_ENFORCE_NOW
                }
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context) {
            try {
                val intent = Intent(context, BrightnessLockService::class.java).apply {
                    action = ACTION_STOP
                }
                context.startService(intent)
            } catch (_: Exception) {
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var observerRegistered = false
    private var lastNotifiedPercent = -1
    private var lastNotifiedCap = -1

    private val brightnessObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            super.onChange(selfChange, uri)
            if (BrightnessPrefs.isLockEnabled(this@BrightnessLockService)) {
                checkAndEnforce()
            } else {
                notifyUi()
            }
        }
    }

    private val watchdogRunnable = object : Runnable {
        override fun run() {
            if (BrightnessPrefs.isLockEnabled(this@BrightnessLockService)) {
                checkAndEnforce()
            }
            handler.postDelayed(this, WATCHDOG_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        registerObservers()
        handler.post(watchdogRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(true)
                }
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                if (BrightnessPrefs.isLockEnabled(this)) {
                    checkAndEnforce()
                } else {
                    updateNotification()
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacks(watchdogRunnable)
        unregisterObservers()
        notifyUi()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun registerObservers() {
        if (observerRegistered) return
        try {
            val resolver = contentResolver
            resolver.registerContentObserver(
                Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),
                false,
                brightnessObserver
            )
            resolver.registerContentObserver(
                Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE),
                false,
                brightnessObserver
            )
            observerRegistered = true
        } catch (_: Exception) {
        }
    }

    private fun unregisterObservers() {
        if (!observerRegistered) return
        try {
            contentResolver.unregisterContentObserver(brightnessObserver)
        } catch (_: Exception) {
        }
        observerRegistered = false
    }

    private fun checkAndEnforce() {
        val result = BrightnessController.enforceMaxCap(this)
        val currentPercent = BrightnessController.rawToPercent(result.newRaw)
        if (
            result.clamped ||
            result.autoModeDisabled ||
            currentPercent != lastNotifiedPercent ||
            result.maxPercent != lastNotifiedCap
        ) {
            lastNotifiedPercent = currentPercent
            lastNotifiedCap = result.maxPercent
            updateNotification()
            notifyUi()
        }
    }

    private fun notifyUi() {
        sendBroadcast(Intent(ACTION_STATUS_CHANGED).setPackage(packageName))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val currentRaw = BrightnessController.getCurrentRawBrightness(this)
        val currentPercent = BrightnessController.rawToPercent(currentRaw)
        val maxPercent = BrightnessPrefs.getMaxPercent(this)
        val canWrite = BrightnessController.canWriteSettings(this)

        val statusText = when {
            !canWrite -> getString(R.string.notif_text_need_permission)
            !BrightnessPrefs.isLockEnabled(this) -> getString(R.string.notif_text_paused)
            else -> getString(R.string.notif_text_active, currentPercent, maxPercent)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_brightness_lock)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentIntent)
            .build()
    }

    private fun updateNotification() {
        try {
            val manager = getSystemService(NotificationManager::class.java)
            manager.notify(NOTIFICATION_ID, buildNotification())
        } catch (_: Exception) {
        }
    }
}
