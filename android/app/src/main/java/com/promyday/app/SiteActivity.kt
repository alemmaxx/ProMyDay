package com.promyday.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Message
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/* ProCentralize (the list of all the apps) on its own full screen, exactly as the site looks.
   A separate WebView on purpose: it has no "Native" bridge, so nothing on the web can reach the family's data or the phone. */
class SiteActivity : Activity() {
    companion object { const val HOME = "https://procentralizeapp.web.app/" }
    private lateinit var w: WebView; private lateinit var off: View; private lateinit var bar: ProgressBar
    private var pick: ValueCallback<Array<Uri>>? = null; private var failed = false
    private fun out(u: Uri) { try { startActivity(Intent(Intent.ACTION_VIEW, u).addCategory(Intent.CATEGORY_BROWSABLE)) } catch (e: Exception) { Log.i("pmday", "site out ${e.javaClass.simpleName}") } }
    /* our own sites stay here; downloads, payment pages, WhatsApp and the rest go to the phone's own app for it */
    private fun stay(u: Uri) = u.scheme == "https" && (u.host ?: "").let { it.endsWith(".web.app") || it == "alemmaxx.github.io" } && !(u.path ?: "").startsWith("/apk/")

    @SuppressLint("SetJavaScriptEnabled") override fun onCreate(s: Bundle?) { super.onCreate(s); window.statusBarColor = Color.parseColor("#0F2219"); window.setBackgroundDrawable(ColorDrawable(Color.parseColor("#0F2219")))
        val dp = resources.displayMetrics.density
        w = WebView(this).apply { setBackgroundColor(Color.parseColor("#0F2219"))
            settings.apply { javaScriptEnabled = true; domStorageEnabled = true; allowFileAccess = false; allowContentAccess = false; mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW; mediaPlaybackRequiresUserGesture = false; setSupportMultipleWindows(true); setSupportZoom(false); textZoom = 100 }
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)       // the apps open inside a frame and keep their own sign in
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean { if (!r.isForMainFrame && r.url.scheme == "https" && !(r.url.path ?: "").startsWith("/apk/")) return false
                    if (stay(r.url)) return false; if (r.url.scheme !in setOf("javascript", "file", "content", "data", "about", "intent")) out(r.url); return true }
                override fun onPageStarted(v: WebView, u: String, i: Bitmap?) { failed = false }
                override fun onPageFinished(v: WebView, u: String) { off.visibility = if (failed) View.VISIBLE else View.GONE; if (!failed) Log.i("pmday", "site ready ${Uri.parse(u).host}") }
                override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) { if (r.isForMainFrame) { failed = true; off.visibility = View.VISIBLE } } }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(v: WebView, n: Int) { bar.progress = n; bar.visibility = if (n < 100) View.VISIBLE else View.GONE }
                override fun onPermissionRequest(r: PermissionRequest) = r.deny()       // camera or microphone: "open in Chrome" on the page itself
                override fun onCreateWindow(v: WebView, dialog: Boolean, gesture: Boolean, m: Message): Boolean { if (!gesture) return false
                    val t = WebView(this@SiteActivity); t.webViewClient = object : WebViewClient() { override fun shouldOverrideUrlLoading(x: WebView, r: WebResourceRequest): Boolean { if (r.url.scheme !in setOf("javascript", "file", "content", "data", "about", "intent")) out(r.url); x.post { x.destroy() }; return true } }
                    (m.obj as WebView.WebViewTransport).webView = t; m.sendToTarget(); return true }
                override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean { pick?.onReceiveValue(null); pick = cb
                    return try { @Suppress("DEPRECATION") startActivityForResult(p.createIntent(), 5); true } catch (e: Exception) { pick = null; false } } }
            setDownloadListener { u, _, _, _, _ -> val x = Uri.parse(u); if (x.scheme == "https") out(x) } }
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        off = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setBackgroundColor(Color.parseColor("#0F2219")); visibility = View.GONE; isClickable = true
            addView(TextView(context).apply { text = Clock.say(context, "Perlu internet untuk buka ProCentralize.", "ProCentralize needs the internet."); textSize = 18f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; setPadding(0, 0, 0, (20 * dp).toInt()) })
            addView(Button(context).apply { text = Clock.say(context, "Cuba lagi", "Try again"); isAllCaps = false; textSize = 17f; setOnClickListener { w.loadUrl(HOME) } }, LinearLayout.LayoutParams(-2, -2)) }
        setContentView(FrameLayout(this).apply { addView(w, -1, -1); addView(off, -1, -1); addView(bar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (4 * dp).toInt(), Gravity.TOP)) })
        w.loadUrl(HOME) }
    @Deprecated("Deprecated in Java") override fun onActivityResult(q: Int, r: Int, d: Intent?) { super.onActivityResult(q, r, d); if (q == 5) { pick?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r, d)); pick = null } }
    @Deprecated("Deprecated in Java") override fun onBackPressed() { if (off.visibility != View.VISIBLE && w.canGoBack()) w.goBack() else finish() }
    override fun onPause() { super.onPause(); w.onPause() }
    override fun onResume() { super.onResume(); w.onResume() }
    override fun onDestroy() { pick?.onReceiveValue(null); (w.parent as? ViewGroup)?.removeView(w); w.destroy(); super.onDestroy() }
}
