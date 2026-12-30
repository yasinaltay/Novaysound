package com.novay.speed

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.exp

/** Göstergeyi çizen görünüm: arabada tam ekran, telefonda ayarlardaki küçük önizleme. */
@SuppressLint("ViewConstructor")
class DashView(context: Context, design: Design, private val live: Boolean) : View(context) {
    private val renderer = DashRenderer()
    private val speed = Smoother()
    private val area = RectF()
    private var target: RectF? = null
    private var lastFrame = 0L
    private var time = 0f
    private var road = 0f
    /** Son 2 dakikanın hızı, saniyede bir. Önizlemede örnek bir çizgi. */
    private var history = if (live) FloatArray(0) else FloatArray(HISTORY) { i ->
        (62 + 24 * kotlin.math.sin(i / 17f) + 9 * kotlin.math.sin(i / 5f) + i * 0.12f).coerceAtLeast(0f)
    }
    private var historyAt = 0L
    private var heading: Float? = null

    var design = design
        set(v) { field = v; invalidate() }
    var animate = true
        set(v) { field = v; invalidate() }
    var map = false
        set(v) { field = v; invalidate() }
    var model = DashModel()
        set(v) {
            // GPS gelince ibre sıfırdan değil, gerçek hızdan başlasın
            if (!live || (v.hasFix && !field.hasFix)) speed.jump(v.speed.toFloat())
            if (live && v.hasFix) {
                val now = SystemClock.uptimeMillis()
                if (now - historyAt >= 950) {
                    historyAt = now
                    history = if (history.size < HISTORY) history + v.speed.toFloat() else history.copyOfRange(1, HISTORY) + v.speed.toFloat()
                }
            }
            if (field != v) { field = v; invalidate() }
        }

    /** Android Auto'nun düğmelerinin kapatmadığı alan. */
    fun setVisibleArea(r: Rect?) {
        target = r?.takeIf { !it.isEmpty }?.let { RectF(it) }
        invalidate()
    }

    fun hit(x: Float, y: Float): Tap? = renderer.hit(x, y)

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1000f).coerceIn(0f, 0.1f)
        lastFrame = now

        val settling = speed.step(model.speed.toFloat(), dt)
        val moving = moveArea(dt)
        val hearing = live && model.listening
        if (hearing) time = (time + dt) % 1000f
        val flowing = live && animate && when (design) {
            Design.WAVES -> model.playing
            Design.STARS, Design.WATER -> speed.value > 0.5f
            Design.ROAD, Design.DAY, Design.FULL -> !map && speed.value > 0.5f
            else -> false
        }
        if (flowing) {
            time = (time + dt) % 1000f
            road = (road + dt * speed.value / 45f) % 1f
        }
        val turning = turn(dt)
        renderer.draw(canvas, area, design, model, speed.value, time, road, map, heading, history)

        if (live && (settling || moving || flowing || hearing || turning)) postInvalidateDelayed(FRAME_MS)
        else lastFrame = 0L // sonraki çizim uzun aradan sonra: geçen süre sayılmasın
    }

    /** Pusula yumuşak dönsün; 350°'den 10°'ye kısa yoldan. */
    private fun turn(dt: Float): Boolean {
        val to = model.heading
        val from = heading
        if (to == null || from == null || !live) { heading = to; return false }
        val d = ((to - from + 540f) % 360f) - 180f
        if (abs(d) < 0.3f) { heading = to; return false }
        heading = (from + d * (1f - exp(-5f * dt)) + 360f) % 360f
        return true
    }

    /** Üstteki düğmeler çıkıp kaybolunca tasarım zıplamasın, kayarak yer değiştirsin. */
    private fun moveArea(dt: Float): Boolean {
        val t = target ?: RectF(0f, 0f, width.toFloat(), height.toFloat())
        val bottom = if (map) t.bottom - LOGO_DP * resources.displayMetrics.density else t.bottom
        if (area.isEmpty || !live) { area.set(t.left, t.top, t.right, bottom); return false }
        val k = 1f - exp(-8f * dt)
        area.left += (t.left - area.left) * k; area.top += (t.top - area.top) * k
        area.right += (t.right - area.right) * k; area.bottom += (bottom - area.bottom) * k
        val far = maxOf(abs(t.left - area.left), abs(t.top - area.top), abs(t.right - area.right), abs(bottom - area.bottom))
        if (far < 1f) { area.set(t.left, t.top, t.right, bottom); return false }
        return true
    }

    companion object {
        private const val HISTORY = 120
        private const val FRAME_MS = 33L
        /** Harita açıkken Google yazısı görünür kalmalı: altta bu kadar yer boş bırakılır. */
        const val LOGO_DP = 26f
    }
}
