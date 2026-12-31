package com.promyday.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.net.SocketFactory

/* A memory album from one phone to another over WiFi, without the internet.
   The sender shows a QR with its address and a one-time key; every request and answer is AES-GCM with that key,
   so only the phone that scanned the QR can ask, and others on the same WiFi cannot read it.
   Same WiFi: straight to the address. Otherwise the sender opens a WiFi Direct group (the other phone joins by itself, with
   no search window from Android), or, where that is not possible, a small hotspot of its own (local only, no internet). */
@SuppressLint("MissingPermission")
class WifiShare(private val c: Context, private val js: (String) -> Unit) {
    private val cm = c.getSystemService(ConnectivityManager::class.java)
    private val wm = c.applicationContext.getSystemService(WifiManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val rnd = SecureRandom()
    private val gen = AtomicInteger()          // every stop makes older work stale
    private var srv: ServerSocket? = null
    private var hot: WifiManager.LocalOnlyHotspotReservation? = null
    private val wait = ConcurrentHashMap<Int, ArrayBlockingQueue<ByteArray>>()
    private val no = AtomicInteger()
    private var cb: ConnectivityManager.NetworkCallback? = null
    private class Peer(val f: SocketFactory, val host: String, val port: Int, val key: ByteArray)
    @Volatile private var peer: Peer? = null

    private val pm = if (Build.VERSION.SDK_INT >= 29 && c.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)) c.getSystemService(WifiP2pManager::class.java) else null
    private val ch by lazy { try { pm?.initialize(c.applicationContext, Looper.getMainLooper(), null) } catch (e: Exception) { null } }
    @Volatile private var dir = false          // a WiFi Direct group of ours may be open
    private fun act(f: (Boolean) -> Unit) = object : WifiP2pManager.ActionListener { override fun onSuccess() = f(true); override fun onFailure(r: Int) { Log.i("pmday", "wf p2p fail $r"); f(false) } }
    private fun leave(then: () -> Unit = {}) { val p = pm; val h = ch; dir = false; if (p == null || h == null) return then()
        try { p.cancelConnect(h, act { try { p.removeGroup(h, act { then() }) } catch (e: Exception) { then() } }) } catch (e: Exception) { then() } }

    private fun say(k: String, v: String = "\"\"") = js("onWf('$k',$v)")
    private fun err(g: Int, k: String) { if (g == gen.get()) { Log.i("pmday", "wf err $k"); say("err", "'$k'") } }
    private fun seal(key: ByteArray, b: ByteArray, aad: ByteArray): ByteArray { val iv = ByteArray(12).also { rnd.nextBytes(it) }
        return iv + Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)); updateAAD(aad); doFinal(b) } }
    private fun open(key: ByteArray, b: ByteArray, aad: ByteArray): ByteArray = Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, b, 0, 12)); updateAAD(aad); doFinal(b, 12, b.size - 12) }
    private val ask = "q".toByteArray()

    /* our own addresses on WiFi or hotspot, never the mobile data one */
    private fun ips(): List<String> = try { NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && Regex("^(wlan|swlan|ap|wifi|softap|eth|wl).*").matches(it.name) }
        .flatMap { it.inetAddresses.toList() }.filter { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }.mapNotNull { it.hostAddress } } catch (e: Exception) { emptyList() }

    fun stop() { gen.incrementAndGet(); try { srv?.close() } catch (e: Exception) {}; srv = null; try { hot?.close() } catch (e: Exception) {}; hot = null; peer = null
        cb?.let { try { cm.unregisterNetworkCallback(it) } catch (e: Exception) {} }; cb = null; if (dir) leave(); wait.values.forEach { it.offer(ByteArray(0)) } }

    /* ---- the phone that sends ---- */
    fun lan() = ips().isNotEmpty()
    fun host(direct: Boolean) { stop(); val g = gen.get()
        val s: ServerSocket; val key = ByteArray(16).also { rnd.nextBytes(it) }
        try { s = ServerSocket(0) } catch (e: Exception) { return err(g, "hot") }
        srv = s
        Thread { val pool = Executors.newFixedThreadPool(4); try { while (true) { val k = s.accept(); pool.execute { try { serve(k, key) } catch (e: Exception) { Log.i("pmday", "wf serve ${e.javaClass.simpleName}") } } } } catch (e: Exception) {}; pool.shutdown() }.start()
        fun ready(h: List<String>, ssid: String, pass: String, wpa3: Boolean, freq: Int = -1) { if (g != gen.get()) return
            Log.i("pmday", "wf host ${h.size} hot=${ssid.isNotEmpty()} direct=$freq")
            say("host", JSONObject().put("p", s.localPort).put("k", Base64.encodeToString(key, Base64.NO_WRAP)).put("h", JSONArray(h.take(4))).apply { if (ssid.isNotEmpty()) { put("s", ssid); put("w", pass); if (wpa3) put("t", 3); if (freq >= 0) put("d", freq) } }.toString()) }
        val before = ips()
        if (!direct) return ready(before, "", "", false)
        if (pm != null && ch != null && wm.isWifiEnabled) group(g, 0) { n, w, f -> if (n == null) hotspot(g, before, ::ready) else ready(listOf("192.168.49.1") + before, n, w, false, f) }
        else hotspot(g, before, ::ready) }

    /* WiFi Direct: we own the group, with a name and password that only the QR tells. 2.4 GHz first, every phone can hear it */
    private fun group(g: Int, n: Int, done: (String?, String, Int) -> Unit) { if (Build.VERSION.SDK_INT < 29) return done(null, "", 0)
        val p = pm!!; val h = ch!!; val ab = "abcdefghjkmnpqrstuvwxyz23456789"; fun rs(k: Int) = String(CharArray(k) { ab[rnd.nextInt(ab.length)] })
        val name = "DIRECT-${rs(2)}-ProMyDay-${rs(3)}"; val pass = rs(12)
        fun next() { if (g != gen.get()) return; if (n < 1) group(g, n + 1, done) else leave { done(null, "", 0) } }
        leave { main.postDelayed({ if (g == gen.get()) try { dir = true
            val cf = WifiP2pConfig.Builder().setNetworkName(name).setPassphrase(pass).setGroupOperatingBand(if (n == 0) WifiP2pConfig.GROUP_OWNER_BAND_2GHZ else WifiP2pConfig.GROUP_OWNER_BAND_AUTO).build()
            p.createGroup(h, cf, act { ok -> if (g != gen.get()) { if (ok && !dir) leave() } else if (!ok) next() else { var i = 0
                fun look() { if (g != gen.get()) return; try { p.requestGroupInfo(h) { q -> if (g == gen.get()) { if (q != null && q.isGroupOwner && q.networkName == name) done(name, pass, maxOf(0, q.frequency)) else if (++i < 20) main.postDelayed({ look() }, 250) else next() } } } catch (e: Exception) { next() } }
                look() } })
        } catch (e: Exception) { Log.i("pmday", "wf p2p ${e.javaClass.simpleName}"); next() } }, 250) } }

    private fun hotspot(g: Int, before: List<String>, ready: (List<String>, String, String, Boolean, Int) -> Unit) {
        try { wm.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
            @Suppress("DEPRECATION") override fun onStarted(r: WifiManager.LocalOnlyHotspotReservation) { if (g != gen.get()) return r.close(); hot = r
                var ssid = ""; var pass = ""; var w3 = false
                if (Build.VERSION.SDK_INT >= 30) r.softApConfiguration.let { ssid = it.ssid ?: ""; pass = it.passphrase ?: ""; w3 = it.securityType == android.net.wifi.SoftApConfiguration.SECURITY_TYPE_WPA3_SAE }
                else r.wifiConfiguration?.let { ssid = it.SSID ?: ""; pass = it.preSharedKey ?: "" }
                if (ssid.isEmpty()) return err(g, "hot")
                Thread { var n = emptyList<String>(); for (i in 0 until 12) { n = ips().filter { it !in before }; if (n.isNotEmpty()) break; Thread.sleep(250) }; ready(n + ips().filter { it !in n }, ssid, pass, w3, -1) }.start() }
            override fun onStopped() = err(g, "hot")
            override fun onFailed(reason: Int) = err(g, "hot")
        }, main) } catch (e: Exception) { Log.i("pmday", "wf hot ${e.javaClass.simpleName}"); err(g, if (Build.VERSION.SDK_INT < 33 && !androidx.core.location.LocationManagerCompat.isLocationEnabled(c.getSystemService(android.location.LocationManager::class.java))) "loc" else "hot") } }

    private fun serve(k: Socket, key: ByteArray) = k.use { it.soTimeout = 15_000; val i = DataInputStream(it.getInputStream()); val n = i.readInt(); require(n in 45..300)
        val q = open(key, ByteArray(n).also { b -> i.readFully(b) }, ask); val nonce = q.copyOf(16); val id = String(q, 16, q.size - 16); require(Regex("[A-Za-z0-9_]{1,40}").matches(id))
        val r = no.incrementAndGet(); val box = ArrayBlockingQueue<ByteArray>(1); wait[r] = box; js("onWf('req','$id',$r)")
        val b = try { box.poll(30, TimeUnit.SECONDS) ?: ByteArray(0) } finally { wait.remove(r) }
        val o = seal(key, b, nonce); DataOutputStream(it.getOutputStream().buffered(65536)).run { writeInt(o.size); write(o); flush() }; try { it.shutdownOutput(); i.read() } catch (e: Exception) {} }
    fun put(r: Int, b64: String) { wait[r]?.offer(try { Base64.decode(b64, Base64.DEFAULT) } catch (e: Exception) { ByteArray(0) }) }

    /* ---- the phone that receives ---- */
    private fun reach(f: SocketFactory, h: String, p: Int) = try { f.createSocket().use { it.connect(InetSocketAddress(h, p), 1500) }; true } catch (e: Exception) { false }
    private fun race(q: List<Pair<SocketFactory, String>>, p: Int): Pair<SocketFactory, String>? { if (q.isEmpty()) return null
        val win = AtomicReference<Pair<SocketFactory, String>?>(); val l = CountDownLatch(1); val left = AtomicInteger(q.size)
        q.forEach { t -> Thread { if (reach(t.first, t.second, p)) { win.compareAndSet(null, t); l.countDown() }; if (left.decrementAndGet() == 0) l.countDown() }.start() }
        l.await(2, TimeUnit.SECONDS); return win.get() }
    /* join the sender's WiFi Direct group by name and password. null = not within 15 seconds */
    private fun direct(g: Int, ssid: String, pass: String, freq: Int, hs: List<String>, port: Int): String? { if (Build.VERSION.SDK_INT < 29) return null
        val p = pm!!; val h = ch!!; val end = System.currentTimeMillis() + 15_000; val bad = AtomicInteger(); val go = AtomicReference<String?>()
        fun ask() = main.post { if (g == gen.get()) try { dir = true
            val cf = WifiP2pConfig.Builder().setNetworkName(ssid).setPassphrase(pass).apply { if (freq in 2400..7200) setGroupOperatingFrequency(freq) }.build()
            p.connect(h, cf, act { if (!it) bad.incrementAndGet() }) } catch (e: Exception) { Log.i("pmday", "wf p2p ${e.javaClass.simpleName}"); bad.set(9) } }
        ask(); var seen = 0
        while (System.currentTimeMillis() < end && g == gen.get()) { Thread.sleep(300)
            if (bad.get() > 2) return null; if (bad.get() > seen) { seen = bad.get(); Thread.sleep(700); ask(); continue }
            main.post { try { p.requestConnectionInfo(h) { i -> if (i != null && i.groupFormed && !i.isGroupOwner) go.set(i.groupOwnerAddress?.hostAddress) } } catch (e: Exception) {} }
            val a = go.get() ?: continue; for (x in listOf(a, "192.168.49.1").distinct()) if (reach(SocketFactory.getDefault(), x, port)) return x }
        return null }

    fun join(t: String) { stop(); val g = gen.get()
        val port: Int; val key: ByteArray; val hs: List<String>; val ssid: String; val pass: String; val w3: Boolean; val df: Int
        try { val j = JSONObject(t); port = j.getInt("p"); key = Base64.decode(j.getString("k"), Base64.DEFAULT); require(key.size == 16 && port in 1024..65535)
            hs = j.getJSONArray("h").let { a -> (0 until minOf(4, a.length())).map { a.getString(it) } }.filter { Regex("\\d{1,3}(\\.\\d{1,3}){3}").matches(it) }; ssid = j.optString("s"); pass = j.optString("w"); w3 = j.optInt("t") == 3; df = j.optInt("d", -1)
        } catch (e: Exception) { return err(g, "bad") }
        fun found(f: SocketFactory, h: String) { if (g == gen.get()) { peer = Peer(f, h, port, key); Log.i("pmday", "wf joined hot=${ssid.isNotEmpty()}"); say("on") } }
        Thread { try {
            if (ssid.isEmpty() || Build.VERSION.SDK_INT < 29) { @Suppress("DEPRECATION") val fs = cm.allNetworks.filter { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }.map { it.socketFactory } + SocketFactory.getDefault()
                for (h in hs) for (f in fs) { if (g != gen.get()) return@Thread; if (reach(f, h, port)) return@Thread found(f, h) }
                return@Thread err(g, if (ssid.isEmpty()) "far" else "old") }
            /* perhaps both are on the same WiFi after all: ask every address at once, under two seconds */
            @Suppress("DEPRECATION") val nf = cm.allNetworks.filter { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }.map { it.socketFactory }
            race(hs.flatMap { h -> nf.map { it to h } }, port)?.let { return@Thread found(it.first, it.second) }
            if (g != gen.get()) return@Thread
            if (!wm.isWifiEnabled) return@Thread err(g, "off")
            if (df >= 0 && pm != null && ch != null) { val h = direct(g, ssid, pass, df, hs, port); if (g != gen.get()) return@Thread; if (h != null) return@Thread found(SocketFactory.getDefault(), h)
                CountDownLatch(1).let { l -> main.post { leave { l.countDown() } }; l.await(2, TimeUnit.SECONDS) } }
            if (g != gen.get()) return@Thread
            say("st", "'tap'")
            val spec = WifiNetworkSpecifier.Builder().setSsid(ssid).apply { if (pass.isNotEmpty()) { if (w3) setWpa3Passphrase(pass) else setWpa2Passphrase(pass) } }.build()
            val rq = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).setNetworkSpecifier(spec).build()
            val k = object : ConnectivityManager.NetworkCallback() { private var used = false
                override fun onAvailable(n: Network) { if (used) return; used = true; Thread { for (i in 0 until 8) { if (g != gen.get()) return@Thread
                    val gw = cm.getLinkProperties(n)?.let { l -> l.routes.mapNotNull { it.gateway }.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress } + (if (Build.VERSION.SDK_INT >= 30) listOfNotNull(l.dhcpServerAddress?.hostAddress) else emptyList()) }.orEmpty()
                    for (h in (gw + hs).filter { it != "0.0.0.0" }.distinct()) if (reach(n.socketFactory, h, port)) return@Thread found(n.socketFactory, h); Thread.sleep(500) }; err(g, "no") }.start() }
                override fun onUnavailable() = err(g, "no") }
            main.post { if (g == gen.get()) try { cb = k; cm.requestNetwork(rq, k, 40_000) } catch (e: Exception) { cb = null; Log.i("pmday", "wf net ${e.javaClass.simpleName}"); err(g, "no") } }
        } catch (e: Exception) { err(g, "no") } }.start() }

    /* one thing from the sender: "m" the album's details, a photo id, "z" all received. null = could not be fetched */
    fun get(id: String): ByteArray? { val p = peer ?: return null; if (!Regex("[A-Za-z0-9_]{1,40}").matches(id)) return null
        return try { p.f.createSocket().use { it.connect(InetSocketAddress(p.host, p.port), 5000); it.soTimeout = 35_000; val nonce = ByteArray(16).also { b -> rnd.nextBytes(b) }
            val q = seal(p.key, nonce + id.toByteArray(), ask); DataOutputStream(it.getOutputStream().buffered()).run { writeInt(q.size); write(q); flush() }
            val i = DataInputStream(it.getInputStream().buffered(65536)); val n = i.readInt(); require(n in 28..16_000_000); open(p.key, ByteArray(n).also { b -> i.readFully(b) }, nonce) } } catch (e: Exception) { Log.i("pmday", "wf get ${e.javaClass.simpleName}"); null } }
}
