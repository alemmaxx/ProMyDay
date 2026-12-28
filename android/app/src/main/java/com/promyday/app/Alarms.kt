package com.promyday.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/* The list of coming alarms (one year ahead), written by the screens in index.html: {lg, n:[[title, level]], t:[time, n-index, ...]} */
object Plan {
    class One(val at: Long, val title: String, val level: Int)
    private var cache: List<One>? = null
    private fun file(c: Context) = File(c.filesDir, "plan.json")
    fun p(c: Context) = c.getSharedPreferences("pm", Context.MODE_PRIVATE)!!
    fun en(c: Context) = p(c).getBoolean("en", false)

    @Synchronized fun save(c: Context, json: String) {
        val l = read(json)
        val tmp = File(c.filesDir, "plan.tmp"); tmp.writeText(json); if (!tmp.renameTo(file(c))) { file(c).delete(); tmp.renameTo(file(c)) }
        p(c).edit().putBoolean("en", JSONObject(json).optString("lg") == "en").apply()
        cache = l
    }
    private fun read(json: String): List<One> { val o = JSONObject(json); val n = o.getJSONArray("n"); val t = o.getJSONArray("t")
        return List(t.length() / 2) { i -> val x = n.getJSONArray(t.getInt(i * 2 + 1)); One(t.getLong(i * 2), x.getString(0), x.getInt(1)) }.sortedBy { it.at } }
    @Synchronized fun all(c: Context): List<One> = cache ?: (try { read(file(c).readText()) } catch (e: Exception) { emptyList() }).also { cache = it }
}

object Clock {
    const val RING = "ring"; const val NOTE = "note"; const val WARN = "warn"
    fun say(c: Context, bm: String, en: String) = if (Plan.en(c)) en else bm
    fun hhmm(at: Long) = SimpleDateFormat("h:mm", Locale.US).format(Date(at))
    private fun am(c: Context) = c.getSystemService(AlarmManager::class.java)!!
    private fun pi(c: Context, code: Int, act: String) = PendingIntent.getBroadcast(c, code, Intent(c, Fire::class.java).setAction(act), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun open(c: Context) = PendingIntent.getActivity(c, 9, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun exact(c: Context) = Build.VERSION.SDK_INT < 31 || am(c).canScheduleExactAlarms()

    private fun set(c: Context, at: Long, p: PendingIntent, loud: Boolean) { try {
        if (!exact(c)) am(c).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
        else if (loud) am(c).setAlarmClock(AlarmManager.AlarmClockInfo(at, open(c)), p)
        else am(c).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
    } catch (e: SecurityException) { am(c).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p) } }

    /* Only the next alarm of each kind is handed to Android; when it goes off, the one after it is set. */
    fun next(c: Context) {
        val now = System.currentTimeMillis(); val l = Plan.all(c); val sp = Plan.p(c)
        for (lv in 1..2) { val p = pi(c, lv, if (lv == 2) RING else NOTE); val from = maxOf(sp.getLong("last$lv", 0), now - 60_000)
            val n = l.firstOrNull { it.level == lv && it.at > from }
            if (n == null) am(c).cancel(p) else set(c, n.at, p, lv == 2); Log.i("pmday", "next$lv ${n?.at} ${n?.title}") }
        val end = l.lastOrNull()?.at ?: 0; val w = pi(c, 5, WARN)
        if (end - 14 * 86_400_000L > now) set(c, end - 14 * 86_400_000L, w, false) else am(c).cancel(w)
        val sn = sp.getLong("snooze", 0); if (sn > now) snoozeAt(c, sn)
    }
    fun snoozeAt(c: Context, at: Long) { Plan.p(c).edit().putLong("snooze", at).apply(); set(c, at, pi(c, 3, "snooze"), true) }
    fun snooze(c: Context, title: String, ms: Long) { Plan.p(c).edit().putString("snoozeT", title).apply(); snoozeAt(c, System.currentTimeMillis() + ms) }

    fun channels(c: Context) { val m = c.getSystemService(NotificationManager::class.java)
        m.createNotificationChannel(NotificationChannel("ring", say(c, "Alarm", "Alarms"), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false); setBypassDnd(true); lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
        m.createNotificationChannel(NotificationChannel("note", say(c, "Peringatan", "Reminders"), NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT).build()); enableVibration(true) }) }
    fun note(c: Context, id: Int, title: String, text: String) { channels(c)
        try { c.getSystemService(NotificationManager::class.java).notify(id, Notification.Builder(c, "note").setSmallIcon(R.drawable.ic_note).setColor(0xFF1769C4.toInt()).setContentTitle(title.substringBefore('\n')).setContentText(title.substringAfter('\n', text))
            .setStyle(Notification.BigTextStyle().bigText(title.substringAfter('\n', text))).setContentIntent(open(c)).setAutoCancel(true).setShowWhen(true).build()) } catch (e: SecurityException) {} }
    fun ring(c: Context, title: String, at: Long) { channels(c)
        val i = Intent(c, RingService::class.java).putExtra("t", title).putExtra("at", at)
        try { c.startForegroundService(i) } catch (e: Exception) { Log.e("pmday", "ring", e); note(c, (at / 1000).toInt(), title, hhmm(at)) } }
}

class Fire : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val now = System.currentTimeMillis(); val sp = Plan.p(c); Log.i("pmday", "fire ${i.action}")
        when (i.action) {
            Clock.WARN -> Clock.note(c, 7, "ProMyDay", Clock.say(c, "Buka app sekali untuk sambung alarm", "Open the app once to continue your alarms"))
            "snooze" -> { sp.edit().remove("snooze").apply(); Clock.ring(c, sp.getString("snoozeT", "ProMyDay")!!, now) }
            else -> { val lv = if (i.action == Clock.RING) 2 else 1; val from = sp.getLong("last$lv", now - 60_000)
                val due = Plan.all(c).filter { it.level == lv && it.at > from && it.at <= now + 1500 }
                sp.edit().putLong("last$lv", maxOf(now, due.maxOfOrNull { it.at } ?: 0)).commit()
                val fresh = due.filter { now - it.at < 15 * 60_000 }
                if (fresh.isNotEmpty()) { if (lv == 2) Clock.ring(c, fresh.joinToString(", ") { it.title }, fresh.last().at) else fresh.takeLast(6).forEach { Clock.note(c, (it.at / 1000).toInt() + it.title.hashCode(), it.title, Clock.hhmm(it.at)) } }
                Clock.next(c) }
        }
    }
}

/* restart, app update, changed clock: set the next alarm again, and tell which loud alarms were missed */
class Boot : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val now = System.currentTimeMillis(); val sp = Plan.p(c); Log.i("pmday", "boot ${i.action}")
        if (i.action == Intent.ACTION_BOOT_COMPLETED) { val from = sp.getLong("last2", now)
            Plan.all(c).filter { it.level == 2 && it.at > from && it.at <= now && now - it.at < 12 * 3_600_000 }.takeLast(3).forEach { Clock.note(c, (it.at / 1000).toInt(), it.title, Clock.say(c, "Terlepas pada ", "Missed at ") + Clock.hhmm(it.at)) }
            sp.edit().putLong("last2", now).putLong("last1", now).commit() }
        if (i.action == Intent.ACTION_TIME_CHANGED) sp.edit().putLong("last2", now).putLong("last1", now).commit()
        Clock.next(c)
    }
}
