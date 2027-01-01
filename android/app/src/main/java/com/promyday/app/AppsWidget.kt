package com.promyday.app

import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import org.json.JSONObject

/* "App Anda" on the phone's own home screen: every app in its group, one tap opens it. The groups come from the page (Box.save) */
class AppsWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = Box.show(c)
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: Bundle) = Box.show(c)
}

object Box {
    private fun p(c: Context) = c.getSharedPreferences("apps", Context.MODE_PRIVATE)
    private fun me(c: Context) = ComponentName(c, AppsWidget::class.java)
    fun on(c: Context) = try { AppWidgetManager.getInstance(c).getAppWidgetIds(me(c)).isNotEmpty() } catch (e: Exception) { false }
    fun save(c: Context, j: String) { if (p(c).getString("s", "") == j) return; p(c).edit().putString("s", j).commit(); show(c) }
    fun saved(c: Context) = try { JSONObject(p(c).getString("s", "") ?: "") } catch (e: Exception) { JSONObject() }
    /* apps opened from here, so the page knows which ones are used most */
    @Synchronized fun used(c: Context, pkg: String) { val u = try { JSONObject(p(c).getString("u", "{}") ?: "{}") } catch (e: Exception) { JSONObject() }; p(c).edit().putString("u", u.put(pkg, u.optInt(pkg) + 1).toString()).commit() }
    @Synchronized fun take(c: Context): String { val u = p(c).getString("u", "{}") ?: "{}"; if (u != "{}") p(c).edit().putString("u", "{}").commit(); return u }
    class Group(val name: String, val apps: List<Pair<String, String>>, val top: Boolean)      // (package, name); top: the most used
    fun groups(c: Context): List<Group> { val pm = c.packageManager; val all = LinkedHashMap<String, String>()
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.packageName to it.loadLabel(pm).toString() }.sortedBy { it.second.lowercase() }.forEach { if (it.first != c.packageName) all.putIfAbsent(it.first, it.second) }
        val s = saved(c); val out = ArrayList<Group>(); val seen = HashSet<String>(); s.optJSONArray("h")?.let { h -> for (k in 0 until h.length()) seen.add(h.getString(k)) }
        fun put(name: String, l: List<String>, top: Boolean = false) { val q = l.filter { it in all }; if (q.isNotEmpty()) out.add(Group(name, q.map { it to all.getValue(it) }, top)) }
        s.optJSONArray("s")?.let { g -> for (k in 0 until g.length()) { val x = g.getJSONArray(k); val l = x.getJSONArray(1).let { a -> List(a.length()) { a.getString(it) } }; put(x.getString(0), l, k == 0 && s.optInt("m") == 1); seen.addAll(l) } }
        put(if (out.isEmpty()) Clock.say(c, "Semua app", "All apps") else Clock.say(c, "App baru", "New apps"), all.keys.filter { it !in seen }); return out }
    fun show(c: Context) { try { val m = AppWidgetManager.getInstance(c); val ids = m.getAppWidgetIds(me(c)); if (ids.isEmpty()) return
        for (id in ids) { val v = RemoteViews(c.packageName, R.layout.apps); v.setTextViewText(R.id.at, Clock.say(c, "App Anda", "Your Apps")); v.setOnClickPendingIntent(R.id.at, Clock.open(c)); v.setTextViewText(R.id.ae, Clock.say(c, "Menyusun app...", "Sorting apps..."))
            @Suppress("DEPRECATION") v.setRemoteAdapter(R.id.al, Intent(c, BoxService::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).let { it.setData(Uri.parse(it.toUri(Intent.URI_INTENT_SCHEME))) }); v.setEmptyView(R.id.al, R.id.ae)
            v.setPendingIntentTemplate(R.id.al, PendingIntent.getActivity(c, 21, Intent(c, OpenApp::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0))
            m.updateAppWidget(id, v) }
        @Suppress("DEPRECATION") m.notifyAppWidgetViewDataChanged(ids, R.id.al) } catch (e: Exception) { Log.e("pmday", "apps widget", e) } }
}

class BoxService : RemoteViewsService() { override fun onGetViewFactory(i: Intent): RemoteViewsFactory = Rows(applicationContext)
    private class Rows(val c: Context) : RemoteViewsFactory {
        private val cells = listOf(Triple(R.id.c0, R.id.i0, R.id.n0), Triple(R.id.c1, R.id.i1, R.id.n1), Triple(R.id.c2, R.id.i2, R.id.n2), Triple(R.id.c3, R.id.i3, R.id.n3))
        @Volatile private var rows = listOf<Pair<String, List<Pair<String, String>>>>()   // a heading, or up to four (package, name)
        override fun onCreate() {}
        override fun onDataSetChanged() { val t = android.os.Binder.clearCallingIdentity(); try { rows = Box.groups(c).flatMap { g -> listOf(g.name to emptyList<Pair<String, String>>()) + g.apps.chunked(4).map { "" to it } }
        } catch (e: Exception) { Log.e("pmday", "apps rows", e) } finally { android.os.Binder.restoreCallingIdentity(t) } }
        override fun onDestroy() {}
        override fun getCount() = rows.size
        override fun getViewAt(n: Int): RemoteViews { val (h, l) = rows.getOrNull(n) ?: ("" to emptyList()); if (l.isEmpty()) return RemoteViews(c.packageName, R.layout.apps_h).apply { setTextViewText(R.id.ah, h) }
            val v = RemoteViews(c.packageName, R.layout.apps_r)
            cells.forEachIndexed { k, (box, img, txt) -> val a = l.getOrNull(k); v.setViewVisibility(box, if (a == null) View.INVISIBLE else View.VISIBLE); if (a != null) { v.setTextViewText(txt, a.second); v.setContentDescription(box, a.second); icon(a.first)?.let { v.setImageViewBitmap(img, it) }; v.setOnClickFillInIntent(box, Intent().putExtra("p", a.first)) } }
            return v }
        private fun icon(p: String): Bitmap? = try { val d = c.packageManager.getApplicationIcon(p); val b = Bitmap.createBitmap(112, 112, Bitmap.Config.ARGB_8888); d.setBounds(0, 0, 112, 112); d.draw(Canvas(b)); b } catch (e: Exception) { null }
        override fun getLoadingView() = RemoteViews(c.packageName, R.layout.apps_h)
        override fun getViewTypeCount() = 2
        override fun getItemId(n: Int) = (rows.getOrNull(n)?.let { it.first + it.second.joinToString { a -> a.first } } ?: "").hashCode().toLong()
        override fun hasStableIds() = true
    }
}

/* no picture of its own: opens the tapped app and is gone */
class OpenApp : Activity() { override fun onCreate(s: Bundle?) { super.onCreate(s); val p = intent.getStringExtra("p") ?: ""
    try { startActivity(packageManager.getLaunchIntentForPackage(p)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Box.used(this, p); Log.i("pmday", "box open $p") } catch (e: Exception) { Box.show(this) }
    finish() } }
