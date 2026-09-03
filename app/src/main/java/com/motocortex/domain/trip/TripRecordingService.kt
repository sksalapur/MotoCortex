package com.motocortex.domain.trip

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.motocortex.MainActivity
import com.motocortex.R

/**
 * Foreground service that keeps trip recording alive when the screen is off.
 *
 * Acquires a [PowerManager.PARTIAL_WAKE_LOCK] to prevent the CPU from sleeping,
 * and shows an ongoing notification so Android doesn't kill the process.
 *
 * Lifecycle:
 * - Started via [start] when a trip begins
 * - Stopped via [stop] when a trip ends
 *
 * The actual telemetry collection continues in [Elm327Service] (which runs in
 * its own coroutine scope). This service just ensures the process stays alive.
 */
class TripRecordingService : Service() {

    companion object {
        private const val TAG = "TripRecordingService"
        private const val CHANNEL_ID = "trip_recording"
        private const val NOTIFICATION_ID = 1001
        private const val WAKELOCK_TAG = "MotoCortex::TripRecording"

        fun start(context: Context) {
            val intent = Intent(context, TripRecordingService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, TripRecordingService::class.java))
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.i(TAG, "Trip recording service started")

        // Show ongoing notification
        val notification = buildNotification()
        startForeground(NOTIFICATION_ID, notification)

        // Acquire partial wake lock — keeps CPU running with screen off
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            WAKELOCK_TAG
        ).apply {
            acquire(4 * 60 * 60 * 1000L) // Max 4 hours, auto-release safety
        }

        return START_STICKY
    }

    override fun onDestroy() {
        Log.i(TAG, "Trip recording service stopped")
        wakeLock?.let {
            if (it.isHeld) it.release()
        }
        wakeLock = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Trip Recording",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows while a trip is being recorded"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        // Tap notification → return to app
        val tapIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Recording trip")
            .setContentText("Tap to return to MotoCortex")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }
}
