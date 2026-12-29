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
import android.view.WindowManager
import android.widget.Button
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
            "snooze" -> { Clock.snooze(this, title, 5 * 60_000L, keys, song); done(); return START_NOT_STICKY }
        }
        title = i?.getStringExtra("t") ?: "ProMyDay"; keys = i?.getStringExtra("k") ?: ""; song = i?.getStringExtra("s") ?: ""; at = i?.getLongExtra("at", 0L)?.takeIf { it > 0 } ?: System.currentTimeMillis()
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
    companion object { @Volatile var on = false; var title = ""; var keys = ""; var song = ""; var at = 0L }
}

/* shown over the lock screen */
class AlarmActivity : Activity() {
    private lateinit var a: TextView; private lateinit var b: TextView; private lateinit var ok: Button
    override fun onCreate(s: Bundle?) { super.onCreate(s); inst = this
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val dp = resources.displayMetrics.density; fun px(v: Int) = (v * dp).toInt()
        fun text(z: Float) = TextView(this).apply { setTextColor(Color.WHITE); textSize = z; gravity = Gravity.CENTER; typeface = android.graphics.Typeface.create("sans-serif-medium", 0) }
        fun btn(t: String, bg: Int, fg: Int, act: String) = Button(this).apply { text = t; textSize = 20f; isAllCaps = false; setTextColor(fg); background = GradientDrawable().apply { setColor(bg); cornerRadius = 24 * dp }
            setOnClickListener { startService(Intent(this@AlarmActivity, RingService::class.java).setAction(act)); finish() } }
        a = text(92f); b = text(26f)
        val red = 0xFFC92A2A.toInt(); window.statusBarColor = red; window.navigationBarColor = red
        setContentView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setBackgroundColor(red); setPadding(px(24), px(24), px(24), px(24))
            addView(a); addView(b, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(56) })
            addView(btn(Clock.say(this@AlarmActivity, "Tutup", "Close"), Color.WHITE, 0xFF8F1616.toInt(), "stop"), LinearLayout.LayoutParams(-1, px(68)).apply { bottomMargin = px(14) })
            addView(btn(Clock.say(this@AlarmActivity, "Tunda 5 minit", "Snooze 5 minutes"), 0xFF8F1616.toInt(), Color.WHITE, "snooze"), LinearLayout.LayoutParams(-1, px(68)))
            ok = btn(Clock.say(this@AlarmActivity, "Dah siap", "Done"), 0xFFFFD34D.toInt(), 0xFF16181D.toInt(), "done"); addView(ok, LinearLayout.LayoutParams(-1, px(68)).apply { topMargin = px(14) }) })
        show() }
    private fun show() { if (!RingService.on) { finish(); return }; a.text = Clock.hhmm(RingService.at); b.text = RingService.title; ok.visibility = if (RingService.keys.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE }
    override fun onNewIntent(i: Intent?) { super.onNewIntent(i); show() }
    @Deprecated("") override fun onBackPressed() {}
    override fun onDestroy() { if (inst == this) inst = null; super.onDestroy() }
    companion object { var inst: AlarmActivity? = null }
}
