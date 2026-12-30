package com.promyday.app

import android.app.Activity
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/* The loud alarm: rings and shakes until it is closed, at most 5 minutes */
class RingService : Service() {
    private var mp: MediaPlayer? = null; private var wl: PowerManager.WakeLock? = null
    private val main = Handler(Looper.getMainLooper())
    override fun onBind(i: Intent?) = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        when (i?.action) {
            "stop" -> { done(); return START_NOT_STICKY }
            "done" -> { Plan.tick(this, keys); done(); Clock.next(this); MainActivity.inst?.back(); return START_NOT_STICKY }
            "snooze" -> { Clock.snooze(this, title, 5 * 60_000L, keys, song, pic); done(); return START_NOT_STICKY }
        }
        title = i?.getStringExtra("t") ?: "ProMyDay"; keys = i?.getStringExtra("k") ?: ""; song = i?.getStringExtra("s") ?: ""; pic = i?.getStringExtra("b") ?: ""; at = i?.getLongExtra("at", 0L)?.takeIf { it > 0 } ?: System.currentTimeMillis()
        val full = PendingIntent.getActivity(this, 4, Intent(this, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun act(a: String, c: Int) = PendingIntent.getService(this, c, Intent(this, RingService::class.java).setAction(a), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "ring").setSmallIcon(R.drawable.ic_note).setColor(0xFFC92A2A.toInt()).setContentTitle(title).setContentText(Clock.hhmm(at)).setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC).setOngoing(true).setFullScreenIntent(full, true).setContentIntent(full)
            .addAction(Notification.Action.Builder(null, Clock.say(this, "Tunda 5 minit", "Snooze 5 min"), act("snooze", 21)).build())
            .addAction(Notification.Action.Builder(null, Clock.say(this, "Tutup", "Close"), act("stop", 22)).build()).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(1, n)
        on = true; Log.i("pmday", "ringing $title")
        if (wl == null) wl = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pmday:ring").apply { setReferenceCounted(false); acquire(6 * 60_000L) }
        if (mp == null) sound()
        /* rings for 5 minutes, or until a long song has played once (at most 60 minutes) */
        val lim = (try { mp?.duration ?: 0 } catch (e: Exception) { 0 }).toLong().coerceIn(5 * 60_000L, 60 * 60_000L); wl?.acquire(lim + 60_000L); Log.i("pmday", "ring for ${lim / 1000}")
        main.removeCallbacksAndMessages(null)
        main.postDelayed({ Clock.note(this, (at / 1000).toInt(), title, Clock.say(this, "Terlepas pada ", "Missed at ") + Clock.hhmm(at), keys); done() }, lim)
        return START_NOT_STICKY
    }
    private fun sound() {
        val aa = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        Song.pick(this, song)?.let { f -> try { mp = MediaPlayer().apply { setAudioAttributes(aa); setDataSource(f.path); isLooping = true; prepare(); start() }; Log.i("pmday", "song ${f.name}") } catch (e: Exception) { Log.e("pmday", "song", e); mp?.release(); mp = null } }
        if (mp == null) for (t in listOf(RingtoneManager.TYPE_ALARM, RingtoneManager.TYPE_RINGTONE, RingtoneManager.TYPE_NOTIFICATION)) { val u = RingtoneManager.getActualDefaultRingtoneUri(this, t) ?: RingtoneManager.getDefaultUri(t) ?: continue
            try { mp = MediaPlayer().apply { setAudioAttributes(aa); setDataSource(this@RingService, u); isLooping = true; prepare(); start() }; break } catch (e: Exception) { mp?.release(); mp = null } }
        @Suppress("DEPRECATION") (getSystemService(Context.VIBRATOR_SERVICE) as Vibrator).vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 500), 0), aa)
    }
    private fun done() { on = false; main.removeCallbacksAndMessages(null); try { mp?.stop() } catch (e: Exception) {}; mp?.release(); mp = null
        @Suppress("DEPRECATION") (getSystemService(Context.VIBRATOR_SERVICE) as Vibrator).cancel()
        wl?.let { if (it.isHeld) it.release() }; wl = null; AlarmActivity.inst?.finish(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); Log.i("pmday", "ring closed") }
    override fun onDestroy() { if (on) done(); super.onDestroy() }
    companion object { @Volatile var on = false; var title = ""; var keys = ""; var song = ""; var pic = ""; var at = 0L }
}

/* the picture behind the alarm: chosen by index.html (alB); without one, by the prayer in the title or the time of day. Made by tools/alarm.py */
object Scene {
    private val all = mapOf("asar" to R.drawable.al_asar, "beli" to R.drawable.al_beli, "duit" to R.drawable.al_duit, "gelap" to R.drawable.al_gelap, "hadiah" to R.drawable.al_hadiah, "hati" to R.drawable.al_hati, "isyak" to R.drawable.al_isyak, "jalan" to R.drawable.al_jalan, "kereta" to R.drawable.al_kereta, "kerja" to R.drawable.al_kerja, "maghrib" to R.drawable.al_maghrib, "makan" to R.drawable.al_makan, "malam" to R.drawable.al_malam, "motor" to R.drawable.al_motor, "pagi" to R.drawable.al_pagi, "quran" to R.drawable.al_quran, "rumah" to R.drawable.al_rumah, "sekolah" to R.drawable.al_sekolah, "siang" to R.drawable.al_siang, "sihat" to R.drawable.al_sihat, "subuh" to R.drawable.al_subuh, "sukan" to R.drawable.al_sukan, "zohor" to R.drawable.al_zohor)
    fun key(k: String, title: String, at: Long): String { if (k in all) return k
        for (p in listOf("subuh", "zohor", "asar", "maghrib", "isyak")) if (title.contains("Waktu $p", true) || title.equals("$p time", true)) return p
        val h = java.util.Calendar.getInstance().apply { timeInMillis = at }.get(java.util.Calendar.HOUR_OF_DAY); return if (h in 5..8) "pagi" else if (h in 9..18) "siang" else "gelap" }
    fun res(k: String) = all[k]!!
}

/* shown over the lock screen */
class AlarmActivity : Activity() {
    private lateinit var a: TextView; private lateinit var b: TextView; private lateinit var ok: Button; private lateinit var bg: ImageView; private var shown = ""
    override fun onCreate(s: Bundle?) { super.onCreate(s); inst = this
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val dp = resources.displayMetrics.density; fun px(v: Int) = (v * dp).toInt()
        fun text(z: Float) = TextView(this).apply { setTextColor(Color.WHITE); textSize = z; gravity = Gravity.CENTER; typeface = android.graphics.Typeface.create("sans-serif-medium", 0); setShadowLayer(10 * dp, 0f, 1 * dp, 0x80000000.toInt()) }
        fun btn(t: String, c: Int, fg: Int, act: String) = Button(this).apply { text = t; textSize = 19f; isAllCaps = false; maxLines = 1; setTextColor(fg); stateListAnimator = null; setPadding(px(8), 0, px(8), 0); background = GradientDrawable().apply { setColor(c); cornerRadius = 24 * dp }
            setOnClickListener { startService(Intent(this@AlarmActivity, RingService::class.java).setAction(act)); finish() } }
        a = text(92f); b = text(26f).apply { maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END }
        /* the picture fills the whole screen, also behind the bars at the top and bottom */
        window.statusBarColor = Color.TRANSPARENT; window.navigationBarColor = Color.TRANSPARENT; if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        @Suppress("DEPRECATION") window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        bg = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        ok = btn(Clock.say(this, "Dah siap", "Done"), 0xFFFFD34D.toInt(), 0xFF16181D.toInt(), "done")
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
            addView(View(context), LinearLayout.LayoutParams(-1, 0, 1f)); addView(a); addView(b, LinearLayout.LayoutParams(-1, -2)); addView(View(context), LinearLayout.LayoutParams(-1, 0, 7f))
            addView(ok, LinearLayout.LayoutParams(-1, px(62)).apply { bottomMargin = px(12) })
            addView(LinearLayout(context).apply { addView(btn(Clock.say(context, "Tunda 5 minit", "Snooze 5 min"), 0xB3101218.toInt(), Color.WHITE, "snooze"), LinearLayout.LayoutParams(0, px(62), 1f).apply { marginEnd = px(12) })
                addView(btn(Clock.say(context, "Tutup", "Close"), Color.WHITE, 0xFF16181D.toInt(), "stop"), LinearLayout.LayoutParams(0, px(62), 1f)) }) }
        @Suppress("DEPRECATION") box.setOnApplyWindowInsetsListener { v, i -> v.setPadding(px(22), i.systemWindowInsetTop + px(12), px(22), i.systemWindowInsetBottom + px(20)); i }
        setContentView(FrameLayout(this).apply { setBackgroundColor(0xFF10131C.toInt()); addView(bg, -1, -1); addView(box, -1, -1) })
        show() }
    private fun show() { if (!RingService.on) { finish(); return }; a.text = Clock.hhmm(RingService.at); b.text = RingService.title; ok.visibility = if (RingService.keys.isEmpty()) View.GONE else View.VISIBLE
        val k = Scene.key(RingService.pic, RingService.title, RingService.at); if (k != shown) { shown = k; Log.i("pmday", "alarm picture $k"); try { bg.setImageResource(Scene.res(k)) } catch (e: Throwable) { bg.setImageDrawable(null) } } }
    override fun onNewIntent(i: Intent?) { super.onNewIntent(i); show() }
    @Deprecated("") override fun onBackPressed() {}
    override fun onDestroy() { if (inst == this) inst = null; super.onDestroy() }
    companion object { var inst: AlarmActivity? = null }
}
