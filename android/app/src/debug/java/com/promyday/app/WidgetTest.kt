package com.promyday.app
/* test only: draws the widget on a page, so that the automatic test can look at it and tick a task */
class WidgetTest : android.app.Activity() { override fun onResume() { super.onResume(); val d = resources.displayMetrics.density
    val f = android.widget.FrameLayout(this).apply { setBackgroundColor(0xFF9AA5B1.toInt()); setPadding((16 * d).toInt(), (120 * d).toInt(), (16 * d).toInt(), 0) }
    f.addView(Widget.make(this).first.apply(applicationContext, f), android.widget.FrameLayout.LayoutParams(-1, (150 * d).toInt())); setContentView(f) } }
