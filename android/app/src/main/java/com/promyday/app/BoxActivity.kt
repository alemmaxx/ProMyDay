package com.promyday.app

import android.app.Activity
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/* The small "App Anda" icon on the phone's home screen opens this: the same groups as in the app, at once, over whatever is there */
class BoxActivity : Activity() {
    private val io = Executors.newFixedThreadPool(3)
    private lateinit var body: LinearLayout; private lateinit var head: TextView; private lateinit var find: EditText; private lateinit var back: TextView; private lateinit var scroll: ScrollView
    private var all = listOf<Box.Group>(); private var open: Box.Group? = null
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun round(color: Int, r: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }
    private fun text(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply { text = t; textSize = size; setTextColor(getColor(color)); if (bold) typeface = Typeface.DEFAULT_BOLD }

    override fun onCreate(s: Bundle?) { super.onCreate(s)
        val root = FrameLayout(this).apply { setOnClickListener { finish() }; contentDescription = Clock.say(this@BoxActivity, "Tutup", "Close") }
        val sheet = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; isClickable = true; clipToOutline = true; val r = dp(28).toFloat(); background = GradientDrawable().apply { setColor(getColor(R.color.aw_bg)); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) } }
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), dp(14), dp(8), dp(6)) }
        back = text("‹", 30f, R.color.aw_ink).apply { gravity = Gravity.CENTER; visibility = View.GONE; setOnClickListener { onBackPressed() }; contentDescription = Clock.say(this@BoxActivity, "Kembali", "Back") }
        head = text("", 24f, R.color.aw_ink, true).apply { setPadding(dp(10), 0, 0, 0); maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        bar.addView(back, LinearLayout.LayoutParams(dp(44), dp(48))); bar.addView(head, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        bar.addView(text("✕", 20f, R.color.aw_ink).apply { gravity = Gravity.CENTER; setOnClickListener { finish() }; contentDescription = Clock.say(this@BoxActivity, "Tutup", "Close") }, LinearLayout.LayoutParams(dp(48), dp(48)))
        find = EditText(this).apply { hint = Clock.say(this@BoxActivity, "Cari app", "Search apps"); setSingleLine(); textSize = 16f; setTextColor(getColor(R.color.aw_ink)); setHintTextColor(getColor(R.color.aw_dim)); background = round(getColor(R.color.aw_card), 16); setPadding(dp(16), 0, dp(16), 0)
            addTextChangedListener(object : TextWatcher { override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}; override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}; override fun afterTextChanged(e: Editable?) = render() }) }
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(4), dp(12), dp(20)) }
        scroll = ScrollView(this).apply { addView(body); isFillViewport = true; isVerticalScrollBarEnabled = false }
        sheet.addView(bar); sheet.addView(find, LinearLayout.LayoutParams(MATCH_PARENT, dp(48)).apply { setMargins(dp(16), 0, dp(16), dp(8)) }); sheet.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        root.addView(sheet, FrameLayout.LayoutParams(MATCH_PARENT, (resources.displayMetrics.heightPixels * .84).toInt(), Gravity.BOTTOM)); setContentView(root)
        window.setLayout(MATCH_PARENT, MATCH_PARENT); find.clearFocus(); sheet.isFocusableInTouchMode = true; sheet.requestFocus()
        head.text = Clock.say(this, "App Anda", "Your Apps")
        io.execute { val g = Box.groups(applicationContext); runOnUiThread { all = g; render(); Log.i("pmday", "box panel ${g.size}") } } }

    private fun render() { body.removeAllViews(); val q = find.text.toString().trim().lowercase(); val g = open
        back.visibility = if (g == null) View.GONE else View.VISIBLE; head.text = g?.name ?: Clock.say(this, "App Anda", "Your Apps")
        if (q.isNotEmpty()) { val l = all.flatMap { it.apps }.distinctBy { it.first }.filter { q in it.second.lowercase() }.sortedBy { !it.second.lowercase().startsWith(q) }
            if (l.isEmpty()) body.addView(text(Clock.say(this, "Tiada app dengan nama itu.", "No app with that name."), 15f, R.color.aw_dim).apply { setPadding(dp(8), dp(16), 0, 0) }) else grid(l.take(40)); return }
        if (g != null) return grid(g.apps)
        all.firstOrNull { it.top }?.let { grid(it.apps) }
        all.filter { !it.top }.chunked(3).forEach { r -> val row = LinearLayout(this); for (k in 0 until 3) { val x = r.getOrNull(k); row.addView(if (x == null) View(this) else card(x), LinearLayout.LayoutParams(0, if (x == null) 1 else MATCH_PARENT, 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }) }; body.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) } }

    private fun card(g: Box.Group) = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = round(getColor(R.color.aw_card), 18); setPadding(dp(10), dp(10), dp(8), dp(10)); contentDescription = g.name
        for (i in 0..1) { val r = LinearLayout(context); for (k in 0..1) { val a = g.apps.getOrNull(i * 2 + k); r.addView(ImageView(context).also { if (a != null) icon(it, a.first) }, LinearLayout.LayoutParams(dp(32), dp(32)).apply { setMargins(dp(3), dp(3), dp(6), dp(3)) }) }; addView(r) }
        addView(text(g.name, 14f, R.color.aw_ink, true).apply { maxLines = 2; setPadding(dp(3), dp(5), 0, 0) }); addView(text("${g.apps.size} app", 12f, R.color.aw_dim).apply { setPadding(dp(3), 0, 0, 0) })
        setOnClickListener { open = g; render(); scroll.scrollTo(0, 0) } }

    private fun grid(l: List<Pair<String, String>>) { l.chunked(4).forEach { r -> val row = LinearLayout(this); for (k in 0 until 4) { val a = r.getOrNull(k); row.addView(if (a == null) View(this) else LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(2), dp(8), dp(2), dp(8)); contentDescription = a.second
            addView(ImageView(context).also { icon(it, a.first) }, LinearLayout.LayoutParams(dp(52), dp(52))); addView(text(a.second, 12.5f, R.color.aw_ink).apply { gravity = Gravity.CENTER_HORIZONTAL; maxLines = 2; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(4), 0, 0) }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            setOnClickListener { go(a.first) } }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }; body.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)) } }

    private fun go(p: String) { try { startActivity(packageManager.getLaunchIntentForPackage(p)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Log.i("pmday", "box open $p"); val c = applicationContext; io.execute { Box.used(c, p) }; finish() } catch (e: Exception) { io.execute { val g = Box.groups(applicationContext); runOnUiThread { all = g; open = null; render() } } } }
    private fun icon(v: ImageView, p: String) { v.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO; art[p]?.let { return v.setImageBitmap(it) }
        io.execute { try { val d = packageManager.getApplicationIcon(p); val n = dp(52); val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888); d.setBounds(0, 0, n, n); d.draw(Canvas(b)); art[p] = b; runOnUiThread { v.setImageBitmap(b) } } catch (e: Exception) {} } }
    @Deprecated("") override fun onBackPressed() { if (find.text.isNotEmpty()) find.setText("") else if (open != null) { open = null; render() } else finish() }
    override fun onStop() { super.onStop(); if (!isFinishing) finish() }
    override fun onDestroy() { io.shutdown(); super.onDestroy() }

    companion object { private val art = ConcurrentHashMap<String, Bitmap>()
        private fun info(c: Context) = ShortcutInfo.Builder(c, "box").setShortLabel(Clock.say(c, "App Anda", "Your Apps")).setIcon(Icon.createWithResource(c, R.mipmap.ic_box)).setIntent(Intent(c, BoxActivity::class.java).setAction(Intent.ACTION_VIEW).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)).build()
        /* also under a long press on the ProMyDay icon: some phones only let it be dragged from there */
        fun ready(c: Context) { try { c.getSystemService(ShortcutManager::class.java).dynamicShortcuts = listOf(info(c)) } catch (e: Exception) { Log.i("pmday", "box shortcut ${e.javaClass.simpleName}") } }
        fun pinned(c: Context) = try { c.getSystemService(ShortcutManager::class.java).pinnedShortcuts.any { it.id == "box" } } catch (e: Exception) { false }
        fun pin(c: Context) = try { val m = c.getSystemService(ShortcutManager::class.java); m.isRequestPinShortcutSupported && m.requestPinShortcut(info(c), null) } catch (e: Exception) { false } }
}
