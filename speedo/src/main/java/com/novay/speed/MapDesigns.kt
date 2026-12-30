package com.novay.speed

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Harita için çizilmiş tasarımlar: navigasyon ekranı, bölünmüş ekran ve kadranı harita üstünde duranlar. */
internal class MapDesigns(r: DashRenderer) : LuxDesigns(r) {
    override fun extra(c: Canvas, area: RectF, d: Design, m: DashModel, speed: Float, time: Float, road: Float) {
        when (d) {
            Design.NAV -> nav(c, area, m, speed)
            Design.SPLIT -> split(c, area, m, speed)
            Design.CHROME_MAP -> dialMap(c, area, m, speed, chromeLook)
            Design.LUX_MAP -> dialMap(c, area, m, speed, luxLook)
            Design.CYBER_MAP -> dialMap(c, area, m, speed, cyberLook)
            else -> super.extra(c, area, d, m, speed, time, road)
        }
    }

    // ---------------- Navigasyon ----------------

    private fun nav(c: Canvas, area: RectF, m: DashModel, speed: Float) {
        val k = if (m.day) day else night
        val face = if (m.day) 0xFAFFFFFF.toInt() else 0xF20A1217.toInt(); val cast = if (m.day) 0x59203048 else 0xB3000000.toInt()
        val tone = if (m.over) 0xFFFF4A4A.toInt() else 0xFF22C3F0.toInt()
        val x = 140f; val y = h - 272f; val top = h - 132f; val end = min(w - 330f, 800f)
        layer(0, c, area) { l ->
            if (!map) l.sampleMap(w * 0.62f, h * 0.58f, m.day)
            shadow(fill, 24f, 8f, cast); l.disc(x, y, 112f, face); l.round(24f, top, end, h - 24f, 26f, face); l.round(w - 270f, h - 104f, w - 24f, h - 24f, 24f, face); fill.clearShadowLayer()
            l.arc(x, y, 98f, 0f, 240f, 13f, k.track)
            l.sign(m, x + 152f, y - 66f, 44f)
            l.art(m, 38f, top + 14f, 80f, 14f, false)
        }
        scene(c, area) {
            c.arc(x, y, 98f, 0f, max(speed, 0.01f), 13f, tone)
            c.type(if (m.hasFix) speed.toInt().toString() else "–", x, y + 26f, 88f, if (m.over) k.hot else k.ink, 1, bold); c.unit(m, x, y + 58f, 25f, k.soft)
            val room = end - 140f - 300f
            c.type(m.title, 138f, top + 46f, 32f, k.ink, 0, bold, max = room); c.type(m.subtitle, 138f, top + 78f, 25f, k.soft, max = room)
            c.progress(m, 138f, top + 92f, room, 0xFFFF7A45.toInt(), false, k.track)
            c.controls(m, end - 148f, top + 54f, 92f, 0.95f, 0xFFFF7A45.toInt(), Color.WHITE, k.ink)
            c.type(Format.km(m.tripMeters), w - 147f, h - 68f, 31f, k.ink, 1, bold, max = 220f); c.type(Format.minutes(m.tripMinutes), w - 147f, h - 38f, 25f, k.soft, 1, max = 220f)
        }
    }

    // ---------------- İki bölme ----------------

    private fun split(c: Canvas, area: RectF, m: DashModel, speed: Float) {
        val side = 400f; val cx = side / 2 + 4f; val tone = if (m.over) 0xFFFF5A5A.toInt() else 0xFF5CE0C6.toInt(); val soft = 0xFF9FB4BD.toInt()
        val base = h / 2 - 12f
        layer(0, c, area) { l ->
            if (!map) l.sampleMap((side + w) / 2, h * 0.58f, false)
            shadow(fill, 40f, 0f, Color.BLACK); fill.color = 0xFF0B1216.toInt(); l.drawRect(-w, -h, side, 2 * h, fill); fill.clearShadowLayer()
            fill.color = Color.BLACK; fill.shader = linear(0f, 0f, side, h, 0f to "#1B2A30", 0.5f to "#10191D", 1f to "#090F12"); l.drawRect(-w, -h, side, 2 * h, fill); fill.shader = null
            line.color = (tone and 0xFFFFFF) or 0x66000000; line.strokeWidth = 3f; l.drawLine(side, -h, side, 2 * h, line)
            l.round(34f, base - 14f, side - 26f, base - 4f, 5f, white(0.10f))
            l.sign(m, side + 74f, 74f, 50f)
            l.art(m, 34f, h - 246f, 104f, 16f)
        }
        scene(c, area) {
            val full = side - 60f; val part = (speed / DashRenderer.SCALE_MAX).coerceIn(0f, 1f)
            c.speed(m, speed, cx, base - 62f, min(190f, base * 0.62f), 14f); c.unit(m, cx, base - 30f, 28f, soft)
            if (part > 0.004f) c.round(34f, base - 14f, 34f + full * part, base - 4f, 5f, tone)
            c.type("${Format.km(m.tripMeters)} · ${Format.minutes(m.tripMinutes)}", cx, base + 34f, 26f, soft, 1, medium, max = full)
            c.type(m.title, 154f, h - 206f, 30f, Color.WHITE, 0, bold, max = side - 178f); c.type(m.subtitle, 154f, h - 172f, 25f, soft, max = side - 178f)
            c.progress(m, 154f, h - 150f, side - 178f, tone, false)
            c.controls(m, cx, h - 66f, 108f, 1.1f, tone, 0xFF06231D.toInt())
        }
    }

    // ---------------- Kadranlı haritalar ----------------

    /** [rim] çerçeve renkleri, dıştan içe; boşsa metal yerine ışıklı halka. */
    private class Look(val tone: Int, val a: String, val b: String, val metal: Boolean, val copper: Boolean, val inner: String, val outer: String, val ink: Int, val shade: String)
    private val chromeLook = Look(0xFFE5383B.toInt(), "#E5383B", "#FF8A6A", true, false, "#20252C", "#0A0C10", Color.WHITE, "0B0D11")
    private val luxLook = Look(0xFFF5A66E.toInt(), "#D9793F", "#FFDCC0", true, true, "#241D18", "#0C0A09", 0xFFFFE6D3.toInt(), "0F0B08")
    private val cyberLook = Look(0xFF46F0DC.toInt(), "#1FA8FF", "#46F0DC", false, false, "#0B2A31", "#041014", 0xFFD8FFFA.toInt(), "03100F")

    private fun dialMap(c: Canvas, area: RectF, m: DashModel, speed: Float, k: Look) {
        val x = w - 296f; val y = h / 2; val rr = 262f
        val tone = if (m.over) 0xFFFF4A4A.toInt() else k.tone; val top = h - 226f; val soft = (k.ink and 0xFFFFFF) or 0xB3000000.toInt()
        val left = x - rr - 34f
        layer(0, c, area) { l ->
            if (!map) l.sampleMap(w * 0.27f, h * 0.36f, false)
            l.shade(0f, h - 360f, linear(0f, h - 360f, 0f, h, 0f to "#00${k.shade}", 0.36f to "#D9${k.shade}", 1f to "#FA${k.shade}"))
            fill.color = Color.BLACK; fill.shader = radial(x, y, 440f, 0f to "#F2${k.shade}", 0.62f to "#D9${k.shade}", 1f to "#00${k.shade}"); l.drawRect(-w, -h, 2 * w, 2 * h, fill); fill.shader = null
            shadow(fill, 50f, 14f, Color.BLACK); l.disc(x, y, rr, 0xFF060708.toInt()); fill.clearShadowLayer()
            if (k.metal) {
                l.disc(x, y, rr, if (k.copper) sweep(x, y, 40f, 0f to "#7A4524", 0.14f to "#FFD9B8", 0.3f to "#8A4F2A", 0.52f to "#F1B283", 0.7f to "#6B3A1D", 0.86f to "#FFE3C8", 1f to "#7A4524") else metal(x, y, -50f))
                l.disc(x, y, rr - 12f, if (k.copper) metal(x, y, 60f) else metal(x, y, 130f)); l.disc(x, y, rr - 20f, 0xFF040506.toInt())
            } else {
                shadow(line, 24f, 0f, tone); line.color = tone; line.strokeWidth = 4f; l.drawCircle(x, y, rr - 6f, line); line.clearShadowLayer()
                line.strokeCap = Paint.Cap.BUTT
                for (i in 0 until 4) { box.set(x - rr - 14f, y - rr - 14f, x + rr + 14f, y + rr + 14f); line.color = (tone and 0xFFFFFF) or 0x8C000000.toInt(); line.strokeWidth = 6f; l.drawArc(box, 20f + i * 90f, 50f, false, line) }
            }
            l.disc(x, y, rr - 24f, radial(x, y - 50f, 300f, 0f to k.inner, 1f to k.outer))
            line.strokeCap = Paint.Cap.BUTT
            for (v in 0..240 step 5) {
                val a = rad(v.toFloat()); val big = v % 20 == 0
                line.color = if (v > 200) 0xFFFF4A4A.toInt() else if (big) k.ink else (k.ink and 0xFFFFFF) or 0x80000000.toInt(); line.strokeWidth = if (big) 5f else 2f
                l.ray(x, y, a, if (big) 196f else 205f, 218f)
                if (v % 40 == 0) l.type(v.toString(), x + 166f * cos(a), y + 166f * sin(a) + 10f, 30f, if (v > 200) 0xFFFF8078.toInt() else k.ink, 1, medium)
            }
            line.strokeCap = Paint.Cap.ROUND
            l.arc(x, y, 228f, 0f, 240f, 9f, white(0.08f))
            l.shine(x, y, rr - 24f)
            l.sign(m, w - 66f, 62f, 48f)
            l.art(m, 40f, top, 116f, 16f)
        }
        scene(c, area) {
            c.beam(x, y, 228f, speed, 10f, tone, if (m.over) null else keep("ring") { sweep(x, y, 130f, 0f to k.a, 0.77f to k.b, 0.78f to k.a, 1f to k.a) })
            line.color = tone; line.strokeWidth = 7f; c.ray(x, y, rad(speed), 122f, 214f)
            c.speed(m, speed, x, y + 34f, 126f, 12f); c.unit(m, x, y + 72f, 28f, soft)
            c.type(Format.km(m.tripMeters), x, y + 158f, 26f, k.ink, 1, medium, max = 190f); c.type(Format.minutes(m.tripMinutes), x, y + 190f, 23f, soft, 1, max = 170f)
            val room = max(120f, left - 176f)
            c.type(m.title, 176f, top + 38f, 34f, Color.WHITE, 0, bold, max = room); c.type(m.subtitle, 176f, top + 74f, 26f, soft, max = room)
            c.progress(m, 176f, top + 98f, room, tone, false)
            c.controls(m, 196f, h - 62f, 108f, 1.05f, tone, if (k.metal && !k.copper) Color.WHITE else 0xFF10100E.toInt())
        }
    }
}
