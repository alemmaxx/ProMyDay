package com.promyday.app

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Base64
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import android.app.Activity
import android.app.Dialog
import android.app.Presentation
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.hardware.display.DisplayManager
import android.provider.Settings
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/* A memory album as a slideshow on the TV, inside the home WiFi only, nothing goes to the internet.
   The phone keeps the time and the place in the album; the TV only shows. Two ways to a TV, both fed by the small web server here:
   1. Google Cast (Mi Stick, Android TV, Chromecast): found by itself, told picture by picture to show an address on this phone.
   2. Any TV with a browser: opens the address and types a four digit code. */
class TvShare(private val c: Context, private val js: (String) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val nsd = c.getSystemService(NsdManager::class.java)
    private val wm = c.applicationContext.getSystemService(WifiManager::class.java)
    private val rnd = SecureRandom()
    private val gen = AtomicInteger()
    @Volatile private var ids = emptyList<String>(); @Volatile private var at = 0; @Volatile private var play = true; @Volatile private var sec = 8; @Volatile private var base = 0   // base: picture numbers keep growing when the album changes, so a TV never shows an old one
    private var title = ""; private var sub = ""
    @Volatile private var code = ""; @Volatile private var tok = ""; private val wrong = AtomicInteger()
    private var srv: ServerSocket? = null
    private var lock: PowerManager.WakeLock? = null; private var wl: WifiManager.WifiLock? = null; private var ml: WifiManager.MulticastLock? = null
    @Volatile private var cast: Cast? = null
    @Volatile private var seen = 0L          // when a TV's browser last asked
    private var mp: MediaPlayer? = null

    /* what happened with the TV, for the "Semak sambungan" button: no address of a picture, no code */
    private val diary = java.util.ArrayDeque<String>(); private var t9 = 0L; @Volatile private var shown = -1
    private fun note(x: String) { Log.i("pmday", "tv: $x"); synchronized(diary) { val n = System.currentTimeMillis(); if (t9 == 0L) t9 = n; diary.add("%.1f %s".format(java.util.Locale.US, (n - t9) / 1000f, x)); while (diary.size > 60) diary.poll() } }
    fun log() = synchronized(diary) { "Android ${android.os.Build.VERSION.RELEASE} ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\n" + diary.joinToString("\n") }
    private fun say(k: String, v: String = "\"\"") = js("onTv('$k',$v)")
    private fun rs(n: Int, ab: String) = String(CharArray(n) { ab[rnd.nextInt(ab.length)] })
    private fun ip(): String? = try { NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && Regex("^(wlan|swlan|ap|wifi|softap|eth|wl).*").matches(it.name) }
        .flatMap { it.inetAddresses.toList() }.firstOrNull { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }?.hostAddress } catch (e: Exception) { null }

    /* ---- start and stop ---- */
    fun start(t: String) { stop(); val g = gen.get()
        val j = try { JSONObject(t) } catch (e: Exception) { return }
        ids = j.getJSONArray("p").let { a -> (0 until a.length()).map { a.getString(it) } }.filter { Regex("[A-Za-z0-9_]{1,40}").matches(it) }; if (ids.isEmpty()) return
        base = 0; shown = -1; at = j.optInt("i").coerceIn(0, ids.size - 1); sec = j.optInt("s", 8).coerceIn(3, 120); title = j.optString("n"); sub = j.optString("d"); play = true
        val me = ip()
        code = rs(4, "0123456789"); tok = rs(20, "abcdefghijkmnpqrstuvwxyz23456789"); wrong.set(0); seen = 0
        fill(); if (me == null) return say("err", "'off'")          // screen sharing still works: it makes its own link to the TV
        val s = (8090..8094).firstNotNullOfOrNull { try { ServerSocket(it) } catch (e: Exception) { null } } ?: return say("err", "'off'"); srv = s
        Thread { val pool = Executors.newFixedThreadPool(8); try { while (true) { val k = s.accept(); pool.execute { try { serve(k) } catch (e: Exception) { Log.i("pmday", "tv serve ${e.javaClass.simpleName}") } } } } catch (e: Exception) {}; pool.shutdown() }.start()
        try { lock = c.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "promyday:tv").apply { acquire(6 * 3600_000L) }
            @Suppress("DEPRECATION") run { wl = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "promyday:tv").apply { acquire() } } } catch (e: Exception) {}
        say("ready", JSONObject().put("a", "$me:${s.localPort}").put("c", code).toString()); find(g) }
    /* another album on the same TV: nothing is disconnected */
    fun album(t: String) { main.post { if (tok.isEmpty()) return@post; val j = try { JSONObject(t) } catch (e: Exception) { return@post }
        val n = j.optJSONArray("p")?.let { a -> (0 until a.length()).map { a.getString(it) } }?.filter { Regex("[A-Za-z0-9_]{1,40}").matches(it) }.orEmpty(); if (n.isEmpty()) return@post
        synchronized(pos) { base += ids.size; at = 0; ids = n; title = j.optString("n"); sub = j.optString("d") }; fill(); play = true; music(); show(); Log.i("pmday", "tv album ${n.size}") } }
    private val pos = Any()
    fun stop() { gen.incrementAndGet(); main.removeCallbacks(tick); unfind(); cast?.quit(); cast = null; noScreen(); music(); try { srv?.close() } catch (e: Exception) {}; srv = null; tok = ""; code = ""; ids = emptyList()
        try { lock?.release() } catch (e: Exception) {}; lock = null; try { wl?.release() } catch (e: Exception) {}; wl = null
        wait.values.forEach { it.offer(ByteArray(0)) }; synchronized(kept) { kept.clear() }; last = null; main.removeCallbacks(again); round.incrementAndGet(); io9.execute { box9.deleteRecursively() } }

    /* ---- the slideshow itself ---- */
    private val live get() = cast?.ready == true || scr != null || System.currentTimeMillis() - seen < 15_000
    private val tick: Runnable = Runnable { if (play && live && ids.size > 1) go(1) else { arm(); if (!live && cast == null) tell() } }   // a TV browser that was closed
    private fun arm() { main.removeCallbacks(tick); if (tok.isNotEmpty()) main.postDelayed(tick, sec * 1000L) }
    private fun go(d: Int) { val n = ids.size; if (n == 0) return; at = ((at + d) % n + n) % n; show() }
    private fun show() { arm(); cast?.show(); scr?.put(); tell(); val g = gen.get(); val nx = ids.getOrNull((at + 1) % ids.size) ?: return; Thread { if (g == gen.get()) pic(nx) }.start() }
    private fun tell() { say("at", JSONObject().put("i", at).put("p", play).put("s", sec).put("on", cast?.takeIf { it.ready }?.name ?: scr?.name ?: "").put("sc", scr != null).put("web", System.currentTimeMillis() - seen < 15_000).toString()) }
    fun cmd(k: String) { main.post { if (tok.isEmpty()) return@post
        when { k == "next" -> go(1); k == "prev" -> go(-1); Regex("g\\d{1,5}").matches(k) -> { at = k.drop(1).toInt().coerceIn(0, ids.size - 1); show() } k == "pause" -> { play = !play; arm(); tell(); music() }
            k == "song" -> { mp?.let { try { it.release() } catch (e: Exception) {} }; mp = null; la?.stop(); la = null; plain = false; music(); ver++ }
            k == "scr" -> screen(true); k == "scrx" -> noScreen(); k == "full" -> full()
            k == "find" -> find(gen.get()); k.startsWith("s") && k.drop(1).toIntOrNull() != null -> { sec = k.drop(1).toInt().coerceIn(3, 120); arm(); tell() } } } }
    @Volatile private var ver = 1
    /* with Cast the TV can only show pictures, so the song plays on the phone; a TV browser plays the song itself */
    private var la: Lagu? = null; private var plain = false      // plain: this song could not be decoded by Lagu
    private fun music() {
        if (scr != null && !plain && Song.has(c, "tv")) { mp?.release(); mp = null
            if (la == null) { la = Lagu(c, Song.file(c, "tv").path, { note(it) }, { la = null; plain = true; music() }); la?.start() }; la?.play(play); return }
        la?.stop(); la = null
        val on = (cast?.ready == true || scr != null) && Song.has(c, "tv")
        try { if (!on) { mp?.release(); mp = null } else { if (mp == null) mp = MediaPlayer().apply { setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()); setDataSource(Song.file(c, "tv").path); isLooping = true; prepare() }
            if (play) mp?.start() else if (mp?.isPlaying == true) mp?.pause() } } catch (e: Exception) { Log.i("pmday", "tv song ${e.javaClass.simpleName}"); mp = null } }

    /* ---- the TV as a second screen (Miracast, "screen sharing"): the phone's own casting makes the link, then the photos alone fill the TV and the phone keeps the controls ---- */
    var lit: (Boolean) -> Unit = {}          // the phone must stay awake: screen off ends this kind of link
    private val dm = c.getSystemService(DisplayManager::class.java); private var scr: Show? = null; private var want = false; private val art = Executors.newSingleThreadExecutor()
    private val ear = object : DisplayManager.DisplayListener { override fun onDisplayAdded(i: Int) { note("skrin $i ada"); main.postDelayed({ look() }, 500) }; override fun onDisplayChanged(i: Int) {}
        override fun onDisplayRemoved(i: Int) { val s = scr; if (s != null && s.id == i) { note("skrin $i hilang"); noScreen(); music(); say("err", "'gone'") } } }
    private fun second() = (dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).toList() + dm.displays).firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
    private fun screen(ask: Boolean) { if (!want) { want = true; dm.registerDisplayListener(ear, main) }; if (look() || !ask) return
        for (a in listOf(Settings.ACTION_CAST_SETTINGS, "android.settings.WIFI_DISPLAY_SETTINGS", Settings.ACTION_WIRELESS_SETTINGS)) try { c.startActivity(Intent(a)); note("buka $a"); return } catch (e: Exception) {} }
    /* called when a display appears and every time the user comes back to the app */
    fun look(): Boolean { if (!want || scr != null || tok.isEmpty() || !front) return scr != null; val d = second() ?: return false
        return try { begin(Show(Presentation(c, d), d.displayId, d.name.take(40))); true } catch (e: Exception) { note("skrin gagal ${e.javaClass.simpleName}"); false } }
    var front = true
    private fun full() { if (scr != null) return; (c as? Activity)?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        try { begin(Show(Dialog(c, android.R.style.Theme_Black_NoTitleBar_Fullscreen), -1, Clock.say(c, "Skrin telefon", "Phone screen"))) } catch (e: Exception) { noScreen() } }
    private fun begin(s: Show) { cast?.quit(); cast = null; main.removeCallbacks(again); unfind(); s.open(); scr = s; lit(true); note("skrin ${s.id} main"); show(); music() }
    private fun noScreen() { if (want) { want = false; dm.unregisterDisplayListener(ear) }; val s = scr ?: return; scr = null; lit(false); try { s.box.dismiss() } catch (e: Exception) {}; if (s.id < 0) (c as? Activity)?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    private inner class Show(val box: Dialog, val id: Int, val name: String) {
        private val a = ImageView(box.context); private val b = ImageView(box.context); private val t = TextView(box.context); private var top = a; private var told = ""
        fun open() { val f = FrameLayout(box.context).apply { setBackgroundColor(Color.BLACK) }; for (v in listOf(a, b)) { v.scaleType = ImageView.ScaleType.FIT_CENTER; f.addView(v, FrameLayout.LayoutParams(-1, -1)) }
            val p = box.context.resources.displayMetrics.heightPixels / 18; t.setTextColor(Color.WHITE); t.setTypeface(Typeface.DEFAULT_BOLD); t.setTextSize(TypedValue.COMPLEX_UNIT_PX, p * 1.1f); t.setPadding(p, p, p, p); t.setShadowLayer(p / 3f, 0f, 2f, Color.BLACK); f.addView(t, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START))
            box.setContentView(f); box.setCanceledOnTouchOutside(false); box.window?.apply { setBackgroundDrawable(ColorDrawable(Color.BLACK)); addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            if (id < 0) { @Suppress("DEPRECATION") f.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                f.setOnTouchListener { v, e -> if (e.action == MotionEvent.ACTION_UP) go(if (e.x < v.width / 3) -1 else 1); true }
                box.setOnCancelListener { if (scr === this) { noScreen(); music(); tell() } } } else box.setCancelable(false)
            box.show() }
        fun put() { val n = base + at; val k = ids.getOrNull(at) ?: return; art.execute { if (scr !== this || n != base + at) return@execute; val d = pic(k); if (d.isEmpty()) return@execute
            val m = box.context.resources.displayMetrics; val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(d, 0, d.size, o); var s = 1; while (o.outWidth / (s * 2) >= m.widthPixels || o.outHeight / (s * 2) >= m.heightPixels) s *= 2
            val q = try { BitmapFactory.decodeByteArray(d, 0, d.size, BitmapFactory.Options().apply { inSampleSize = s }) } catch (e: Throwable) { null } ?: return@execute
            main.post { if (scr !== this || n != base + at) return@post; val nw = if (top === a) b else a; val old = top; top = nw; nw.animate().cancel(); old.animate().cancel(); nw.setImageBitmap(q); nw.alpha = 0f; nw.bringToFront(); t.bringToFront(); nw.animate().alpha(1f).setDuration(600).withEndAction { if (top === nw) old.setImageDrawable(null) }.start()
                Log.i("pmday", "tv skrin gambar $n"); if (told != title) { told = title; t.text = title; t.animate().cancel(); t.alpha = 1f; t.animate().alpha(0f).setStartDelay(4000).setDuration(800).start() } } } }
    }

    /* pictures live in the page's own storage: ask for one, keep the last few */
    private val wait = ConcurrentHashMap<Int, ArrayBlockingQueue<ByteArray>>(); private val no = AtomicInteger(); private val kept = LinkedHashMap<String, ByteArray>()
    /* every picture of the album is copied to the app's own cache at the start: once the screen is off the page may be too slow to hand them over. Removed when the TV stops */
    private val box9 = java.io.File(c.cacheDir, "tv"); private val io9 = Executors.newSingleThreadExecutor(); private val round = AtomicInteger()
    init { io9.execute { box9.deleteRecursively() } }   // left over if the app was closed by force
    private fun fill() { val n = round.incrementAndGet(); val g = gen.get(); val l = ids; val from = at; io9.execute { box9.mkdirs(); var ok = 0; var sum = box9.listFiles().orEmpty().sumOf { it.length() }
        for (k in l.indices) { if (n != round.get() || g != gen.get()) return@execute; if (sum > 600_000_000L || box9.usableSpace < 300_000_000L) break
            val id = l[(from + k) % l.size]; val f = java.io.File(box9, id); if (f.length() > 0) { ok++; continue }; val b = pic(id); if (f.length() > 0) { ok++; sum += b.size } }
        note("gambar sedia $ok/${l.size}") } }
    private fun pic(id: String): ByteArray { synchronized(kept) { kept[id]?.let { return it } }
        val f = java.io.File(box9, id); try { if (f.length() > 0) return f.readBytes() } catch (e: Exception) {}
        val r = no.incrementAndGet(); val box = ArrayBlockingQueue<ByteArray>(1); wait[r] = box; js("onTv('req','$id',$r)")
        val b = try { box.poll(20, TimeUnit.SECONDS) ?: ByteArray(0) } finally { wait.remove(r) }
        if (b.isNotEmpty() && tok.isNotEmpty()) synchronized(kept) { kept[id] = b; while (kept.size > 5) kept.remove(kept.keys.first()) }
        if (b.isNotEmpty() && tok.isNotEmpty() && box9.isDirectory && box9.usableSpace > 300_000_000L) try { val t = java.io.File(box9, "$id.${no.incrementAndGet()}"); t.writeBytes(b); if (!t.renameTo(f)) t.delete() } catch (e: Exception) {}
        return b }
    fun put(r: Int, b64: String) { wait[r]?.offer(try { Base64.decode(b64, Base64.DEFAULT) } catch (e: Exception) { ByteArray(0) }) }

    /* ---- the web server ---- */
    private fun serve(k: Socket) = k.use { it.soTimeout = 10_000; val i = BufferedInputStream(it.getInputStream()); val o = it.getOutputStream()
        val hd = ByteArrayOutputStream(); while (true) { val b = i.read(); if (b < 0 || hd.size() > 8192) return@use; hd.write(b); val s = hd.size(); if (b == 10 && s > 3) { val a = hd.toByteArray(); if (a[s - 2].toInt() == 10 || (a[s - 3].toInt() == 10 && a[s - 2].toInt() == 13)) break } }
        val ln = hd.toString("ISO-8859-1").split("\n").map { x -> x.trim() }; val q = ln[0].split(" "); if (q.size < 2 || (q[0] != "GET" && q[0] != "HEAD")) return@use head(o, 405, "text/plain", 0)
        val body = q[0] == "GET"; val path = q[1].substringBefore('?'); val u = path.split("/").drop(1); val mine = tok.isNotEmpty() && u.getOrNull(1) == tok
        fun text(n: Int, ty: String, s: String) { val b = s.toByteArray(); head(o, n, "$ty; charset=utf-8", b.size.toLong()); if (body) o.write(b); o.flush() }
        when {
            path == "/" -> text(200, "text/html", c.assets.open("tv.html").use { a -> a.readBytes().decodeToString() }.replace("LANG9", if (Plan.en(c)) "en" else "ms"))
            u[0] == "j" -> { val ok = synchronized(wrong) { val y = code.isNotEmpty() && q[1].substringAfter("c=", "") == code
                    if (!y && wrong.incrementAndGet() >= 10) { wrong.set(0); code = rs(4, "0123456789"); say("code", "'$code'") }; y }
                if (ok) { seen = System.currentTimeMillis(); main.post { arm(); tell() } } else Thread.sleep(700); text(if (ok) 200 else 403, "application/json", if (ok) "{\"k\":\"$tok\"}" else "{}") }
            !mine -> text(404, "text/plain", "")
            u[0] == "s" -> { val old = seen; seen = System.currentTimeMillis(); if (seen - old > 15_000) main.post { tell() }
                text(200, "application/json", synchronized(pos) { JSONObject().put("i", base + at).put("b", base).put("n", ids.size).put("p", play).put("t", title).put("d", sub).put("m", if (Song.has(c, "tv")) ver else 0).toString() }) }
            u[0] == "k" -> { u.getOrNull(2)?.takeIf { x -> x in setOf("next", "prev", "pause") }?.let { x -> cmd(x) }; text(200, "application/json", "{}") }
            u[0] == "c" -> { val id = u.getOrNull(2)?.substringBefore('.')?.toIntOrNull()?.let { n -> synchronized(pos) { ids.getOrNull(n - base) } }; val b = if (id == null) ByteArray(0) else pic(id)
                if (it.inetAddress == cast?.a) note("TV ambil gambar ${b.size / 1024} KB"); if (b.isEmpty()) text(404, "text/plain", "") else { head(o, 200, "image/jpeg", b.size.toLong()); if (body) o.write(b); o.flush() } }
            u[0] == "m" && Song.has(c, "tv") -> { val f = Song.file(c, "tv"); val n = f.length(); val rg = ln.firstOrNull { x -> x.startsWith("range:", true) }?.let { x -> Regex("bytes=(\\d+)-(\\d*)").find(x) }
                val a = rg?.groupValues?.get(1)?.toLongOrNull() ?: 0L; val z = (rg?.groupValues?.get(2)?.toLongOrNull() ?: (n - 1)).coerceAtMost(n - 1); if (a > z) return@use head(o, 416, "audio/mpeg", 0)
                head(o, if (rg == null) 200 else 206, "audio/mpeg", z - a + 1, "Accept-Ranges: bytes\r\n" + if (rg == null) "" else "Content-Range: bytes $a-$z/$n\r\n")
                if (body) RandomAccessFile(f, "r").use { r -> r.seek(a); var left = z - a + 1; val b = ByteArray(65536); while (left > 0) { val m = r.read(b, 0, minOf(left, 65536L).toInt()); if (m < 0) break; o.write(b, 0, m); left -= m } }; o.flush() }
            else -> text(404, "text/plain", "")
        }
        try { it.shutdownOutput(); while (i.read() >= 0) { /* let the TV finish reading */ } } catch (e: Exception) {} }
    private fun head(o: OutputStream, n: Int, ty: String, len: Long, more: String = "") { o.write(("HTTP/1.1 $n ${if (n < 300) "OK" else "No"}\r\nContent-Type: $ty\r\nContent-Length: $len\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nX-Content-Type-Options: nosniff\r\n${more}Connection: close\r\n\r\n").toByteArray()); o.flush() }

    /* ---- find Cast TVs on this WiFi ---- */
    private class Dev(val a: InetAddress, val port: Int, val name: String)
    private val devs = LinkedHashMap<String, Dev>(); private var seek: NsdManager.DiscoveryListener? = null; private val todo = ArrayDeque<NsdServiceInfo>(); private var busy = false
    private fun find(g: Int) { unfind(); devs.clear(); todo.clear(); busy = false; if (g != gen.get()) return
        try { ml = wm.createMulticastLock("promyday:tv").apply { setReferenceCounted(false); acquire() } } catch (e: Exception) {}
        val l = object : NsdManager.DiscoveryListener { override fun onDiscoveryStarted(t: String) {}; override fun onDiscoveryStopped(t: String) {}; override fun onStopDiscoveryFailed(t: String, e: Int) {}
            override fun onStartDiscoveryFailed(t: String, e: Int) { Log.i("pmday", "tv find $e") }
            override fun onServiceFound(i: NsdServiceInfo) { main.post { if (g == gen.get()) { todo.add(i); next(g, 0) } } }
            override fun onServiceLost(i: NsdServiceInfo) {} }
        seek = l; try { nsd.discoverServices("_googlecast._tcp", NsdManager.PROTOCOL_DNS_SD, l) } catch (e: Exception) { seek = null; Log.i("pmday", "tv find ${e.javaClass.simpleName}") }
        main.postDelayed({ if (seek === l) { unfind(); say("quiet") } }, 45_000) }
    private fun unfind() { seek?.let { try { nsd.stopServiceDiscovery(it) } catch (e: Exception) {} }; seek = null; try { ml?.release() } catch (e: Exception) {}; ml = null }
    @Suppress("DEPRECATION") private fun next(g: Int, again: Int) { if (busy || g != gen.get()) return; val i = todo.firstOrNull() ?: return; busy = true
        fun done() { main.post { busy = false; if (todo.firstOrNull() === i) todo.removeFirst(); next(g, 0) } }
        try { nsd.resolveService(i, object : NsdManager.ResolveListener {
            override fun onResolveFailed(s: NsdServiceInfo, e: Int) { if (again < 3) main.postDelayed({ busy = false; next(g, again + 1) }, 400) else done() }
            override fun onServiceResolved(s: NsdServiceInfo) { val h = s.host; fun v(k: String) = s.attributes[k]?.let { String(it) } ?: ""
                if (h != null && (v("ca").toIntOrNull() ?: 1) and 1 == 1) main.post { if (g == gen.get()) { val k = "d" + (v("id").ifEmpty { s.serviceName }).filter { it.isLetterOrDigit() }.take(40); devs[k] = Dev(h, s.port, v("fn").ifEmpty { s.serviceName }.take(40))
                    say("dev", JSONArray(devs.map { JSONArray(listOf(it.key, it.value.name)) }).toString()) } }; done() } }) } catch (e: Exception) { done() } }

    /* ---- show on one Cast TV ---- */
    /* a WiFi without internet is not the phone's main network: without this the call to the TV would leave by mobile data */
    @Suppress("DEPRECATION") private fun wifi(a: InetAddress) = try { val m = c.getSystemService(android.net.ConnectivityManager::class.java)
        m.allNetworks.firstOrNull { n -> m.getNetworkCapabilities(n)?.let { q -> q.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) || q.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) } == true && m.getLinkProperties(n)?.let { l -> l.interfaceName?.matches(Regex("(wlan|swlan|eth).*")) == true && l.routes.any { x -> !x.isDefaultRoute && x.matches(a) } } == true } } catch (e: Exception) { null }
    fun cast(k: String) { main.post { if (tok.isEmpty()) return@post
        val d = devs[k] ?: Regex("((?:10|127|172|192)(?:\\.\\d{1,3}){3}):(\\d{2,5})").matchEntire(k)?.let { Dev(InetAddress.getByName(it.groupValues[1]), it.groupValues[2].toInt(), "TV") } ?: return@post say("err", "'cast'")
        noScreen(); cast?.quit(); main.removeCallbacks(again); last = d; tries = 0; was = false; cast = Cast(d.a, d.port, d.name, gen.get()).also { it.begin() } } }
    /* the line dropped (screen off, WiFi asleep for a moment): the phone itself tries again, about five minutes long */
    private var last: Dev? = null; private var tries = 0; private var was = false
    private val again = Runnable { val d = last; if (d != null && cast == null && tok.isNotEmpty()) cast = Cast(d.a, d.port, d.name, gen.get()).also { it.begin() } }

    /* The Cast protocol, only what a picture needs: TLS, a length, a small protobuf envelope, JSON inside.
       The TV signs its own certificate, so it is not checked; all that is sent is the address of a picture. */
    private inner class Cast(val a: InetAddress, val port: Int, val name: String, val g: Int) {
        private val app = "CC1AD845"; private val me = "sender-pmd"; private var sk: Socket? = null; private var out: DataOutputStream? = null
        private val io: ExecutorService = Executors.newSingleThreadExecutor(); private val rq = AtomicInteger(1)
        @Volatile var ready = false; @Volatile private var over = false; @Volatile private var tr = ""; @Volatile private var ses = ""; @Volatile private var bad = 0; private var from = ""
        private val cN = "urn:x-cast:com.google.cast.tp.connection"; private val hN = "urn:x-cast:com.google.cast.tp.heartbeat"; private val rN = "urn:x-cast:com.google.cast.receiver"; private val mN = "urn:x-cast:com.google.cast.media"
        private fun vi(o: ByteArrayOutputStream, v: Int) { var n = v; while (n > 127) { o.write(n and 127 or 128); n = n ushr 7 }; o.write(n) }
        private fun send(to: String, ns: String, j: JSONObject) { val o = ByteArrayOutputStream(); o.write(8); o.write(0); fun s(f: Int, t: String) { val b = t.toByteArray(); o.write(f shl 3 or 2); vi(o, b.size); o.write(b) }
            s(2, me); s(3, to); s(4, ns); o.write(40); o.write(0); s(6, j.toString()); synchronized(this) { out?.run { writeInt(o.size()); write(o.toByteArray()); flush() } } }
        private fun read(b: ByteArray): Triple<String, String, String> { var p = 0; var ns = ""; var t = ""; var src = ""; fun v(): Int { var r = 0; var s = 0; while (true) { val x = b[p++].toInt(); r = r or ((x and 127) shl s); if (x and 128 == 0) return r; s += 7 } }
            while (p < b.size) { val h = v(); if (h and 7 == 0) v() else if (h and 7 == 2) { val n = v(); if (n < 0 || p + n > b.size) break; if (h shr 3 == 2) src = String(b, p, n); if (h shr 3 == 4) ns = String(b, p, n); if (h shr 3 == 6) t = String(b, p, n); p += n } else break }; return Triple(ns, t, src) }
        private fun fail(why: String) { if (over) return; over = true; ready = false; try { sk?.close() } catch (e: Exception) {}; io.shutdown(); note("tamat: $why"); main.post { if (cast === this) { cast = null; music(); if (g == gen.get()) { if (was && (why == "lost" || why == "cast") && tries < 20) { tries++; say("re"); main.postDelayed(again, minOf(15_000L, 1000L * tries)) } else say("err", "'$why'") } } } }
        @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager") private val any = object : X509TrustManager { override fun checkClientTrusted(x: Array<X509Certificate>, t: String) {}; override fun checkServerTrusted(x: Array<X509Certificate>, t: String) {}; override fun getAcceptedIssuers() = emptyArray<X509Certificate>() }
        fun begin() { Thread { try { fun go(n: android.net.Network?) = Socket().also { q -> try { n?.bindSocket(q); q.connect(InetSocketAddress(a, port), 7000) } catch (e: Exception) { try { q.close() } catch (x: Exception) {}; note("${if (n == null) "biasa" else "WiFi"}: ${(e.cause ?: e).message?.takeLast(50)}"); throw e } }
                val w9 = wifi(a); val raw = try { go(w9) } catch (e: java.io.IOException) { if (w9 == null) throw e; go(null) }
                val s = SSLContext.getInstance("TLS").apply { init(null, arrayOf(any), rnd) }.socketFactory.createSocket(raw, a.hostAddress, port, true); sk = s; s.soTimeout = 5000; from = (raw.localAddress as? Inet4Address)?.hostAddress ?: ip() ?: ""
                out = DataOutputStream(s.getOutputStream().buffered()); val i = DataInputStream(s.getInputStream().buffered())
                note("telefon $from, TV ${a.hostAddress}:$port")
                send("receiver-0", cN, hello()); ask()
                var last = System.currentTimeMillis(); val t0 = last; var ping = last; var asked = last; var launched = 0L; var seenAt = 0L; var none = 0; var upAt = 0L; var closed = 0
                s.soTimeout = 2000
                while (!over) { val now = System.currentTimeMillis(); if (now - last > 30_000) throw SocketTimeoutException("senyap"); if (!ready && now - t0 > 45_000) throw SocketTimeoutException("lama")
                    if (now - ping > 5000) { ping = now; send("receiver-0", hN, JSONObject().put("type", "PING")) }
                    if (tr.isEmpty() && now - asked > 2500) { asked = now; ask() }
                    val n = try { i.mark(4); i.readInt() } catch (e: SocketTimeoutException) { try { i.reset() } catch (x: Exception) {}; continue }
                    require(n in 1..4_000_000) { "saiz $n" }; val b = ByteArray(n); s.soTimeout = 15_000; i.readFully(b); s.soTimeout = 2000; last = System.currentTimeMillis()
                    val (ns, t, src) = try { read(b) } catch (e: Exception) { continue }; val j = try { JSONObject(t) } catch (e: Exception) { continue }; val ty = j.optString("type").ifEmpty { j.optString("responseType") }
                    if (ty != "PING" && ty != "PONG") note("< $ty ${src.take(12)}" + (if (ty == "MEDIA_STATUS") " " + (j.optJSONArray("status")?.optJSONObject(0)?.let { x -> x.optString("playerState") + " " + x.optString("idleReason") } ?: "") else if ("FAIL" in ty || "ERROR" in ty || "INVALID" in ty) " " + j.optString("reason") + j.optString("detailedErrorCode") else ""))
                    when (ty) {
                        "PING" -> send(src.ifEmpty { "receiver-0" }, hN, JSONObject().put("type", "PONG"))
                        "LAUNCH_ERROR" -> return@Thread fail("cast")
                        /* the TV may close one line and open another (the player starts again): ask what is running before giving up */
                        "CLOSE" -> { if (src == tr && tr.isNotEmpty()) { tr = ""; seenAt = 0; if (++closed > 8) return@Thread fail("lost") }; asked = last; ask() }
                        "LOAD_FAILED" -> if (++bad >= 4) return@Thread fail("pic")
                        "MEDIA_STATUS" -> bad = 0
                        "RECEIVER_STATUS" -> { val l = j.optJSONObject("status")?.optJSONArray("applications"); val all = l?.let { q -> (0 until q.length()).mapNotNull { q.optJSONObject(it) } }.orEmpty()
                            note("  " + all.joinToString { it.optString("appId") + "/" + it.optString("transportId").take(8) }.ifEmpty { "tiada app" }); val x = all.firstOrNull { it.optString("appId") == app && it.optString("transportId").isNotEmpty() }
                            if (x == null) { if (tr.isNotEmpty() || ready) { none++; tr = ""; asked = last - 1500 }
                                if (ready && none >= 3) { if (last - upAt > 15_000 || launched > upAt) return@Thread fail("gone"); none = 0; launched = 0 }
                                if (launched == 0L && (!ready || none == 0)) { launched = last; note("> LAUNCH"); send("receiver-0", rN, JSONObject().put("type", "LAUNCH").put("appId", app).put("requestId", rq.incrementAndGet())) } }
                            else { none = 0; val id = x.getString("transportId"); if (seenAt == 0L) seenAt = last; ses = x.optString("sessionId")
                                val can = x.optJSONArray("namespaces")?.toString()?.replace("\\/", "/")?.contains(mN) == true
                                if (id != tr && (can || last - seenAt > 4000)) { tr = id; send(id, cN, hello()); val first = !ready; ready = true; was = true; main.postDelayed({ if (ready && !over) tries = 0 }, 20_000); if (first) upAt = last; note("bersambung"); Log.i("pmday", "tv cast ready")
                                    main.post { if (g == gen.get() && cast === this) { if (first) unfind(); if (shown == base + at && ids.size > 1 && play) go(1) else this@TvShare.show(); music()   /* the slideshow's own show(): it also tells the page and starts the clock */  } } } } } } }
            } catch (e: Exception) { note("silap ${e.javaClass.simpleName} ${e.message?.take(60) ?: ""}"); fail(if (ready) "lost" else "cast") } }.start() }
        private fun hello() = JSONObject().put("type", "CONNECT").put("origin", JSONObject()).put("userAgent", "ProMyDay").put("senderInfo", JSONObject().put("sdkType", 2).put("version", "15.605.1.3").put("browserVersion", "44.0.2403.30").put("platform", 4).put("connectionType", 1))
        private fun ask() = send("receiver-0", rN, JSONObject().put("type", "GET_STATUS").put("requestId", rq.incrementAndGet()))
        fun show() { if (!ready || over) return; val n = base + at; try { io.execute { try { if (n == base + at && tr.isNotEmpty()) { note("> gambar $n"); send(tr, mN, JSONObject().put("type", "LOAD").put("requestId", rq.incrementAndGet()).put("sessionId", ses).put("autoplay", true)
            .put("media", JSONObject().put("contentId", "http://$from:${srv?.localPort}/c/$tok/$n.jpg").put("contentType", "image/jpeg").put("streamType", "NONE"))); shown = n } } catch (e: Exception) { note("silap hantar ${e.javaClass.simpleName}"); fail("lost") } } } catch (e: Exception) {} }
        fun quit() { if (over) return; over = true; val r = ready; ready = false; try { io.execute { try { if (r) send("receiver-0", rN, JSONObject().put("type", "STOP").put("sessionId", ses).put("requestId", rq.incrementAndGet())); Thread.sleep(200) } catch (e: Exception) {}; try { sk?.close() } catch (e: Exception) {} }; io.shutdown() } catch (e: Exception) {} }
    }
}
