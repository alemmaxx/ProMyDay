package com.promyday.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import java.util.Calendar

/* Home screen: Hijri date, next prayer with a countdown, and today's tasks that can be ticked right there */
class Widget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = show(c)

    companion object {
        private fun day(at: Long) = Calendar.getInstance().apply { timeInMillis = at; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        fun show(c: Context) { try { val m = AppWidgetManager.getInstance(c); val me = ComponentName(c, Widget::class.java); if (m.getAppWidgetIds(me).isEmpty()) return
            val (v, again) = make(c); m.updateAppWidget(me, v)
            val pi = PendingIntent.getBroadcast(c, 11, Intent(c, Fire::class.java).setAction("widget"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, again, pi) } catch (e: Exception) { android.util.Log.e("pmday", "widget", e) } }

        /* the picture, and when it has to be drawn again (next prayer or midnight) */
        fun make(c: Context): Pair<RemoteViews, Long> { val v = RemoteViews(c.packageName, R.layout.widget); val now = System.currentTimeMillis(); val w = Plan.widget(c); val t0 = day(now)
            v.setOnClickPendingIntent(R.id.w, Clock.open(c)); var again = (t0.clone() as Calendar).apply { add(Calendar.DATE, 1) }.timeInMillis + 2000
            val i = w?.let { val (y, mo, d) = it.getString("s").split("-").map(String::toInt); val s = Calendar.getInstance().apply { clear(); set(y, mo - 1, d) }; Math.round((t0.timeInMillis - s.timeInMillis) / 86_400_000.0).toInt() } ?: -1
            val rows = listOf(Triple(R.id.r1, R.id.k1, R.id.t1), Triple(R.id.r2, R.id.k2, R.id.t2), Triple(R.id.r3, R.id.k3, R.id.t3)); rows.forEach { v.setViewVisibility(it.first, View.GONE) }
            if (w == null || i < 0 || i >= w.getJSONArray("d").length()) { v.setTextViewText(R.id.n, Clock.say(c, "Buka app sekali", "Open the app once")); v.setViewVisibility(R.id.c, View.GONE); return v to again }
            v.setTextViewText(R.id.d, w.getJSONArray("d").getString(i)); v.setTextViewText(R.id.h, w.getJSONArray("h").getString(i))
            val names = w.getJSONArray("n"); val ps = w.getJSONArray("p")
            fun times(k: Int): List<Long> { val x = if (k < ps.length()) ps.getString(k) else ""; return if (x.length != 20) emptyList() else List(5) { j -> (day(now).apply { add(Calendar.DATE, k - i); set(Calendar.HOUR_OF_DAY, x.substring(j * 4, j * 4 + 2).toInt()); set(Calendar.MINUTE, x.substring(j * 4 + 2, j * 4 + 4).toInt()) }).timeInMillis } }
            val td = times(i); val nx = (td.withIndex() + times(i + 1).withIndex()).firstOrNull { it.value > now }
            v.setInt(R.id.w, "setBackgroundResource", if (td.isNotEmpty() && (now < td[0] || now >= td[3])) R.drawable.w_night else R.drawable.w_day)
            if (nx == null) { v.setTextViewText(R.id.p, ""); v.setTextViewText(R.id.m, ""); v.setViewVisibility(R.id.c, View.GONE) }
            else { v.setTextViewText(R.id.p, names.getString(nx.index)); v.setTextViewText(R.id.m, Clock.hhmm(nx.value)); v.setViewVisibility(R.id.c, View.VISIBLE)
                v.setChronometerCountDown(R.id.c, true); v.setChronometer(R.id.c, SystemClock.elapsedRealtime() + nx.value - now, null, true); again = minOf(again, nx.value + 1500) }
            val k = w.getJSONArray("k").getJSONArray(i); val a = k.getJSONArray(1); val dn = Plan.done(c); val all = List(a.length()) { a.getJSONArray(it) }; val l = all.filter { "${it.getString(2)}|${it.getString(3)}" !in dn }; val n = k.getInt(0) - (all.size - l.size)
            v.setTextViewText(R.id.n, if (n <= 0) Clock.say(c, "Semua dah siap", "All done") else Clock.say(c, "$n urusan hari ini", if (n == 1) "1 task today" else "$n tasks today"))
            l.take(3).forEachIndexed { q, x -> val (r, b, t) = rows[q]; v.setViewVisibility(r, View.VISIBLE); val h = x.getString(0); val hh = if (h.length == 5) "${(h.take(2).toInt() + 11) % 12 + 1}${h.drop(2)}  " else ""
                v.setTextViewText(t, hh + x.getString(1)); v.setOnClickPendingIntent(b, Clock.doneIntent(c, "${x.getString(2)}|${x.getString(3)}", 0)) }
            return v to again }
    }
}
