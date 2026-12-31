package com.promyday.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log

/* Keeps the app working while an album goes from phone to phone, also when another app is in front. The work itself is in WifiShare */
class ShareService : Service() {
    override fun onBind(i: Intent?) = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        try { getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("share", Clock.say(this, "Kongsi album", "Album sharing"), NotificationManager.IMPORTANCE_LOW))
            val n = Notification.Builder(this, "share").setSmallIcon(R.drawable.ic_note).setColor(0xFF1769C4.toInt()).setContentTitle(if (tv) Clock.say(this, "Gambar sedang main di TV", "Photos are playing on the TV") else Clock.say(this, "Album sedang dikongsi", "Sharing an album")).setOngoing(true)
                .setContentIntent(PendingIntent.getActivity(this, 8, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build()
            if (Build.VERSION.SDK_INT >= 29) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE) else startForeground(7, n)
        } catch (e: Exception) { Log.i("pmday", "share service ${e.javaClass.simpleName}"); stopSelf() }
        if (!on) stopSelf()
        return START_NOT_STICKY }
    override fun onTaskRemoved(i: Intent?) = stopSelf()
    companion object { @Volatile private var on = false; @Volatile var tv = false
        /* started without the "foreground" promise: it is only ever started while the app is in front */
        fun set(c: Context, v: Boolean) { on = v; try { val i = Intent(c, ShareService::class.java); if (v) c.startService(i) else c.stopService(i) } catch (e: Exception) { Log.i("pmday", "share start ${e.javaClass.simpleName}") } } }
}
