package dz.archive.inventory

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log

class ArchiveServerService : Service() {

    private var server: ArchiveHttpServer? = null

    companion object {
        private const val TAG = "ArchiveServerService"
        private const val NOTIFICATION_ID = 41
        private const val CHANNEL_ID = "archive_server"
    }

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIFICATION_ID, makeNotification())
        try {
            if (server == null) {
                val store = ArchiveStore(applicationContext)
                // ArchiveHttpServer already binds to 0.0.0.0:8080 in its constructor.
                // 10_000 here is NanoHTTPD's socket read timeout, NOT the port number.
                server = ArchiveHttpServer(applicationContext, store).also {
                    it.start(10_000, false)
                }
                Log.i(TAG, "Local archive server started on port 8080")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Could not start local archive server", e)
            stopSelf()
        }
    }

    private fun makeNotification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "خادم جرد الأرشيف",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setContentTitle("جرد الأرشيف")
            .setContentText("خادم المزامنة المحلي يعمل على المنفذ 8080")
            .setSmallIcon(android.R.drawable.ic_menu_save)
            .setOngoing(true)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        try {
            server?.stop()
        } catch (e: Exception) {
            Log.e(TAG, "Error while stopping server", e)
        }
        server = null
        super.onDestroy()
    }
}
