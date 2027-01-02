package com.promyday.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.PowerManager
import android.provider.MediaStore
import android.provider.Settings
import android.util.Base64
import android.util.Log
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.fragment.app.FragmentActivity
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.core.location.LocationManagerCompat
import androidx.webkit.WebViewAssetLoader
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class MainActivity : FragmentActivity() {
    private lateinit var w: WebView
    private val main = Handler(Looper.getMainLooper())
    private var pick: ValueCallback<Array<Uri>>? = null
    private var shot: Uri? = null
    private var saving: String? = null

    private val askLoc = registerForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) Native().find() else js("onLoc('no',0,0)") }
    private var pdf: android.graphics.pdf.PdfRenderer? = null
    private val pdfQ = java.util.concurrent.Executors.newSingleThreadExecutor()
    /* camera: asked only when it is first used. Declining still leaves "from phone" working */
    private var camThen: ((Boolean) -> Unit)? = null
    private val askCam = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> camThen?.invoke(ok); camThen = null }
    private fun cam(f: (Boolean) -> Unit) { when { checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED -> f(true); camThen != null -> f(false); else -> { camThen = f; askCam.launch(Manifest.permission.CAMERA) } } }
    private val askNotif = registerForActivityResult(ActivityResultContracts.RequestPermission()) { back() }
    private var multi = false; private var camOnly = false
    /* the phone's own photos, for the picker inside the app */
    private val galPerm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
    private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private fun galState() = if (has(galPerm)) "full" else if (Build.VERSION.SDK_INT >= 34 && has("android.permission.READ_MEDIA_VISUAL_USER_SELECTED")) "part" else ""
    private var galT = 0L
    private val askGal = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { val s = galState(); js("onGalOk('$s')")
        /* Android no longer shows the question after two refusals: open the app's settings instead */
        if (s.isEmpty() && SystemClock.elapsedRealtime() - galT < 400) try { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) } catch (e: Exception) {} }
    private val galUri: Uri get() = if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    private val galQ = java.util.concurrent.Executors.newFixedThreadPool(2)
    /* "App Anda": the apps of this phone and their icons. The list stays in the phone */
    private fun launchers() = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).filter { it.activityInfo.packageName != packageName }
    private fun appIcon(p: String): WebResourceResponse { try { val d = packageManager.getApplicationIcon(p); val n = 132; val b = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888); d.setBounds(0, 0, n, n); d.draw(android.graphics.Canvas(b))
        val o = java.io.ByteArrayOutputStream(); b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o); b.recycle(); return WebResourceResponse("image/png", null, 200, "OK", mapOf("Cache-Control" to "max-age=86400"), o.toByteArray().inputStream()) }
        catch (e: Exception) { return WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), ByteArray(0).inputStream()) } }
    private fun galFile(path: String): WebResourceResponse? { try { val full = path.startsWith("/gal/f/"); val u = android.content.ContentUris.withAppendedId(galUri, path.substringAfterLast('/').toLong())
            val mime = contentResolver.getType(u) ?: ""
            if (full && mime in setOf("image/jpeg", "image/png", "image/webp", "image/gif")) return WebResourceResponse(mime, null, contentResolver.openInputStream(u))
            @Suppress("DEPRECATION") val b = if (!full) { if (Build.VERSION.SDK_INT >= 29) contentResolver.loadThumbnail(u, android.util.Size(300, 300), null) else MediaStore.Images.Thumbnails.getThumbnail(contentResolver, android.content.ContentUris.parseId(u), MediaStore.Images.Thumbnails.MINI_KIND, null) }
                else if (Build.VERSION.SDK_INT >= 28) android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(contentResolver, u)) { d, i, _ -> d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE; val m = maxOf(i.size.width, i.size.height); if (m > 2560) d.setTargetSize(maxOf(1, i.size.width * 2560 / m), maxOf(1, i.size.height * 2560 / m)) }
                else contentResolver.openInputStream(u).use { BitmapFactory.decodeStream(it) }
            val o = java.io.ByteArrayOutputStream(); b.compress(android.graphics.Bitmap.CompressFormat.JPEG, if (full) 90 else 80, o); b.recycle()
            return WebResourceResponse("image/jpeg", null, 200, "OK", mapOf("Cache-Control" to "max-age=600"), o.toByteArray().inputStream())
        } catch (e: Exception) { return WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), ByteArray(0).inputStream()) } }
    private val choose = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val u = r.data?.data ?: shot?.takeIf { r.resultCode == RESULT_OK && (File(cacheDir, "cam/note.jpg").length() > 0) }
        val many = r.data?.clipData?.takeIf { multi && r.resultCode == RESULT_OK && it.itemCount > 0 }?.let { c -> (0 until c.itemCount).mapNotNull { c.getItemAt(it).uri }.toTypedArray() }
        pick?.onReceiveValue(many?.takeIf { it.isNotEmpty() } ?: if (r.resultCode == RESULT_OK && u != null) arrayOf(u) else emptyArray()); pick = null; shot = null }
    /* alarm song: a phone tone or any sound file, copied into the app after a test that it can be played */
    private var songKey = ""; private var play: android.media.MediaPlayer? = null
    private val songPick = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> val k = songKey; songKey = ""
        @Suppress("DEPRECATION") val u: Uri? = r.data?.data ?: r.data?.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        if (r.resultCode == RESULT_OK && u != null && k.isNotEmpty()) Thread { val tmp = File(cacheDir, "song.tmp"); var why = ""; js("onSongW()"); val ok = try {
                contentResolver.openInputStream(u)!!.use { i -> tmp.outputStream().use { o -> val b = ByteArray(65536); var n = 0L; while (true) { val c = i.read(b); if (c < 0) break; n += c; if (n > 500_000_000 || (n and 0xFFFFF) < c && cacheDir.usableSpace < 100_000_000) { why = "besar"; error("no room") }; o.write(b, 0, c) } } }
                android.media.MediaPlayer().apply { try { setDataSource(tmp.path); prepare(); check(duration != 0) } finally { release() } }
                val n = (try { if (r.data?.data == null) android.media.RingtoneManager.getRingtone(this, u)?.getTitle(this) else contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } } catch (e: Exception) { null } ?: "Lagu").substringBeforeLast('.').take(60)
                Song.file(this, k).let { f -> f.delete(); if (!tmp.renameTo(f)) tmp.copyTo(f, true) }; Plan.p(this).edit().putString("song_$k", n).commit(); true
            } catch (e: Exception) { Log.e("pmday", "song", e); false }; tmp.delete(); js("onSong($ok,'$why')") }.start() }
    private fun hush() { try { play?.stop() } catch (e: Exception) {}; play?.release(); play = null }
    private val create = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u ->
        val ok = u != null && try { contentResolver.openOutputStream(u, "wt")!!.use { it.write(saving!!.toByteArray()) }; true } catch (e: Exception) { false }
        saving = null; js("onSaved($ok)") }

    /* the place for the automatic backup is chosen once (phone folder, Google Drive...) and written again each time */
    private val autoTo = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> val u = r.data?.data
        val ok = r.resultCode == RESULT_OK && u != null && try { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION); true } catch (e: Exception) { false }
        if (ok) Plan.p(this).edit().putString("auto_uri", u.toString()).apply(); js("onPick($ok)") }

    private fun js(s: String) = main.post { w.evaluateJavascript("window.$s", null) }
    fun back() = js("onResume2&&onResume2()")

    /* album to a phone nearby over WiFi. The hotspot needs one permission, asked only when it is used */
    private val wf by lazy { WifiShare(this) { js(it) } }
    private val wfPerm = if (Build.VERSION.SDK_INT >= 33) arrayOf("android.permission.NEARBY_WIFI_DEVICES") else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    private val askWf = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (has(wfPerm[0])) wf.host(true) else js("onWf('err','perm')") }
    private var tvLit = false      // the user wants the screen to stay on while the TV plays
    private fun awake(on: Boolean) { if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    private val askNear = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> if (r.values.any { it }) Native().find("onNear") else js("onNear('no',0,0,0)") }
    private var wfQ = ""
    private var sharing = false      // an album is on its way: keep working while the app is not in front
    private var tvScr = false
    private val tv by lazy { TvShare(this) { js(it) }.also { t -> t.lit = { tvScr = it; lights() } } }
    @Volatile private var fixing = false
    private fun lights() = awake(fixing || "wf" in works || (tvLit || tvScr) && "tv" in works)
    private val works = HashSet<String>()
    private fun share(add: Boolean, who: String = "wf") { if (add) works.add(who) else works.remove(who); lights(); ShareService.tv = "tv" in works && "wf" !in works; val on = works.isNotEmpty(); if (on != sharing) { sharing = on; ShareService.set(this, on); if (!on && !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) w.onPause() } }
    private val askWj = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (wfQ.isNotEmpty()) wf.join(wfQ); wfQ = "" }   // refused: Android's own search window is used instead
    private fun wfFile(id: String) = wf.get(id).let { b -> WebResourceResponse(if (id == "m") "application/json" else "image/jpeg", if (id == "m") "utf-8" else null, if (b == null) 504 else 200, if (b == null) "Lost" else "OK", mapOf("Cache-Control" to "no-store"), (b ?: ByteArray(0)).inputStream()) }
    @SuppressLint("SetJavaScriptEnabled")
    /* info shared by another person: only handed to the screens, which check it and ask before anything is saved */
    private var inbox = ""
    private fun take(i: Intent?) { val f = i?.data?.encodedFragment ?: return; if (i.action == Intent.ACTION_VIEW && f.length <= 20_001 && Regex("[012][A-Za-z0-9_-]{4,}").matches(f)) { inbox = f; Log.i("pmday", "inbox ${f.length}") } }
    /* home screen: the alias is switched on only while ProMyDay is the phone's home app */
    private val homeAlias by lazy { android.content.ComponentName(this, "com.promyday.app.HomeScreen") }
    private fun homeSet() = packageManager.getComponentEnabledSetting(homeAlias) == android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    private fun homeSet(on: Boolean) = packageManager.setComponentEnabledSetting(homeAlias, if (on) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED, android.content.pm.PackageManager.DONT_KILL_APP)
    private val homeGo get() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    private fun isHome() = homeSet() && (if (Build.VERSION.SDK_INT >= 29) getSystemService(android.app.role.RoleManager::class.java).isRoleHeld(android.app.role.RoleManager.ROLE_HOME)
        else packageManager.resolveActivity(homeGo, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == packageName)
    private var homeAt = 0L
    private val askHome = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { val quick = SystemClock.elapsedRealtime() - homeAt < 900; Log.i("pmday", "home asked ${isHome()} $quick"); homeAt = 0; if (!isHome() && quick) homePage() }
    private fun homePage() { homeAt = SystemClock.elapsedRealtime(); try { startActivity(Intent(android.provider.Settings.ACTION_HOME_SETTINGS)) } catch (e: Exception) { homeAt = 0 } }
    private fun homeOn() { homeSet(true); homeAt = SystemClock.elapsedRealtime()
        try { if (Build.VERSION.SDK_INT >= 29) askHome.launch(getSystemService(android.app.role.RoleManager::class.java).createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME)) else homePage() } catch (e: Exception) { homePage() } }
    private fun homeOff() { homeSet(false); try { startActivity(homeGo) } catch (e: Exception) {}; js("onHome&&onHome()") }
    /* photos shared from another app: copied at once (the right to read them ends with this screen), then the page asks which album */
    private val inQ = java.util.concurrent.Executors.newSingleThreadExecutor(); private val inDir by lazy { File(cacheDir, "in") }; private val came = ArrayList<String>()
    private fun takePics(i: Intent?, done: () -> Unit = {}) {
        val l = try { @Suppress("DEPRECATION") when (i?.action) { Intent.ACTION_SEND -> listOfNotNull(i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)); Intent.ACTION_SEND_MULTIPLE -> i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty().filterNotNull(); else -> emptyList() } } catch (e: Exception) { emptyList() }
        val ok = l.filter { it.scheme == "content" && it.authority?.startsWith(packageName) != true }.take(12_000); if (ok.isEmpty()) return done()
        val sub = i?.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty(); val mix = i?.type?.startsWith("image/") != true
        js("onPicsW&&onPicsW(0)")
        inQ.execute { inDir.mkdirs(); var n = 0; val room = { cacheDir.usableSpace > 150_000_000 }
            fun name(u: Uri) = try { contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } } catch (e: Exception) { null } ?: ""
            fun put(s: java.io.InputStream, nm: String): File? { val f = File(inDir, "new"); return try { f.outputStream().use { o -> val b = ByteArray(65536); var t = 0L; while (true) { val c = s.read(b); if (c < 0) break; t += c; if (t > 60_000_000) error("big"); o.write(b, 0, c) } }
                if (f.length() == 0L) { f.delete(); null } else { n++; if (n % 20 == 0) js("onPicsW&&onPicsW($n)"); val w = born(nm, f).let { t -> if ((t == 0L || t % 1000 == 1L) && n <= 60) inStore(nm).let { if (it > 0) it else t } else t }; File(inDir, "%013d%05d%d".format(java.util.Locale.US, if (w > 0) w else System.currentTimeMillis(), inNo.getAndIncrement() % 100_000, if (w > 0) 1 else 0)).also { check(f.renameTo(it)) } } } catch (e: Exception) { f.delete(); throw e } }
            val got = ArrayDeque<String>(); var txt = ""; val t = ok.map { it to (try { contentResolver.getType(it) } catch (e: Exception) { null }) }
            /* a chat keeps its newest 600 photos; stickers (webp), videos and the chat's text are left alone */
            val zip = ok.size == 1 && mix && (t[0].second?.contains("zip") == true || name(ok[0]).endsWith(".zip", true))
            try { if (zip) { txt = name(ok[0]); java.util.zip.ZipInputStream(contentResolver.openInputStream(ok[0])!!.buffered()).use { z -> var k = 0; while (room() && k++ < 40_000) { val e = z.nextEntry ?: break
                    if (Regex(".*\\.(jpe?g|png|heic)", RegexOption.IGNORE_CASE).matches(e.name)) { put(z, e.name.substringAfterLast('/'))?.let { got.add(it.name) }; if (got.size > 600) File(inDir, got.removeFirst()).delete() } } } }
                else { if (mix) txt = t.firstOrNull { it.second?.startsWith("text/") == true }?.let { name(it.first) } ?: ""
                    for (u in t.filter { it.second == null || it.second!!.startsWith("image/") && !(mix && it.second == "image/webp") }.map { it.first }.takeLast(if (mix) 600 else 300)) { if (!room()) break
                        try { contentResolver.openInputStream(u)!!.use { put(it, name(u)) }?.let { got.add(it.name) } } catch (e: Exception) { Log.e("pmday", "shared photo", e) } } } } catch (e: Exception) { Log.e("pmday", "shared photos", e) }
            synchronized(came) { came.addAll(got); if (mix) from = Regex(".*? (?:with|dengan) (.+?)(?:\\.(?:txt|zip))?").matchEntire(sub.ifEmpty { txt })?.groupValues?.get(1)?.take(60) ?: "" }
            Log.i("pmday", "shared photos ${got.size}/${ok.size} mix $mix zip $zip"); main.post { done(); js("onPics&&onPics(1)") } } }
    /* a time ending in exactly 1 ms means: the day is known, the hour is not (WhatsApp names carry only the day) */
    private fun real(t: Long) = if (t % 1000 < 2) t - t % 1000 + 2 else t
    private fun shotAt(taken: Long, nm: String, mod: Long, add: Long): Long { if (taken > 1_000_000_000_000) return real(taken); val n = born(nm)
        if (n > 0 && n % 1000 != 1L) return n
        val day = { t: Long -> java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date(t)) }
        if (n > 0) return listOf(mod, add).firstOrNull { it > 1_000_000_000_000 && day(it) == day(n) }?.let { real(it) } ?: n
        return real(if (mod > 1_000_000_000_000 && (mod < add || add <= 0)) mod else add) }
    /* the same file in the phone's gallery knows the hour */
    private fun inStore(nm: String): Long = if (nm.isEmpty() || !has(galPerm)) 0L else try { contentResolver.query(galUri, galCol, "_display_name = ?", arrayOf(nm), null)?.use { q -> if (q.moveToFirst()) shotAt(q.getLong(2), nm, q.getLong(4) * 1000, q.getLong(1) * 1000) else 0L } ?: 0L } catch (e: Exception) { 0L }
    private val galCol = arrayOf("_id", "date_added", "datetaken", "_display_name", "date_modified")
    /* old album photos have lost their date: look for the same picture in the phone's gallery. Small 16x16 grey copies are compared here, the page then compares the full pictures */
    private class Aim(val r: Float, val s: ByteArray)
    private val aims = java.util.concurrent.ConcurrentHashMap<String, Aim>(); private val fixNo = java.util.concurrent.atomic.AtomicInteger(); private var fixRoom = java.util.concurrent.Semaphore(40)
    /* copies this app saved to the gallery itself are left out: they carry the day they were saved */
    private fun findDates(j: String) { val run = fixNo.incrementAndGet(); aims.clear(); JSONArray(j).let { a -> for (k in 0 until a.length()) a.getJSONArray(k).let { o -> aims[o.getString(0)] = Aim(o.getDouble(1).toFloat(), Base64.decode(o.getString(2), Base64.DEFAULT).also { require(it.size == 256) }) } }
        val room = java.util.concurrent.Semaphore(40); fixRoom = room; fixing = true; main.post { lights() }
        Thread { val ids = ArrayList<LongArray>(); val fit = { r: Float -> aims.values.any { Math.abs(r / it.r - 1) < .025f } }; var total = 0
            try { contentResolver.query(galUri, galCol + arrayOf("width", "height"), if (Build.VERSION.SDK_INT >= 29) "relative_path IS NULL OR relative_path NOT LIKE 'Pictures/ProMyDay/%'" else null, null, "date_added DESC, _id DESC")?.use { q -> while (q.moveToNext()) { total++; val wd = q.getInt(5); val h = q.getInt(6); if (wd > 0 && h > 0 && !fit(wd.toFloat() / h) && !fit(h.toFloat() / wd)) continue
                ids.add(longArrayOf(q.getLong(0), shotAt(q.getLong(2), q.getString(3) ?: "", q.getLong(4) * 1000, q.getLong(1) * 1000), if (q.getLong(2) > 1_000_000_000_000) 0 else 1)) } } } catch (e: Exception) { Log.e("pmday", "fix list", e) }
            ids.sortBy { it[2] }      // pictures that carry their own camera time first: the original wins over a copy of it
            Log.i("pmday", "fix ${aims.size} photos, ${ids.size}/$total to look at"); val at = java.util.concurrent.atomic.AtomicInteger(); val done = java.util.concurrent.atomic.AtomicInteger()
            List(4) { Thread { while (run == fixNo.get() && aims.isNotEmpty()) { val x = ids.getOrNull(at.getAndIncrement()) ?: break
                try { val s = grey(x[0]); if (s != null) { val hit = aims.filter { (_, a) -> Math.abs(s.first / a.r - 1) < .03f && near(s.second, a.s) }.keys
                    if (hit.isNotEmpty() && room.tryAcquire(20, java.util.concurrent.TimeUnit.SECONDS)) js("onFixC&&onFixC('${x[0]}',${x[1]},${JSONArray(hit)})") } } catch (e: Throwable) {}
                val n = done.incrementAndGet(); if (n % 50 == 0) js("onFixP&&onFixP($n,${ids.size})") } }.apply { priority = Thread.MIN_PRIORITY + 2; start() } }.forEach { it.join() }
            if (run == fixNo.get()) { fixing = false; main.post { lights() }; js("onFixE&&onFixE()") } }.start() }
    private fun near(a: IntArray, b: ByteArray): Boolean { var t = 0; for (i in a.indices) t += Math.abs(a[i] - (b[i].toInt() and 255)); return t < 9 * 256 }
    private fun grey(id: Long): Pair<Float, IntArray>? { val u = android.content.ContentUris.withAppendedId(galUri, id)
        @Suppress("DEPRECATION") val b = (if (Build.VERSION.SDK_INT >= 29) contentResolver.loadThumbnail(u, android.util.Size(300, 300), null) else MediaStore.Images.Thumbnails.getThumbnail(contentResolver, id, MediaStore.Images.Thumbnails.MINI_KIND, null)) ?: return null
        val c = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888); android.graphics.Canvas(c).apply { drawColor(Color.WHITE); drawBitmap(if (Build.VERSION.SDK_INT >= 26 && b.config == android.graphics.Bitmap.Config.HARDWARE) b.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else b, null, android.graphics.Rect(0, 0, 64, 64), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }
        val px = IntArray(4096); c.getPixels(px, 0, 64, 0, 0, 64, 64); val o = FloatArray(256); for (i in px.indices) { val v = px[i]; o[(i / 256) * 16 + i % 64 / 4] += ((v shr 16 and 255) * .3f + (v shr 8 and 255) * .59f + (v and 255) * .11f) / 16 }
        val r = b.width.toFloat() / b.height; b.recycle(); c.recycle(); return r to IntArray(256) { o[it].toInt() } }
    private val inNo = java.util.concurrent.atomic.AtomicInteger()
    /* when a photo was taken, from its file name (IMG-20270102-WA0007, IMG_20270102_213455) or, for a file, what the camera wrote inside. 0: not known */
    private fun born(nm: String, f: File? = null): Long { val cal = { y: Int, mo: Int, d: Int, s: Int -> java.util.Calendar.getInstance().run { isLenient = false; clear(); set(y, mo - 1, d, s / 3600, s / 60 % 60, s % 60); timeInMillis } }
        val good = { t: Long -> if (t in 1_000_000_000_000..System.currentTimeMillis() + 86_400_000) t else 0L }
        if (f != null) try { android.media.ExifInterface(f.path).run { getAttribute(android.media.ExifInterface.TAG_DATETIME_ORIGINAL) ?: getAttribute(android.media.ExifInterface.TAG_DATETIME) }?.let { x -> Regex("(\\d{4}):(\\d\\d):(\\d\\d) (\\d\\d):(\\d\\d):(\\d\\d).*").matchEntire(x)?.groupValues?.drop(1)?.map { it.toInt() }?.let { q -> val t = good(cal(q[0], q[1], q[2], q[3] * 3600 + q[4] * 60 + q[5])); if (t > 0) return real(t) } } } catch (e: Exception) {}
        return try { Regex("(?<!\\d)(20\\d\\d)-?([01]\\d)-?([0-3]\\d)(?:[-_ ](?:at )?([0-2]\\d)[.-]?([0-5]\\d)[.-]?([0-5]\\d)|-WA(\\d{1,5}))?").find(nm)?.groupValues?.let { g -> good(cal(g[1].toInt(), g[2].toInt(), g[3].toInt(), if (g[4].isNotEmpty()) g[4].toInt() * 3600 + g[5].toInt() * 60 + g[6].toInt() else if (g[7].isNotEmpty()) g[7].toInt() % 86_400 else 0)).let { t -> if (t == 0L) 0L else if (g[4].isNotEmpty()) real(t) else t + 1 } } ?: 0L } catch (e: Exception) { 0L } }
    private var from: String? = null      // not null: a whole chat came in, the user still has to pick
    private fun inFile(n: String, small: Boolean): WebResourceResponse = try { require(n.isNotEmpty() && n.all { it.isDigit() }); val f = File(inDir, n); val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o)
        if (small) { var k = 1; while (minOf(o.outWidth, o.outHeight) / (k * 2) >= 220) k *= 2; val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = k })!!; val w = java.io.ByteArrayOutputStream(); b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 78, w); b.recycle(); WebResourceResponse("image/jpeg", null, w.toByteArray().inputStream()) }
        else WebResourceResponse(o.outMimeType!!.also { require(it.startsWith("image/")) }, null, f.inputStream()) }
        catch (e: Exception) { WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), ByteArray(0).inputStream()) }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); takePics(intent)
        if (0 != applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) intent.getStringExtra("uji")?.let { t -> startActivity(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_SEND_MULTIPLE).setType(if (intent.hasExtra("kumpulan")) "text/*" else "image/*").putExtra(Intent.EXTRA_SUBJECT, intent.getStringExtra("kumpulan")).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(t.split(",").map { Uri.parse(it) }))) }
        if (intent.hasCategory(Intent.CATEGORY_HOME)) js("goHome&&goHome()"); take(intent); if (inbox.isNotEmpty()) js("onInbox&&onInbox()") }
    override fun onCreate(s: Bundle?) { super.onCreate(s)
        /* the home screen lives in a task of its own: never two copies at once, both would write the same data */
        inst?.takeIf { it !== this && !it.isFinishing && !it.isDestroyed }?.let { old ->
            if (isHome() && !intent.hasCategory(Intent.CATEGORY_HOME) && old.intent.hasCategory(Intent.CATEGORY_HOME)) { old.take(intent); if (old.inbox.isNotEmpty()) old.js("onInbox&&onInbox()"); startActivity(homeGo); Log.i("pmday", "home one"); old.takePics(intent) { finish() }; return }
            old.finishAndRemoveTask() }
        inst = this
        if (s == null && 0 == intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) { inQ.execute { inDir.deleteRecursively() }; take(intent); takePics(intent) }
        if (0 != applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) WebView.setWebContentsDebuggingEnabled(true)
        val assets = WebViewAssetLoader.Builder().addPathHandler("/", WebViewAssetLoader.AssetsPathHandler(this)).build()
        w = WebView(this); setContentView(FrameLayout(this).apply { addView(w, -1, -1); addView(cover(), -1, -1) }); if (lockOn()) lock(); w.setBackgroundColor(Color.TRANSPARENT)
        w.settings.apply { javaScriptEnabled = true; domStorageEnabled = true; allowFileAccess = false; allowContentAccess = false; textZoom = 100; setSupportZoom(false) }
        w.addJavascriptInterface(Native(), "Native"); w.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
        w.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest) = if (r.url.host == HOST && r.url.path?.startsWith("/in/") == true) inFile(r.url.lastPathSegment ?: "", r.url.path!!.startsWith("/in/t/")) else if (r.url.host == HOST && r.url.path?.startsWith("/gal/") == true) galFile(r.url.path!!) else if (r.url.host == HOST && r.url.path?.startsWith("/app/") == true) appIcon(r.url.lastPathSegment ?: "") else if (r.url.host == HOST && r.url.path?.startsWith("/wf/") == true) wfFile(r.url.lastPathSegment ?: "") else assets.shouldInterceptRequest(r.url)
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean { val u = r.url
                if (u.host == HOST) return false
                if (u.scheme == "tel") try { startActivity(Intent(Intent.ACTION_DIAL, u)) } catch (e: Exception) {}
                if (u.scheme == "https" && u.host in setOf("procentralizeapp.web.app", "toyyibpay.com", "www.exchangerate-api.com", "www.youtube.com")) try { startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (e: Exception) {}   // donation: in the phone's own browser
                return true }
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(r: PermissionRequest) { main.post { if (r.origin.host == HOST && r.resources.contentEquals(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))) cam { if (it) r.grant(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE)) else r.deny() } else r.deny() } }
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean { pick?.onReceiveValue(emptyArray()); pick = cb; multi = p.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                val img = p.acceptTypes.any { it.startsWith("image") }
                val only = camOnly; camOnly = false
                fun go(camOk: Boolean): Boolean {
                if (only) { if (!camOk) { pick = null; return false }; val f = File(File(cacheDir, "cam").apply { mkdirs() }, "note.jpg"); f.delete(); shot = FileProvider.getUriForFile(this@MainActivity, "$packageName.files", f)
                    return try { choose.launch(Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, shot).apply { clipData = ClipData.newRawUri("", shot) }.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)); true } catch (e: Exception) { pick = null; false } }
                val get = Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType(if (img) "image/*" else if (p.acceptTypes.any { it == "application/pdf" }) "application/pdf" else "*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multi)
                val i = Intent.createChooser(get, null)
                if (img && camOk) { val f = File(File(cacheDir, "cam").apply { mkdirs() }, "note.jpg"); f.delete(); shot = FileProvider.getUriForFile(this@MainActivity, "$packageName.files", f)
                    i.putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, shot).apply { clipData = ClipData.newRawUri("", shot) }.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION))) }
                return try { choose.launch(i); true } catch (e: Exception) { pick = null; false } }
                if (!img) return go(true)
                cam { if (!go(it)) cb.onReceiveValue(null) }; return true }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) { override fun handleOnBackPressed() { if (locked) { moveTaskToBack(true); return }; w.evaluateJavascript("window.onBack&&onBack()") { if (it != "true") moveTaskToBack(true) } } })
        File(cacheDir, "share").deleteRecursively(); File(cacheDir, "view.pdf").delete()
        Clock.channels(this); w.loadUrl("https://$HOST/index.html")
        main.postDelayed({ Native().upd(true) }, 4000)
    }
    override fun onStart() { super.onStart(); val away = SystemClock.elapsedRealtime() - left
        if (left > 0 && lockOn() && away > (if (pick != null || saving != null || songKey.isNotEmpty()) 600_000 else 60_000)) lock() }
    override fun onStop() { super.onStop(); if ("tv" in works) tv.front = false; if (!locked) left = SystemClock.elapsedRealtime() }
    override fun onResume() { super.onResume(); w.onResume(); back(); if ("tv" in works) { tv.front = true; tv.look() }; if (SystemClock.elapsedRealtime() - homeAt > 1500 && homeSet() && !isHome()) { homeSet(false); Log.i("pmday", "home off") }; js("onHome&&onHome()"); if (locked && SystemClock.elapsedRealtime() - tried > 1500) unlock() }

    /* app lock: the phone's own lock (fingerprint, face, PIN, pattern or password). It covers the page, so nothing half-typed is lost */
    private lateinit var shade: View
    private var locked = false
    private var asking = false
    private var left = 0L
    private var tried = 0L
    private fun phoneLock() = getSystemService(KeyguardManager::class.java).isDeviceSecure
    private fun lockOn() = Plan.p(this).getBoolean("lock", false) && phoneLock() && !isHome()
    private lateinit var art: android.widget.ImageView
    private var night: Boolean? = null
    private var barColor = Color.rgb(15, 92, 184)
    private fun cover(): View { val d = resources.displayMetrics.density; fun px(n: Int) = (n * d).toInt()
        fun line(t: String, size: Float, bold: Boolean) = TextView(this).apply { text = t; textSize = size; setTextColor(Color.WHITE); gravity = Gravity.CENTER; setShadowLayer(6 * d, 0f, d, 0x55000000); typeface = android.graphics.Typeface.create("sans-serif-medium", if (bold) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL) }
        art = android.widget.ImageView(this).apply { scaleType = android.widget.ImageView.ScaleType.CENTER_CROP; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        shade = FrameLayout(this).apply { isClickable = true; visibility = View.GONE; setBackgroundColor(Color.rgb(15, 92, 184)); addView(art, -1, -1)
            addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                addView(line("ProMyDay", 36f, true)); addView(line(Clock.say(context, "Urusan keluarga dalam satu app", "Family matters in one app"), 16f, false)) }, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = px(44) })
            addView(TextView(context).apply { text = Clock.say(context, "Buka", "Unlock"); textSize = 19f; setTextColor(Color.rgb(22, 24, 29)); gravity = Gravity.CENTER; typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD); isClickable = true; isFocusable = true; elevation = 6 * d
                background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33000000), android.graphics.drawable.GradientDrawable().apply { setColor(Color.rgb(255, 211, 77)); cornerRadius = 30 * d }, null); setOnClickListener { unlock() } },
                FrameLayout.LayoutParams(px(220), px(60), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = px(56) }) }
        return shade }
    private fun paint() { val n = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) !in 7..18
        if (n != night) { night = n; art.setImageResource(if (n) R.drawable.lock_night else R.drawable.lock_day) } }
    private fun tint() { window.statusBarColor = if (!locked) barColor else if (night == true) Color.rgb(10, 17, 53) else Color.rgb(39, 126, 212) }
    private fun hide(on: Boolean) { locked = on; if (on) paint(); tint(); shade.visibility = if (on) View.VISIBLE else View.GONE
        w.importantForAccessibility = if (on) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        if (on) (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(w.windowToken, 0) else w.requestFocus()
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!Plan.p(this).getBoolean("lock", false)) }
    private fun lock() { hide(true); tried = 0; Log.i("pmday", "lock on") }
    private fun unlock() = phoneAsk { hide(false); left = 0; Log.i("pmday", "lock open") }
    private fun phoneAsk(title: String = Clock.say(this, "Buka ProMyDay", "Unlock ProMyDay"), ok: () -> Unit) { if (asking) return; if (!phoneLock()) return ok(); asking = true
        fun end() { asking = false; tried = SystemClock.elapsedRealtime() }
        try { BiometricPrompt(this, { main.post(it) }, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) { end(); ok() }
                override fun onAuthenticationError(n: Int, t: CharSequence) { end(); Log.i("pmday", "lock error $n"); if (n == BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL) ok() } })
            .authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(title).setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL).build())
        } catch (e: Exception) { Log.e("pmday", "lock", e); end() } }
    override fun onPause() { super.onPause(); if (!sharing) w.onPause(); compass.stop(); if (play != null) { hush(); js("onHush()") } }

    /* qibla compass: degrees from true north for the way the top of the phone points. Runs only while that page is open */
    private val compass = object : android.hardware.SensorEventListener {
        private val sm by lazy { getSystemService(android.hardware.SensorManager::class.java) }
        private var on = false; private var decl = 0f; private var last = 0L; private var acc = 3; private var ut = 0f
        private var g: FloatArray? = null; private var m: FloatArray? = null; private var x = 0.0; private var y = 0.0
        private fun s(t: Int) = sm.getDefaultSensor(t)
        private fun turn() = s(android.hardware.Sensor.TYPE_ROTATION_VECTOR).takeIf { s(android.hardware.Sensor.TYPE_GYROSCOPE) != null }
        fun can() = s(android.hardware.Sensor.TYPE_MAGNETIC_FIELD) != null && s(android.hardware.Sensor.TYPE_ACCELEROMETER) != null
        fun start(la: Float, lo: Float) { if (on || !can()) return; on = true; x = 0.0; y = 0.0; g = null; m = null
            decl = android.hardware.GeomagneticField(la, lo, 30f, System.currentTimeMillis()).declination
            listOfNotNull(turn(), s(android.hardware.Sensor.TYPE_MAGNETIC_FIELD), s(android.hardware.Sensor.TYPE_ACCELEROMETER).takeIf { turn() == null }).forEach { sm.registerListener(this, it, 40_000) } }
        fun stop() { if (on) { on = false; sm.unregisterListener(this) } }
        override fun onAccuracyChanged(q: android.hardware.Sensor, a: Int) { if (q.type == android.hardware.Sensor.TYPE_MAGNETIC_FIELD) acc = a }
        private fun mix(o: FloatArray?, v: FloatArray) = FloatArray(3) { if (o == null) v[it] else o[it] + 0.2f * (v[it] - o[it]) }
        override fun onSensorChanged(e: android.hardware.SensorEvent) { val rm = FloatArray(9); val v = e.values
            when (e.sensor.type) {
                android.hardware.Sensor.TYPE_ROTATION_VECTOR -> android.hardware.SensorManager.getRotationMatrixFromVector(rm, v)
                android.hardware.Sensor.TYPE_MAGNETIC_FIELD -> { ut = Math.sqrt((v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).toDouble()).toFloat(); m = mix(m, v); return }
                else -> { g = mix(g, v); if (m == null || !android.hardware.SensorManager.getRotationMatrix(rm, null, g, m)) return } }
            /* flat: where the top edge points. Held up like a mirror: where the back points */
            val up = Math.abs(rm[7]) > 0.82f; val e0 = (if (up) -rm[2] else rm[1]).toDouble(); val n0 = (if (up) -rm[5] else rm[4]).toDouble(); val h = Math.hypot(e0, n0); if (h < 0.05) return
            x += 0.3 * (e0 / h - x); y += 0.3 * (n0 / h - y)
            val t = SystemClock.elapsedRealtime(); if (t - last < 60) return; last = t
            js("onKompas&&onKompas(${"%.1f".format(java.util.Locale.US, (Math.toDegrees(Math.atan2(x, y)) + decl + 720) % 360)},$acc,${ut.toInt()})") }
    }
    override fun onDestroy() { if (!::w.isInitialized) return super.onDestroy(); if (inst == this) inst = null; wf.stop(); tv.stop(); works.clear(); share(false); File(cacheDir, "cam").deleteRecursively(); w.destroy(); super.onDestroy() }

    /* what the screens may ask the phone to do; only our own page inside the app can reach it */
    inner class Native {
        private val c: Context get() = applicationContext
        @JavascriptInterface fun plan(j: String) { try { Plan.save(c, j); Clock.next(c) } catch (e: Exception) { Log.e("pmday", "plan", e) } }
        @JavascriptInterface fun test(t: String) = Clock.snooze(c, t, 10_000)
        @JavascriptInterface fun status(): String { val nm = getSystemService(NotificationManager::class.java)
            return JSONObject().put("notif", nm.areNotificationsEnabled()).put("exact", Clock.exact(c)).put("full", Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent())
                .put("battery", getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)).put("auto", pages[Build.MANUFACTURER.lowercase()] == null || Plan.p(c).getBoolean("auto", false))
                .put("pin", android.appwidget.AppWidgetManager.getInstance(c).isRequestPinAppWidgetSupported).put("ver", packageManager.getPackageInfo(packageName, 0).versionName).toString() }
        @SuppressLint("BatteryLife")
        @JavascriptInterface fun fix(k: String) { main.post { val me = Uri.parse("package:$packageName"); fun go(i: Intent) = try { startActivity(i); true } catch (e: Exception) { false }
            when (k) {
                "notif" -> if (Build.VERSION.SDK_INT >= 33 && !Plan.p(c).getBoolean("asked", false)) { Plan.p(c).edit().putBoolean("asked", true).apply(); askNotif.launch(Manifest.permission.POST_NOTIFICATIONS) }
                    else if (!getSystemService(NotificationManager::class.java).areNotificationsEnabled()) go(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                "exact" -> if (Build.VERSION.SDK_INT >= 31) go(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, me))
                "full" -> if (Build.VERSION.SDK_INT >= 34) go(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, me))
                "battery" -> go(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, me)) || go(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                "auto" -> { Plan.p(c).edit().putBoolean("auto", true).apply(); (pages[Build.MANUFACTURER.lowercase()] ?: emptyList()).any { go(Intent().setComponent(ComponentName.unflattenFromString(it))) } || go(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, me)) }
            } } }
        /* rough position only (about 2 km), only while the app is open. The page finds the district itself: nothing is sent out */
        @JavascriptInterface fun loc(ask: Boolean) { main.post { when {
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED -> find()
            ask -> askLoc.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            else -> js("onLoc('no',0,0)") } } }
        /* nearest shops: the exact place when that is allowed (asked once), otherwise the rough one; nothing leaves the phone */
        @JavascriptInterface fun near(ask: Boolean) { main.post { when { checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED -> find("onNear")
            ask -> askNear.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED -> find("onNear")
            else -> js("onNear('no',0,0,0)") } } }
        @SuppressLint("MissingPermission") fun find(cb: String = "onLoc") { val lm = getSystemService(LocationManager::class.java)
            if (!LocationManagerCompat.isLocationEnabled(lm)) return js("$cb('off',0,0,0)").let {}
            val ps = listOf("fused", "network", "gps").filter { p -> (p != "gps" || Build.VERSION.SDK_INT >= 31) && try { p in lm.allProviders && lm.isProviderEnabled(p) } catch (e: Exception) { false } }
            fun send(l: Location) { Log.i("pmday", "loc ok ${l.provider}"); js("$cb('ok',${l.latitude},${l.longitude},${l.accuracy.toInt()})") }
            fun last(maxMs: Long) = ps.mapNotNull { try { lm.getLastKnownLocation(it) } catch (e: Exception) { null } }.filter { System.currentTimeMillis() - it.time < maxMs }.maxByOrNull { it.time }
            last(if (cb == "onNear") 120_000L else 20 * 60_000L)?.let { return send(it) }
            var done = false; var left = ps.size; val stop = CancellationSignal()
            fun end(l: Location?) { if (done) return; if (l != null) { done = true; stop.cancel(); send(l) } else if (--left <= 0) { done = true; last(24 * 3600_000L)?.let { send(it) } ?: js("$cb('none',0,0,0)") } }
            if (ps.isEmpty()) { left = 1; return end(null) }
            for (p in ps) try { LocationManagerCompat.getCurrentLocation(lm, p, stop, { main.post(it) }) { end(it) } } catch (e: Exception) { Log.e("pmday", "loc $p", e); end(null) }
            main.postDelayed({ if (!done) { left = 1; end(null); stop.cancel() } }, 20_000) }
        @JavascriptInterface fun box(j: String) { Box.save(c, j); BoxActivity.ready(c) }
        @JavascriptInterface fun boxOn() = BoxActivity.pinned(c)
        @JavascriptInterface fun boxUsed() = Box.take(c)
        @JavascriptInterface fun boxPin() = BoxActivity.pin(c)
        @JavascriptInterface fun pin() { main.post { android.appwidget.AppWidgetManager.getInstance(c).requestPinAppWidget(ComponentName(c, Widget::class.java), null, null) } }
        @JavascriptInterface fun takeDone() = Plan.takeDone(c)

        @JavascriptInterface fun songName(k: String) = Song.name(c, k)
        @JavascriptInterface fun songDel(k: String) = Song.del(c, k)
        @JavascriptInterface fun songMove(a: String, b: String) = Song.move(c, a, b)
        @JavascriptInterface fun songKeep(ids: String) = Song.keep(c, ids.split(",").toSet())
        @JavascriptInterface fun songGet(k: String, tone: Boolean) { main.post { hush(); songKey = k; try { songPick.launch(if (tone) Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER).putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_ALL).putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false).putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false)
            else Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/*", "application/ogg", "application/octet-stream"))) } catch (e: Exception) { songKey = ""; js("onSong(false)") } } }
        @JavascriptInterface fun songPlay(k: String) { main.post { hush(); val f = Song.pick(c, k); try { play = android.media.MediaPlayer().apply { setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(if (k == "tv") android.media.AudioAttributes.USAGE_MEDIA else android.media.AudioAttributes.USAGE_ALARM).build())
            if (f != null) setDataSource(f.path) else setDataSource(c, android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)); setOnCompletionListener { hush(); js("onHush()") }; prepare(); start() } } catch (e: Exception) { hush(); js("onHush()") } } }
        @JavascriptInterface fun isHome() = this@MainActivity.isHome()
        @JavascriptInterface fun home(on: Boolean) { main.post { if (on) homeOn() else homeOff() } }
        @JavascriptInterface fun apps() { Thread { val a = org.json.JSONArray(); try { val seen = HashSet<String>(); for (i in launchers()) { val p = i.activityInfo.packageName; if (!seen.add(p)) continue; val x = i.activityInfo.applicationInfo
            a.put(org.json.JSONObject().put("p", p).put("n", i.loadLabel(packageManager).toString().take(40)).put("c", x.category).put("s", if (x.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0) 1 else 0)) } } catch (e: Exception) { Log.i("pmday", "apps ${e.javaClass.simpleName}") }; js("onApps($a)") }.start() }
        @JavascriptInterface fun appOpen(p: String): Boolean = try { startActivity(packageManager.getLaunchIntentForPackage(p)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (e: Exception) { false }
        @JavascriptInterface fun appInfo(p: String) { try { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$p"))) } catch (e: Exception) {} }
        @JavascriptInterface fun site() { main.post { startActivity(Intent(c, SiteActivity::class.java)) } }
        @JavascriptInterface fun songStop() { main.post { hush() } }
        @JavascriptInterface fun pics(): String = synchronized(came) { JSONArray(came).toString().also { came.clear() } }
        @JavascriptInterface fun picsFrom(): String? = synchronized(came) { from.also { from = null } }
        @JavascriptInterface fun picsDel(l: String) { inQ.execute { l.split(",").forEach { n -> if (n.isNotEmpty() && n.all { it.isDigit() }) File(inDir, n).delete() } } }
        @JavascriptInterface fun inbox(): String { val t = inbox; inbox = ""; return t }
        @JavascriptInterface fun share(t: String) { main.post { try { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t), null)) } catch (e: Exception) { Log.e("pmday", "share", e) } } }
        /* find places nearby in the phone's own map app (free, nothing is fetched by this app) */
        @JavascriptInterface fun map(q: String, la: String, lo: String, z: Int) { main.post { val t = Uri.encode(q.take(80)); val here = la.toDoubleOrNull() != null && lo.toDoubleOrNull() != null
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${if (here) "$la,$lo" else "0,0"}?z=${z.coerceIn(8, 18)}&q=$t"))) }
            catch (e: Exception) { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/$t" + if (here) "/@$la,$lo,${z}z" else ""))) } catch (e: Exception) { Log.e("pmday", "map", e) } } } }
        @JavascriptInterface fun compassCan() = compass.can()
        @JavascriptInterface fun compassOn(la: Double, lo: Double) { main.post { compass.start(la.toFloat(), lo.toFloat()) } }
        @JavascriptInterface fun compassOff() { main.post { compass.stop() } }
        @JavascriptInterface fun buzz() { main.post { w.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) } }

        /* the lock turns itself on after the first setup; turning it off asks for the phone's lock first */
        @JavascriptInterface fun canLock() = phoneLock()
        /* a locked photo album: the phone's own fingerprint, face or PIN, every time */
        @JavascriptInterface fun ask(t: String) { main.post { phoneAsk(t.take(40)) { Log.i("pmday", "ask ok"); js("onAsk()") } } }
        @JavascriptInterface fun tvLit(on: Boolean) { main.post { tvLit = on; lights() } }
        @JavascriptInterface fun lockInit() { main.post { if (!Plan.p(c).contains("lock")) { Plan.p(c).edit().putBoolean("lock", true).apply(); hide(false) } } }
        @JavascriptInterface fun lockHas() = Plan.p(c).getBoolean("lock", false)
        @JavascriptInterface fun lockCan() = phoneLock()
        @JavascriptInterface fun lockSet(on: Boolean) { main.post { phoneAsk { Plan.p(c).edit().putBoolean("lock", on).apply(); hide(false); js("onLock()") } } }

        /* automatic backup: already locked by the page. One copy inside the app (Android's own Google backup may keep it), one at the chosen place */
        @JavascriptInterface fun autoPick(name: String) { main.post { try { autoTo.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE, name).addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)) } catch (e: Exception) { js("onPick(false)") } } }
        @JavascriptInterface fun auto(t: String) { Thread { val ok = try { val b = t.toByteArray(); val tmp = File(filesDir, "auto.tmp"); tmp.writeBytes(b); tmp.renameTo(File(filesDir, "auto.pmd"))
            contentResolver.openOutputStream(Uri.parse(Plan.p(c).getString("auto_uri", "")), "wt")!!.use { it.write(b) }; true } catch (e: Exception) { Log.e("pmday", "auto", e); false }; js("onAuto($ok)") }.start() }
        @JavascriptInterface fun found(): String = try { File(filesDir, "auto.pmd").readText() } catch (e: Exception) { "" }

        /* fingerprint: the main password is kept encrypted by a key that only opens after a real fingerprint or face check */
        private val ks get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        private fun cipher() = Cipher.getInstance("AES/GCM/NoPadding")
        @JavascriptInterface fun bioCan() = BiometricManager.from(c).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
        @JavascriptInterface fun bioHas() = Plan.p(c).contains("bio") && bioCan()
        @JavascriptInterface fun bioClear() { Plan.p(c).edit().remove("bio").apply(); try { ks.deleteEntry("pmd") } catch (e: Exception) {} }
        private fun ask(cp: Cipher, ok: (Cipher) -> Unit, no: () -> Unit) = main.post { try {
            BiometricPrompt(this@MainActivity, mainExecutor2, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) { try { ok(r.cryptoObject!!.cipher!!) } catch (e: Exception) { no() } }
                override fun onAuthenticationError(n: Int, s: CharSequence) = no() })
                .authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(Clock.say(c, "Buka Simpanan", "Open vault")).setNegativeButtonText(Clock.say(c, "Guna password", "Use password")).setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG).build(), BiometricPrompt.CryptoObject(cp))
        } catch (e: Exception) { Log.e("pmday", "bio", e); no() } }
        private val mainExecutor2 = java.util.concurrent.Executor { main.post(it) }
        @JavascriptInterface fun bioSave(p: String) { try {
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(KeyGenParameterSpec.Builder("pmd", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).setUserAuthenticationRequired(true).setInvalidatedByBiometricEnrollment(true).build()) }.generateKey()
            val cp = cipher().apply { init(Cipher.ENCRYPT_MODE, ks.getKey("pmd", null) as SecretKey) }
            ask(cp, { val e = it.doFinal(p.toByteArray()); Plan.p(c).edit().putString("bio", Base64.encodeToString(it.iv, 2) + ":" + Base64.encodeToString(e, 2)).commit(); js("onBioSet(true)") }, { bioClear(); js("onBioSet(false)") })
        } catch (e: Exception) { Log.e("pmday", "bioSave", e); bioClear(); js("onBioSet(false)") } }
        @JavascriptInterface fun bioGet() { try { val (iv, e) = Plan.p(c).getString("bio", "")!!.split(":").map { Base64.decode(it, 2) }
            val cp = cipher().apply { init(Cipher.DECRYPT_MODE, ks.getKey("pmd", null) as SecretKey, GCMParameterSpec(128, iv)) }
            ask(cp, { js("onBio(${JSONObject.quote(it.doFinal(e).decodeToString())})") }, { js("onBio('')") })
        } catch (e: Exception) { bioClear(); js("onBio('')") } }   // fingerprints on the phone were changed: the password is needed again
        @JavascriptInterface fun save(name: String, data: String) { main.post { saving = data; try { create.launch(name) } catch (e: Exception) { js("onSaved(false)") } } }
        @JavascriptInterface fun copy(t: String, secret: Boolean) { main.post { val d = ClipData.newPlainText("ProMyDay", t)
            if (secret) d.description.extras = PersistableBundle().apply { putBoolean(if (Build.VERSION.SDK_INT >= 33) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true) }
            getSystemService(ClipboardManager::class.java).setPrimaryClip(d) } }
        @JavascriptInterface fun secure(on: Boolean) { main.post { if (on) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) } }
        @JavascriptInterface fun bar(rgb: String) { Regex("(\\d+),(\\d+),(\\d+)").find(rgb)?.destructured?.let { (r, g, b) -> main.post { barColor = Color.rgb(r.toInt(), g.toInt(), b.toInt()); tint() } } }
        @JavascriptInterface fun get(id: Int, url: String) { Thread { val t = try { val u = Uri.parse(url); require(u.scheme == "https" && u.host in setOf("api.data.gov.my", "raw.githubusercontent.com", "cdn.jsdelivr.net", "aviationweather.gov")); open(url).inputStream.use { it.readBytes().decodeToString() } } catch (e: Exception) { "" }
            js("onGet($id,${JSONObject.quote(t)})") }.start() }

        /* photo of a paper note -> lines of text, top to bottom. The model is inside the app: nothing is sent anywhere. */
        /* PDF pages drawn by Android itself, one at a time. The file is removed as soon as it is open, so nothing stays behind */
        @JavascriptInterface fun pdfOpen(id: Int, b64: String) { pdfQ.execute { shut(); val f = File(cacheDir, "view.pdf"); var fd: android.os.ParcelFileDescriptor? = null
            val n = try { f.writeBytes(Base64.decode(b64, Base64.DEFAULT)); fd = android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY); pdf = android.graphics.pdf.PdfRenderer(fd); pdf!!.pageCount }
                catch (e: SecurityException) { try { fd?.close() } catch (x: Exception) {}; -2 } catch (e: Throwable) { Log.e("pmday", "pdf", e); try { fd?.close() } catch (x: Exception) {}; -1 }
            f.delete(); js("onPdfN($id,$n)") } }
        @JavascriptInterface fun pdfPage(id: Int, i: Int, width: Int) { pdfQ.execute { val u = try { pdf!!.openPage(i).use { p -> val wd = width.coerceIn(200, 1600); val h = (wd.toLong() * p.height / p.width).toInt().coerceIn(50, 5000)
                val b = android.graphics.Bitmap.createBitmap(wd, h, android.graphics.Bitmap.Config.ARGB_8888); b.eraseColor(Color.WHITE); p.render(b, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                val o = java.io.ByteArrayOutputStream(); b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, o); b.recycle(); "data:image/jpeg;base64," + Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP) } } catch (e: Throwable) { "" }
            js("onPdfP($id,$i,'$u')") } }
        @JavascriptInterface fun pdfShut() { pdfQ.execute { shut() } }
        private fun shut() { try { pdf?.close() } catch (e: Exception) {}; pdf = null }
        @JavascriptInterface fun pdfShare(name: String, b64: String) { pdfQ.execute { try { val d = File(cacheDir, "share").apply { deleteRecursively(); mkdirs() }; val f = File(d, name.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().ifEmpty { "dokumen" }.take(40) + ".pdf"); f.writeBytes(Base64.decode(b64, Base64.DEFAULT))
                val u = FileProvider.getUriForFile(c, "$packageName.files", f); main.post { try { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri("", u) }, null).putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/pdf").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)))) } catch (e: Exception) { Log.e("pmday", "share", e) } } } catch (e: Exception) { Log.e("pmday", "share", e) } } }
        private fun clean(n: String) = n.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().ifEmpty { "Kenangan" }.take(50)
        @JavascriptInterface fun camNext() { camOnly = true }
        @JavascriptInterface fun fixGo(j: String) { try { findDates(j) } catch (e: Exception) { Log.e("pmday", "fix", e); js("onFixE&&onFixE()") } }
        @JavascriptInterface fun fixHit(k: String) { aims.remove(k) }
        @JavascriptInterface fun fixAck() { fixRoom.release() }
        @JavascriptInterface fun fixStop() { fixNo.incrementAndGet(); aims.clear(); fixing = false; main.post { lights() } }
        @JavascriptInterface fun galOk() = galState()
        @JavascriptInterface fun galAsk() { main.post { galT = SystemClock.elapsedRealtime(); askGal.launch(if (Build.VERSION.SDK_INT >= 34) arrayOf(galPerm, "android.permission.READ_MEDIA_VISUAL_USER_SELECTED") else arrayOf(galPerm)) } }
        /* folders: everything first, then each folder with its newest photo and how many it holds, newest folder first */
        @JavascriptInterface fun galDirs() { galQ.execute { try { val m = LinkedHashMap<String, Array<Any>>(); var all = 0; var first = 0L
            contentResolver.query(galUri, arrayOf("_id", "bucket_id", "bucket_display_name"), null, null, "date_added DESC, _id DESC")?.use { q -> while (q.moveToNext()) { if (all++ == 0) first = q.getLong(0); val k = q.getString(1) ?: continue; val e = m[k]; if (e == null) m[k] = arrayOf(q.getString(2) ?: "0", q.getLong(0), 1) else e[2] = (e[2] as Int) + 1 } }
            val a = JSONArray().put(JSONObject().put("b", "").put("n", "").put("c", first).put("k", all)); m.forEach { (k, e) -> a.put(JSONObject().put("b", k).put("n", e[0]).put("c", e[1]).put("k", e[2])) }
            js("onGalDirs($a)") } catch (e: Exception) { Log.e("pmday", "folders", e) } } }
        /* each photo: id, when it came to this phone, when it was taken */
        @JavascriptInterface fun galPage(b: String, from: Int, n: Int, key: Int) { galQ.execute { val a = JSONArray(); try { val sel = if (b.isEmpty()) null else "bucket_id = ?"; val arg = if (b.isEmpty()) null else arrayOf(b); val sort = "date_added DESC, _id DESC"
            (if (Build.VERSION.SDK_INT >= 30) contentResolver.query(galUri, galCol, Bundle().apply { putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, sel); putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arg); putString(android.content.ContentResolver.QUERY_ARG_SQL_SORT_ORDER, sort); putInt(android.content.ContentResolver.QUERY_ARG_LIMIT, n); putInt(android.content.ContentResolver.QUERY_ARG_OFFSET, from) }, null)
                else contentResolver.query(galUri, galCol, sel, arg, "$sort LIMIT $n OFFSET $from"))?.use { q -> while (q.moveToNext()) { val add = q.getLong(1) * 1000; a.put(JSONArray().put(q.getLong(0).toString()).put(add).put(shotAt(q.getLong(2), q.getString(3) ?: "", q.getLong(4) * 1000, add))) } } } catch (e: Exception) { Log.e("pmday", "photos", e) }; js("onGal($a,$key)") } }
        /* memories: a copy in the phone's own gallery (Pictures/ProMyDay/<album>), which stays when the app is removed */
        @JavascriptInterface fun wfHost(direct: Boolean) { main.post { share(true); if (!direct && wf.lan()) wf.host(false) else if (has(wfPerm[0])) wf.host(true) else askWf.launch(wfPerm) } }
        @JavascriptInterface fun tvOn(j: String) { main.post { share(true, "tv"); tv.start(j) } }
        @JavascriptInterface fun tvScr() = true
        @JavascriptInterface fun tvLog() = tv.log()
        @JavascriptInterface fun tvAlb(j: String) = tv.album(j)
        @JavascriptInterface fun tvOff() { main.post { share(false, "tv"); tv.stop() } }
        @JavascriptInterface fun tvCast(k: String) = tv.cast(k)
        @JavascriptInterface fun tvCmd(k: String) = tv.cmd(k)
        @JavascriptInterface fun tvPut(r: Int, b64: String) = tv.put(r, b64)
        @JavascriptInterface fun wfPut(r: Int, b64: String) = wf.put(r, b64)
        @JavascriptInterface fun wfJoin(j: String) { main.post { share(true); if (Build.VERSION.SDK_INT >= 29 && j.contains("\"d\":") && !has(wfPerm[0])) { wfQ = j; askWj.launch(wfPerm) } else wf.join(j) } }
        @JavascriptInterface fun wfStop() { main.post { share(false); wfQ = ""; wf.stop() } }
        @JavascriptInterface fun galCan() = Build.VERSION.SDK_INT >= 29
        @JavascriptInterface fun gal(album: String, name: String, b64: String): Boolean { if (Build.VERSION.SDK_INT < 29) return false; var u: Uri? = null
            return try { val v = android.content.ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, clean(name) + ".jpg"); put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg"); put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/ProMyDay/" + clean(album)); put(MediaStore.MediaColumns.IS_PENDING, 1) }
                u = contentResolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v)!!; contentResolver.openOutputStream(u)!!.use { it.write(Base64.decode(b64, Base64.DEFAULT)) }
                contentResolver.update(u, android.content.ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null); true
            } catch (e: Exception) { Log.e("pmday", "gallery", e); u?.let { try { contentResolver.delete(it, null, null) } catch (e: Exception) {} }; false } }
        @JavascriptInterface fun imgShare(name: String, b64: String) { pdfQ.execute { try { val d = File(cacheDir, "share").apply { deleteRecursively(); mkdirs() }; val f = File(d, clean(name) + ".jpg"); f.writeBytes(Base64.decode(b64, Base64.DEFAULT))
                val u = FileProvider.getUriForFile(c, "$packageName.files", f); main.post { try { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri("", u) }, null)) } catch (e: Exception) { Log.e("pmday", "share", e) } } } catch (e: Exception) { Log.e("pmday", "share", e) } } }
        private fun bmp(b64: String) = Base64.decode(b64, Base64.DEFAULT).let { InputImage.fromBitmap(BitmapFactory.decodeByteArray(it, 0, it.size), 0) }
        private fun lines(im: InputImage, ok: (JSONArray) -> Unit) { val r = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            r.process(im).addOnCompleteListener { t -> val out = JSONArray()
                if (t.isSuccessful) { val l = t.result.textBlocks.flatMap { it.lines }.filter { it.boundingBox != null }.sortedBy { it.boundingBox!!.centerY() }; val rows = mutableListOf<MutableList<com.google.mlkit.vision.text.Text.Line>>()
                    for (x in l) { val last = rows.lastOrNull(); if (last != null && x.boundingBox!!.centerY() - last.first().boundingBox!!.centerY() < last.first().boundingBox!!.height() * 0.6) last.add(x) else rows.add(mutableListOf(x)) }
                    rows.forEach { r1 -> out.put(r1.sortedBy { it.boundingBox!!.left }.joinToString("   ") { it.text }) } }
                r.close(); ok(out) } }
        @JavascriptInterface fun ocr(b64: String) { try { lines(bmp(b64)) { js("onOcr(${JSONObject.quote(it.toString())})") } } catch (e: Exception) { js("onOcr('[]')") } }
        /* photo of a thing -> what it looks like (English labels, best first) and any writing on it; also done inside the phone */
        @JavascriptInterface fun look(id: Int, b64: String) { val none = "onLook($id,'{\"l\":[],\"t\":[]}')"; try { val im = bmp(b64); val g = ImageLabeling.getClient(ImageLabelerOptions.Builder().setConfidenceThreshold(0.5f).build())
            g.process(im).addOnCompleteListener { t -> val ls = JSONArray(); if (t.isSuccessful) t.result.sortedByDescending { it.confidence }.forEach { ls.put(it.text) }; g.close(); Log.i("pmday", "labels $ls")
                try { lines(im) { js("onLook($id,${JSONObject.quote(JSONObject().put("l", ls).put("t", it).toString())})") } } catch (e: Exception) { js(none) } } } catch (e: Exception) { js(none) } }

        /* new version from the Releases page: checked, then Android's own install screen */
        private fun open(u: String) = (URL(u).openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 20000; useCaches = false }
        private fun feed() = JSONObject(open(FEED + "version.json").inputStream.use { it.readBytes().decodeToString() })
        @JavascriptInterface fun upd() = upd(false)
        @JavascriptInterface fun updQ() = upd(true)
        private val apk get() = File(File(cacheDir, "update").apply { mkdirs() }, "ProMyDay.apk")
        private fun sum(f: File) = MessageDigest.getInstance("SHA-256").let { md -> f.inputStream().use { i -> val b = ByteArray(65536); while (true) { val r = i.read(b); if (r < 0) break; md.update(b, 0, r) } }; md.digest().joinToString("") { "%02x".format(it) } }
        fun upd(quiet: Boolean) { Thread { var v = ""; val r = try { val j = feed(); v = "0.1." + j.getInt("code"); if (j.getInt("code") > @Suppress("DEPRECATION") packageManager.getPackageInfo(packageName, 0).versionCode) "new" else "none" } catch (e: Exception) { "fail" }
            if (r == "none") apk.delete()
            if (r == "new" || !quiet) js("onUpd('$r','$v')") else if (r == "fail") js("onUpd('qf','')") }.start() }
        /* a file that is already here and whole is not downloaded again (e.g. after "allow this source") */
        @JavascriptInterface fun updGo() { Thread { try { val j = feed(); val f = apk; val want = j.getString("sha256")
            if (!f.exists() || sum(f) != want) { val con = open(FEED + j.getString("file")); val total = con.contentLengthLong; var got = 0L; var last = 0
                con.inputStream.use { i -> f.outputStream().use { o -> val b = ByteArray(65536); while (true) { val r = i.read(b); if (r < 0) break; o.write(b, 0, r); got += r; val p = if (total > 0) (got * 100 / total).toInt() else 0; if (p >= last + 2) { last = p; js("onUpd('p',$p)") } } } }
                check(sum(f) == want) }
            Log.i("pmday", "update file ready ${f.length()}"); js("onUpd('ok','')")
            main.post { try { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(FileProvider.getUriForFile(c, "$packageName.files", f), "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } catch (e: Exception) { js("onUpd('fail','')") } }
        } catch (e: Exception) { js("onUpd('fail','')") } }.start() }
    }

    companion object {
        var inst: MainActivity? = null
        const val HOST = "appassets.androidplatform.net"
        const val FEED = "https://github.com/alemmaxx/ProMyDay/releases/latest/download/"
        /* some makers keep their own autostart switch */
        private val coloros = listOf("com.coloros.safecenter/com.coloros.safecenter.startupapp.StartupAppListActivity", "com.coloros.safecenter/com.coloros.safecenter.permission.startup.StartupAppListActivity")
        private val pages = mapOf("vivo" to listOf("com.vivo.permissionmanager/com.vivo.permissionmanager.activity.BgStartUpManagerActivity", "com.iqoo.secure/com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
            "xiaomi" to listOf("com.miui.securitycenter/com.miui.permcenter.autostart.AutoStartManagementActivity"), "redmi" to listOf("com.miui.securitycenter/com.miui.permcenter.autostart.AutoStartManagementActivity"),
            "oppo" to coloros, "realme" to coloros, "oneplus" to coloros,
            "huawei" to listOf("com.huawei.systemmanager/com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            "honor" to listOf("com.hihonor.systemmanager/com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"))
    }
}
