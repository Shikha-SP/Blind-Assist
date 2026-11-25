package io.github.shikhasp.netra.feature.navigation

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.shikhasp.netra.MainActivity
import io.github.shikhasp.netra.R

/**
 * Keeps a walking route going with the phone locked in a pocket.
 *
 * Without it, Android stops location updates to an app soon after its screen
 * goes off, and the directions simply stop. A foreground service of type
 * "location", started while Netra is on screen, keeps them coming. The
 * service itself is only a shell: the route, the GPS and the speech all stay
 * in NetraController. It shows an ongoing notification with the current
 * instruction and an End route button, and holds a partial wake lock so a
 * turn is announced on time.
 */
class NavigationService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_END) {
            onEndRequested?.invoke()
            stopSelf()
            return START_NOT_STICKY
        }
        val notification = build(this, intent?.getStringExtra(EXTRA_TITLE).orEmpty(), intent?.getStringExtra(EXTRA_TEXT).orEmpty())
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            // Refused (no location permission, or the app was not on screen).
            // Navigation still works while the screen is on.
            Log.w(TAG, "Couldn't start as a foreground service", e)
            stopSelf()
            return START_NOT_STICKY
        }
        acquireWakeLock()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val power = getSystemService(PowerManager::class.java) ?: return
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Netra:navigation").apply {
            setReferenceCounted(false)
            // A safety net: a forgotten lock must not drain the battery overnight.
            acquire(MAX_ROUTE_MS)
        }
    }

    companion object {
        private const val TAG = "NavigationService"
        private const val CHANNEL_ID = "navigation"
        private const val NOTIFICATION_ID = 41
        private const val ACTION_END = "io.github.shikhasp.netra.END_ROUTE"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_TEXT = "text"
        private const val MAX_ROUTE_MS = 3 * 60 * 60 * 1000L

        /** Called on the main thread when End route is tapped in the notification. */
        @Volatile
        var onEndRequested: (() -> Unit)? = null

        fun start(context: Context, title: String, text: String) {
            ensureChannel(context)
            val intent = Intent(context, NavigationService::class.java)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_TEXT, text)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't start the navigation service", e)
            }
        }

        /** New instruction in the notification. Silent: Netra speaks it already. */
        fun update(context: Context, title: String, text: String) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            try {
                NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, build(context, title, text))
            } catch (e: SecurityException) {
                Log.w(TAG, "Couldn't update the notification", e)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, NavigationService::class.java))
        }

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(CHANNEL_ID, "Walking directions", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while Netra is guiding you, so directions continue with the screen off."
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }

        private fun build(context: Context, title: String, text: String): Notification {
            val open = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val end = PendingIntent.getService(
                context,
                1,
                Intent(context, NavigationService::class.java).setAction(ACTION_END),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_netra)
                .setContentTitle(title.ifBlank { "Netra is guiding you" })
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .addAction(0, "End route", end)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build()
        }
    }
}
