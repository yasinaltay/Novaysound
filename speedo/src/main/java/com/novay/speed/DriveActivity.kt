package com.novay.speed

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel

/** Gösterge telefonda tam ekran: telefon tutucuda, Android Auto olmadan. */
class DriveActivity : Activity() {
    private var scope: CoroutineScope? = null
    private var host: DashHost? = null
    private lateinit var root: FrameLayout

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val tap = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onSingleTapUp(e: MotionEvent): Boolean { host?.tapAt(e.x, e.y); return true }
            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean { host?.pan(dx, dy); return true }
        })
        val pinch = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean { host?.zoom(d.scaleFactor, d.focusX, d.focusY); return true }
        })
        root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            setOnTouchListener { _, e -> pinch.onTouchEvent(e); tap.onTouchEvent(e); true }
        }
        setContentView(root)
        WindowInsetsControllerCompat(window, root).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onStart() {
        super.onStart()
        val s = MainScope().also { scope = it }
        val h = DashHost(this, s, { startActivity(android.content.Intent(this, SearchActivity::class.java)) }).also { host = it }
        root.addView(Untouched(h.attach(this)), FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        h.start()
    }

    override fun onStop() {
        super.onStop()
        root.removeAllViews()
        host?.stop(); host = null
        scope?.cancel(); scope = null
    }

    /** Dokunuşlar haritaya değil müzik düğmelerine gitsin. */
    @SuppressLint("ViewConstructor")
    private inner class Untouched(child: FrameLayout) : FrameLayout(this@DriveActivity) {
        init { addView(child, LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT) }
        override fun dispatchTouchEvent(ev: MotionEvent?) = false
    }
}
