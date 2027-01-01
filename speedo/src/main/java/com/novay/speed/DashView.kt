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
    private val credit = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private var target: RectF? = null
    private var lastFrame = 0L
    private var time = 0f
    private var road = 0f

    var design = design
        set(v) { field = v; invalidate() }
    var animate = true
        set(v) { field = v; invalidate() }
    var map = false
        set(v) { field = v; invalidate() }
    /** Harita parmakla geziliyor: arama yerine Ortala düğmesi. */
    var free = false
        set(v) { if (field != v) { field = v; invalidate() } }
    var traffic = false
        set(v) { field = v; invalidate() }
    var model = DashModel()
        set(v) {
            // GPS gelince ibre sıfırdan değil, gerçek hızdan başlasın
            if (!live || (v.hasFix && !field.hasFix)) speed.jump(v.speed.toFloat())
            if (field != v) { field = v; invalidate() }
        }

    private fun full() = target ?: RectF(0f, 0f, width.toFloat(), height.toFloat())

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
            Design.NEON, Design.LUX, Design.CYBER -> model.playing
            Design.SUNSET, Design.CITY, Design.ELECTRIC, Design.ROAD, Design.NIGHT -> speed.value > 0.5f
            Design.PERFORMANCE -> model.playing || speed.value > 0.5f
            else -> false
        }
        if (flowing) {
            time = (time + dt) % 1000f
            road = (road + dt * speed.value / 45f) % 1f
        }
        renderer.draw(canvas, area, design, model, speed.value, time, road, map, !moving)
        renderer.drawNav(canvas, full(), model.nav.takeIf { !model.needsPermission })
        renderer.drawSearch(canvas, area, design.search.takeIf { map && (free || (model.nav == null && model.voice.isEmpty())) && !model.needsPermission }, model, free)

        // Harita kaynağı karartmanın üstünde kalsın
        if (map) {
            val d = resources.displayMetrics.density
            val source = if (traffic) MapStyle.CREDIT + " © TomTom" else MapStyle.CREDIT
            credit.textSize = 12.5f * d
            // Altında açık harita da koyu panel de olabilir: kendi zemininde dursun
            val x = area.left + 14f * d; val y = area.bottom + 16f * d; val half = credit.textSize * 0.95f
            credit.color = if (model.bright) 0xD9FFFFFF.toInt() else 0xB30A1217.toInt()
            canvas.drawRoundRect(x - 5f * d, y - half, x + credit.measureText(source) + 5f * d, y + credit.textSize * 0.38f, 5f * d, 5f * d, credit)
            credit.color = if (model.bright) 0xFF0B2A4A.toInt() else 0xD9FFFFFF.toInt()
            canvas.drawText(source, x, y, credit)
        }

        if (live && (settling || moving || flowing || hearing)) postInvalidateDelayed(FRAME_MS)
        else lastFrame = 0L // sonraki çizim uzun aradan sonra: geçen süre sayılmasın
    }

    /** Üstteki düğmeler çıkıp kaybolunca tasarım zıplamasın, kayarak yer değiştirsin. */
    private fun moveArea(dt: Float): Boolean {
        val t = RectF(full())
        if (model.nav != null) t.top += DashRenderer.strip(t.width(), t.height())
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
        private const val FRAME_MS = 33L
        /** Harita açıkken kaynak yazısı görünür kalmalı: altta bu kadar yer boş bırakılır. */
        const val LOGO_DP = 26f
    }
}
