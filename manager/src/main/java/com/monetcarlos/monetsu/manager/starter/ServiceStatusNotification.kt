package com.monetcarlos.monetsu.manager.starter

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import com.monetcarlos.monetsu.MonetSU
import com.monetcarlos.monetsu.manager.AppLanguage
import com.monetcarlos.monetsu.manager.MainActivity
import com.monetcarlos.monetsu.manager.MonetSUSettings
import com.monetcarlos.monetsu.manager.R

class ServiceStatusNotification : Service() {
    private val connected = MonetSU.OnBinderReceivedListener { update() }
    private val disconnected = MonetSU.OnBinderDeadListener { update() }

    override fun onCreate() {
        super.onCreate()
        MonetSU.addBinderReceivedListener(connected)
        MonetSU.addBinderDeadListener(disconnected)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        update()
        return START_STICKY
    }

    private fun update() {
        val manager = getSystemService(NotificationManager::class.java)
        if (!enabled() || !manager.areNotificationsEnabled()) {
            stopSelf()
            return
        }
        val context = AppLanguage.localizedContext(this)
        val channel = NotificationChannel(CHANNEL, context.getString(R.string.ms_service_status_notification),
            NotificationManager.IMPORTANCE_LOW)
        channel.setShowBadge(false)
        manager.createNotificationChannel(channel)
        if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) {
            stopSelf()
            return
        }
        val running = MonetSU.pingBinder()
        val control = PendingIntent.getActivity(this, 2,
            Intent(this, MainActivity::class.java).setAction(ACTION_OPEN_CONTROLS)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val home = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_system_icon)
            .setContentTitle(context.getString(if (running) R.string.ms_status_running_title else R.string.ms_status_stopped_title))
            .setContentText(context.getString(R.string.ms_status_notification_text))
            .setContentIntent(home)
            .addAction(Notification.Action.Builder(null,
                context.getString(if (running) R.string.ms_start_methods else R.string.ms_start_service), control).build())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .build()
        startForeground(ID, notification)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        MonetSU.removeBinderReceivedListener(connected)
        MonetSU.removeBinderDeadListener(disconnected)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        const val KEY = "ongoing_service_status"
        const val DEFAULT_ENABLED = true
        const val ACTION_OPEN_CONTROLS = "com.monetcarlos.monetsu.action.SHOW_STARTUP_OPTIONS"
        private const val CHANNEL = "monetsu_service_status"
        private const val ID = 0x4d5359
        fun enabled(): Boolean = MonetSUSettings.getPreferences().getBoolean(KEY, DEFAULT_ENABLED)

        fun syncFromForeground(context: Context) {
            val intent = Intent(context, ServiceStatusNotification::class.java)
            if (!enabled() || !context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) {
                context.stopService(intent)
                return
            }
            runCatching { context.startForegroundService(intent) }
        }
    }
}
