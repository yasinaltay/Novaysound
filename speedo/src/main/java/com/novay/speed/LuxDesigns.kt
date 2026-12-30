package com.novay.speed

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Lüks ve Yeni nesil grupları. Çizim yardımcıları ve katmanlar [DeepDesigns]'tan gelir. */
internal open class LuxDesigns(r: DashRenderer) : DeepDesigns(r) {
    private val thin = Typeface.create("sans-serif", Typeface.NORMAL)

    override fun extra(c: Canvas, area: RectF, d: Design, m: DashModel, speed: Float, time: Float, road: Float) {
        when (d) {
            Design.LUX -> lux(c, area, m, speed, time)
            Design.HERITAGE -> heritage(c, area, m, speed)
            Design.KINETIC -> kinetic(c, area, m, speed)
            Design.GLASS -> glassMap(c, area, m, speed)
            Design.SPATIAL -> spatial(c, area, m, speed)
            Design.PERFORMANCE -> performance(c, area, m, speed, time, road)
            Design.NIGHT -> night(c, area, m, speed, road)
            else -> cyber(c, area, m, speed, time)
        }
    }

    // ---------------- Lüks kronometre ----------------

    private fun lux(c: Canvas, area: RectF, m: DashModel, speed: Float, time: Float) {
        val x = w - 292f; val y = h / 2 + 4f; val rr = 270f; val top = y - 206f; val low = y + 206f
        val tone = if (m.over) 0xFFFF5A4A.toInt() else 0xFFF5A66E.toInt(); val pale = if (m.over) 0xFFFFB3A8.toInt() else 0xFFFFDCC0.toInt()
        val a = if (m.over) "#FF5A4A" else "#F5A66E"; val clear = if (m.over) "#00FF5A4A" else "#00F5A66E"
        layer(0, c, area) { l ->
            l.paint(radial(x, y, 900f, 0f to "#24221F", 0.4f to "#121315", 1f to "#050607"))
            line.color = Color.BLACK
            for ((q, r0) in listOf(0 to 300f, 1 to 338f, 2 to 392f)) { line.shader = sweep(x, y, 150f + q * 14f, 0f to clear, 0.12f to a, 0.24f to clear, 1f to clear); line.strokeWidth = 2.4f - q * 0.6f; line.alpha = 200 - q * 55; l.drawCircle(x, y, r0, line) }
            line.shader = null; line.alpha = 255
            // Cam pano
            shadow(fill, 34f, 14f, Color.BLACK); l.round(44f, top, x, low, 34f, 0xFF111316.toInt()); fill.clearShadowLayer()
            fill.color = Color.BLACK; fill.shader = linear(44f, top, x, low, 0f to "#2B2E33", 0.5f to "#16181B", 1f to "#0B0C0E"); l.drawRoundRect(box, 34f, 34f, fill); fill.shader = null
            line.color = Color.BLACK; line.strokeWidth = 2.5f; line.shader = linear(44f, 0f, x, 0f, 0f to a, 0.18f to "#33FFFFFF", 0.45f to a, 0.7f to "#22FFFFFF", 1f to a); l.drawRoundRect(box, 34f, 34f, line); line.shader = null
            line.color = white(0.12f); line.strokeWidth = 1.5f; l.drawLine(84f, top + 62f, x - rr - 10f, top + 62f, line)
            l.art(m, 86f, top + 92f, 156f, 16f)
            // Kadran
            shadow(fill, 60f, 18f, Color.BLACK); l.disc(x, y, rr, 0xFF0A0A0B.toInt()); fill.clearShadowLayer()
            l.disc(x, y, rr, metal(x, y, -57f)); l.disc(x, y, rr - 11f, metal(x, y, 122f)); l.disc(x, y, rr - 21f, 0xFF050506.toInt())
            shadow(line, 20f, 0f, tone); line.color = tone; line.strokeWidth = 4f; l.drawCircle(x, y, rr - 29f, line); l.drawCircle(x, y, rr - 29f, line); line.clearShadowLayer()
            l.disc(x, y, rr - 32f, radial(x, y, rr, 0f to "#1D1A18", 0.7f to "#0D0C0C", 1f to "#1A120C"))
            line.strokeCap = Paint.Cap.BUTT
            for (v in 0..240 step 2) { val b = v % 20 == 0; line.color = if (v > 200) 0xFFFF5A4A.toInt() else if (b) tone else (tone and 0xFFFFFF) or 0x80000000.toInt(); line.strokeWidth = if (b) 5f else 1.6f; l.ray(x, y, rad(v.toFloat()), if (b) 206f else if (v % 10 == 0) 212f else 219f, 232f) }
            for (v in 0..240 step 20) { val b = rad(v.toFloat()); l.type(v.toString(), x + 176f * cos(b), y + 176f * sin(b) + 11f, 31f, if (v > 200) 0xFFFF8A7D.toInt() else pale, 1, medium) }
            // İç halka
            shadow(fill, 20f, 4f, Color.BLACK); l.disc(x, y, 134f, 0xFF0A0A0B.toInt()); fill.clearShadowLayer(); l.disc(x, y, 134f, metal(x, y, 30f)); l.disc(x, y, 130f, radial(x, y - 30f, 170f, 0f to if (m.over) "#4A1512" else "#242220", 1f to "#080808"))
            for (v in 0..240 step 5) { line.color = (tone and 0xFFFFFF) or 0x66000000; line.strokeWidth = 1.5f; l.ray(x, y, rad(v.toFloat()), 113f, 122f) }
            line.strokeCap = Paint.Cap.ROUND
            l.shine(x, y, rr - 22f)
            l.sign(m, x, y + 128f, 38f)
        }
        scene(c, area) {
            val b = rad(speed)
            for (i in 3 downTo 1) { line.color = (tone and 0xFFFFFF) or 0x2A000000; line.strokeWidth = 6f + i * 7f; c.ray(x, y, b, 142f, 226f) }
            line.color = pale; line.strokeWidth = 6f; c.ray(x, y, b, 140f, 230f)
            c.speed(m, speed, x, y + 26f, 98f, 12f, 0xFFFFB3A8.toInt()); c.unit(m, x, y + 60f, 27f, 0xFFC9BDB4.toInt())
            val right = x - rr - 18f
            c.type(m.clock, 86f, top + 44f, 28f, 0xFFE9E4DF.toInt(), 0, medium); c.type(average(m), right, top + 44f, 26f, 0xFFB9AFA6.toInt(), 2)
            val room = right - 268f
            c.type(m.title, 268f, top + 128f, 38f, Color.WHITE, 0, bold, max = room); c.type(m.subtitle, 268f, top + 164f, 27f, 0xFFB9AFA6.toInt(), max = room)
            c.wave(m, 268f, top + 214f, room, 30f, tone, time)
            val mid = (86f + right) / 2
            c.flat(m, mid, top + 306f, 118f, 1.25f, tone)
            c.type("${Format.km(m.tripMeters)}  •  ${Format.minutes(m.tripMinutes)}", mid, low - 30f, 28f, 0xFFE9E4DF.toInt(), 1, medium, max = right - 86f)
        }
    }

    // ---------------- Miras GT ----------------

    private fun heritage(c: Canvas, area: RectF, m: DashModel, speed: Float) {
        val x = 326f; val y = h / 2; val rr = 292f; val oy = (h - 630f) / 2; val right = w - 46f; val top = oy + 104f; val low = oy + 526f
        val ink = 0xFF33240F.toInt(); val soft = 0xFF6B5330.toInt(); val mid = 852f + (w - 1140f) / 2
        layer(0, c, area) { l ->
            l.burl()
            // Fırçalanmış altın plaka, sol kenarı kadranı sarar
            val plate = Path().apply {
                moveTo(592f, top); lineTo(right - 22f, top); quadTo(right, top, right, top + 22f); lineTo(right, low - 22f); quadTo(right, low, right - 22f, low); lineTo(592f, low)
                quadTo(566f, low, 582f, low - 20f); quadTo(716f, (top + low) / 2, 582f, top + 20f); quadTo(566f, top, 592f, top); close()
            }
            shadow(fill, 30f, 14f, 0xD9000000.toInt()); fill.color = 0xFF6B5330.toInt(); l.drawPath(plate, fill); fill.clearShadowLayer()
            fill.color = Color.BLACK; fill.shader = linear(560f, top, right, low, 0f to "#F4E3B8", 0.3f to "#C9AC72", 0.55f to "#EBD6A2", 0.8f to "#B5965A", 1f to "#DCC48C"); l.drawPath(plate, fill); fill.shader = null
            l.save(); l.clipPath(plate); val rnd = kotlin.random.Random(3)
            repeat(260) { val ly = top + rnd.nextFloat() * (low - top); line.color = if (it % 2 == 0) white(0.05f + rnd.nextFloat() * 0.10f) else 0x14503A14; line.strokeWidth = 1f + rnd.nextFloat(); l.drawLine(560f, ly, right, ly, line) }
            l.restore()
            line.color = 0xFF7A5F33.toInt(); line.strokeWidth = 3f; l.drawPath(plate, line); l.save(); l.translate(1.5f, 2.5f); line.color = white(0.45f); line.strokeWidth = 1.5f; l.drawPath(plate, line); l.restore()
            // Kadran
            shadow(fill, 50f, 22f, Color.BLACK); l.disc(x, y, rr, 0xFF3A2508.toInt()); fill.clearShadowLayer()
            val gold = arrayOf(0f to "#FFF6DC", 0.12f to "#CDB27C", 0.25f to "#8D7140", 0.4f to "#F0DDAF", 0.55f to "#B99B62", 0.7f to "#FFF3D2", 0.85f to "#94773F", 1f to "#FFF6DC")
            l.disc(x, y, rr, sweep(x, y, -57f, *gold)); l.disc(x, y, rr - 16f, sweep(x, y, 120f, *gold)); l.disc(x, y, rr - 27f, 0xFF5A4320.toInt())
            l.disc(x, y, rr - 30f, radial(x - 40f, y - 60f, 380f, 0f to "#FFFDF4", 0.65f to "#F3E9CF", 1f to "#CDBB8E"))
            for (i in 0 until 8) { line.color = Color.argb(24 - i * 3, 70, 48, 14); line.strokeWidth = 5f; l.drawCircle(x, y, rr - 32f - i * 4f, line) }
            l.arc(x, y, 238f, 0f, 240f, 2.5f, ink); l.arc(x, y, 219f, 0f, 240f, 2f, ink)
            l.arc(x, y, 228f, 200f, 240f, 14f, 0x66B3261E)
            line.strokeCap = Paint.Cap.BUTT
            for (v in 0..240 step 4) { line.color = if (v > 200) 0xFF9B1C1C.toInt() else ink; line.strokeWidth = if (v % 20 == 0) 5f else 2f; l.ray(x, y, rad(v.toFloat()), if (v % 20 == 0) 213f else 219f, 238f) }
            line.strokeCap = Paint.Cap.ROUND
            for (v in 0..240 step 20) { val b = rad(v.toFloat()); l.type(v.toString(), x + 182f * cos(b), y + 182f * sin(b) + 11f, 31f, if (v > 200) 0xFF9B1C1C.toInt() else ink, 1, medium) }
            // Ortadaki işlemeli daire
            l.disc(x, y, 142f, sweep(x, y, 60f, *gold)); l.disc(x, y, 137f, radial(x, y - 20f, 170f, 0f to "#FFFCF0", 1f to "#E2D3AC"))
            l.save(); path.rewind(); path.addCircle(x, y, 134f, Path.Direction.CW); l.clipPath(path); line.color = 0x33806233; line.strokeWidth = 1.1f
            for (i in 0 until 40) { l.save(); l.rotate(i * 9f, x, y); box.set(x - 134f, y - 52f, x + 134f, y + 52f); l.drawOval(box, line); l.restore() }
            l.restore()
            // Hız penceresi
            l.round(x - 78f, y + 154f, x + 78f, y + 218f, 12f, 0xFFB99B62.toInt()); l.round(x - 71f, y + 161f, x + 71f, y + 211f, 8f, 0xFF120D07.toInt())
            // Analog saat ve pusula
            for ((gx, gy) in listOf(mid - 142f to top + 68f, mid - 142f to top + 168f)) {
                shadow(fill, 8f, 4f, 0x80000000.toInt()); l.disc(gx, gy, 48f, 0xFF6B5330.toInt()); fill.clearShadowLayer(); l.disc(gx, gy, 48f, sweep(gx, gy, 30f, *gold)); l.disc(gx, gy, 43f, radial(gx - 8f, gy - 10f, 60f, 0f to "#FFFDF4", 1f to "#DCCB9E"))
                for (i in 0 until 12) { line.color = ink; line.strokeWidth = if (i % 3 == 0) 3f else 1.4f; l.ray(gx, gy, i / 12f * TAU, 34f, 40f) }
            }
            val s = 148f
            shadow(fill, 14f, 6f, 0x99000000.toInt()); l.round(mid - s / 2 - 8f, top + 34f, mid + s / 2 + 8f, top + 50f + s, 14f, 0xFF8D7140.toInt()); fill.clearShadowLayer()
            fill.color = Color.BLACK; fill.shader = linear(mid - s / 2, top, mid + s / 2, top + s, 0f to "#FFF6DC", 0.4f to "#A98A50", 0.7f to "#F0DDAF", 1f to "#8D7140"); l.drawRoundRect(box, 14f, 14f, fill); fill.shader = null
            l.art(m, mid - s / 2, top + 42f, s, 8f, false)
            l.sign(m, mid + 150f, top + 78f, 42f)
        }
        scene(c, area) {
            c.type(if (m.hasFix) speed.roundToInt().toString() else "–", x + 8f, y + 201f, 46f, if (m.over) 0xFFFF7A6A.toInt() else 0xFFFFF3D6.toInt(), 2, medium); c.type(if (m.hasFix) "km/h" else "GPS", x + 14f, y + 200f, 22f, 0xFFD9C79C.toInt())
            // Saat: gerçek saat, akrep ve yelkovan
            val hm = m.clock.split(':').mapNotNull { it.toIntOrNull() }
            val gx = mid - 142f
            if (hm.size == 2) { line.color = ink; line.strokeWidth = 4f; c.ray(gx, top + 68f, ((hm[0] % 12 + hm[1] / 60f) / 12f - 0.25f) * TAU, 0f, 20f); line.strokeWidth = 2.6f; c.ray(gx, top + 68f, (hm[1] / 60f - 0.25f) * TAU, 0f, 31f) }
            c.disc(gx, top + 68f, 4f, ink)
            // Pusula: kırmızı uç kuzey
            m.heading?.let { hd -> val n = (-hd / 360f - 0.25f) * TAU; line.strokeWidth = 5f; line.color = 0xFFB3261E.toInt(); c.ray(gx, top + 168f, n, 0f, 30f); line.color = ink; c.ray(gx, top + 168f, n + PI.toFloat(), 0f, 26f) }
            c.disc(gx, top + 168f, 4.5f, ink); c.type("K", gx, top + 141f, 15f, 0xFF9B1C1C.toInt(), 1, bold)
            c.type(Format.km(m.tripMeters), mid + 150f, top + 156f, 28f, ink, 1, bold, max = 150f); c.type(Format.minutes(m.tripMinutes), mid + 150f, top + 188f, 24f, soft, 1, max = 150f)
            val room = 2 * min(mid - 664f, right - mid - 24f)
            c.type(m.title, mid, top + 250f, 36f, ink, 1, bold, max = room); c.type(m.subtitle, mid, top + 283f, 26f, soft, 1, max = room)
            c.progress(m, mid - 170f, top + 306f, 350f, 0xFF7A5F33.toInt(), false, 0x4D503A14)
            c.flat(m, mid, top + 368f, 112f, 1.2f, ink)
            // Kırmızı ibre ve gölgesi
            for (pass in 0..1) {
                c.save(); c.translate(x + if (pass == 0) 5f else 0f, y + if (pass == 0) 9f else 0f); c.rotate(DashRenderer.angle(speed))
                path.rewind(); path.moveTo(-62f, -8f); path.lineTo(226f, -1.5f); path.lineTo(226f, 1.5f); path.lineTo(-62f, 8f); path.close(); fill.color = 0x40301C06
                if (pass == 1) { fill.color = Color.BLACK; fill.shader = keep("needle") { linear(0f, -8f, 0f, 8f, 0f to "#FF6A5E", 0.5f to "#D3201C", 1f to "#7E0B0A") } }; c.drawPath(path, fill); fill.shader = null; c.restore()
            }
        }
        layer(1, c, area) { l ->
            shadow(fill, 10f, 5f, 0x99000000.toInt()); l.disc(x, y, 30f, 0xFF5A4320.toInt()); fill.clearShadowLayer(); l.disc(x, y, 30f, metalGold(x, y)); l.disc(x, y, 9f, 0xFF8D7140.toInt()); l.shine(x, y, rr - 30f)
        }
    }

    private fun metalGold(x: Float, y: Float) = sweep(x, y, 20f, 0f to "#FFF6DC", 0.15f to "#A98A50", 0.3f to "#F6E6BC", 0.5f to "#9A7C45", 0.65f to "#FFF3D2", 0.82f to "#A98A50", 1f to "#FFF6DC")

    /** Kök ceviz: budaklar etrafında halkalanan damarlar. */
    private fun Canvas.burl() {
        paint(linear(0f, 0f, w, h, 0f to "#7A4322", 0.5f to "#552B12", 1f to "#341808"))
        val rnd = kotlin.random.Random(31)
        for (n in 0 until 70) {
            val cx = rnd.nextFloat() * w * 1.1f - w * 0.05f; val cy = rnd.nextFloat() * h * 1.3f - h * 0.15f; val size = 26f + rnd.nextFloat() * 90f; val f = rnd.nextFloat() * 6f
            for (k in 1..7) {
                path.rewind()
                for (i in 0..36) { val a = i / 36f * TAU; val q = size * k / 7f * (1f + 0.18f * sin(a * 3 + f) + 0.10f * sin(a * 5 + f * 2 + k * 0.4f)); val px = cx + q * cos(a) * 1.5f; val py = cy + q * sin(a); if (i == 0) path.moveTo(px, py) else path.lineTo(px, py) }
                line.color = if (k % 2 == 0) Color.argb(30 + rnd.nextInt(34), 28, 10, 2) else Color.argb(14 + rnd.nextInt(24), 226, 146, 78); line.strokeWidth = 1.5f + rnd.nextFloat() * 4f; drawPath(path, line)
            }
            if (n % 3 == 0) disc(cx, cy, 3f + rnd.nextFloat() * 5f, 0x73180802)
        }
        paint(linear(0f, 0f, 0f, h, 0f to "#40FFD9A0", 0.28f to "#00FFD9A0", 0.29f to "#00000000", 1f to "#8C000000"))
    }

    // ---------------- Kinetik ----------------

    private fun kinetic(c: Canvas, area: RectF, m: DashModel, speed: Float) {
        val top = h - 152f; val base = h * 0.565f; val x0 = 60f; val x1 = w - 40f
        val warm = if (m.over) 0xFFFF4A3A.toInt() else 0xFFFFB27A.toInt()
        fun curve(t: Float): Float { val e = ((t - 0.42f) / 0.26f).coerceIn(0f, 1f); return base + 32f - 104f * (e * e * (3 - 2 * e)) }
        fun trace(to: Float) { path.rewind(); var t = 0f; while (t <= to) { val px = x0 + (x1 - x0) * t; if (t == 0f) path.moveTo(px, curve(t)) else path.lineTo(px, curve(t)); t += 0.01f } }
        layer(0, c, area) { l ->
            l.paint(radial(w * 0.3f, h * 0.35f, 950f, 0f to if (m.over) "#3A1618" else "#20262E", 0.55f to "#10141A", 1f to "#07090C"))
            trace(1f); line.color = Color.BLACK; line.shader = LinearGradient(x0, 0f, x1, 0f, intArrayOf(0x00FFFFFF, 0x40FFFFFF, 0x40FFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP); line.strokeWidth = 2.5f; l.drawPath(path, line); line.shader = null
            l.panel(24f, top, w - 24f, h - 24f, 26f); l.art(m, 44f, top + 17f, 94f, 14f, false)
        }
        scene(c, area) {
            val s = if (m.hasFix) speed.roundToInt().toString() else "–"
            val size = 262f
            text.typeface = medium; text.textSize = size; val wide = text.measureText(s)
            c.sprite("kin|$s|${m.over}", 112f, base - 8f, -20f, -size * 0.85f, wide + 30f, 40f) {
                text.typeface = medium; text.textSize = size; text.textAlign = Paint.Align.LEFT; text.color = Color.BLACK
                text.shader = if (m.over) linear(0f, -size * 0.72f, 0f, 0f, 0f to "#FFE3DE", 0.45f to "#FF8A7D", 0.5f to "#C8332A", 1f to "#FF9A8C") else linear(0f, -size * 0.72f, 0f, 0f, 0f to "#F4F6F8", 0.42f to "#9AA3AC", 0.5f to "#5C656E", 0.72f to "#A9B2BB", 1f to "#E8ECEF")
                text.setShadowLayer(14f, 0f, 8f, 0xCC000000.toInt()); drawText(s, 0f, 0f, text); text.clearShadowLayer(); text.shader = null
                text.style = Paint.Style.STROKE; text.strokeWidth = 1.5f; text.color = white(0.35f); drawText(s, 0f, 0f, text); text.style = Paint.Style.FILL
            }
            val after = 112f + wide + 26f
            c.sign(m, after + 46f, base - 150f, 46f); c.unit(m, after + 44f, base - 12f, 38f, 0xFF9AA3AC.toInt())
            // Işık çizgisi hızla uzar
            trace(max(0.02f, min(1f, speed / DashRenderer.SCALE_MAX)))
            for (i in 5 downTo 0) { line.color = Color.BLACK; line.shader = keep("trace") { LinearGradient(x0, 0f, x1, 0f, intArrayOf(warm and 0xFFFFFF, warm, 0xFFFFFFFF.toInt(), 0xFF7FC4F0.toInt()), floatArrayOf(0f, 0.2f, 0.45f, 0.8f), Shader.TileMode.CLAMP) }; line.alpha = if (i == 0) 255 else 22; line.strokeWidth = 4f + i * 7f; c.drawPath(path, line) }
            line.shader = null; line.alpha = 255
            val rx = w - 218f
            c.type(Format.km(m.tripMeters), rx, base - 98f, 58f, Color.WHITE, 1, medium, max = 330f); c.type(Format.minutes(m.tripMinutes), rx, base - 12f, 38f, 0xFF9AA3AC.toInt(), 1, max = 300f)
            c.bar(m, top, 0xFFE3E8ED.toInt(), 0xFF9AA3AC.toInt(), 0f)
        }
    }

    // ---------------- Buzlu cam (açık harita) ----------------

    private fun glassMap(c: Canvas, area: RectF, m: DashModel, speed: Float) {
        val x = 226f; val y = 246f; val rr = 190f; val top = h - 152f; val ink = 0xFF1E3550.toInt(); val soft = 0xFF5B6F86.toInt()
        val tone = if (m.over) 0xFFE5383B.toInt() else 0xFF2F7FE0.toInt()
        layer(0, c, area) { l ->
            if (!map) l.sampleMap(w * 0.57f, h * 0.52f, true)
            shadow(fill, 34f, 12f, 0x66203A58); l.disc(x, y, rr, 0xE6F3F8FC.toInt()); fill.clearShadowLayer()
            l.disc(x, y, rr, linear(x - rr, y - rr, x + rr, y + rr, 0f to "#F2FFFFFF", 0.5f to "#BFE3EFF8", 1f to "#E6FFFFFF"))
            line.color = white(0.95f); line.strokeWidth = 4f; l.drawCircle(x, y, rr - 2f, line); line.color = 0x332A4A6C; line.strokeWidth = 1.5f; l.drawCircle(x, y, rr, line)
            line.strokeCap = Paint.Cap.BUTT
            for (v in 0..240 step 4) { val b = v % 20 == 0; line.color = if (b) ink else 0x99476180.toInt(); line.strokeWidth = if (b) 3.5f else 1.6f; l.ray(x, y, rad(v.toFloat()), if (b) 160f else 166f, 174f); if (v % 40 == 0) l.type(v.toString(), x + 136f * cos(rad(v.toFloat())), y + 136f * sin(rad(v.toFloat())) + 9f, 25f, ink, 1, medium) }
            line.strokeCap = Paint.Cap.ROUND
            shadow(fill, 24f, 8f, 0x4D203A58); l.round(24f, top, w - 24f, h - 24f, 30f, 0xEBF7FAFD.toInt()); fill.clearShadowLayer(); line.color = white(0.95f); line.strokeWidth = 2.5f; l.drawRoundRect(box, 30f, 30f, line)
            l.art(m, 44f, top + 17f, 94f, 16f, false)
        }
        scene(c, area) {
            c.wedge(x, y, 94f, 176f, speed, tone); val b = rad(speed)
            line.color = tone; line.strokeWidth = 6f; c.ray(x, y, b, 98f, 178f)
        }
        layer(1, c, area) { l ->
            shadow(fill, 18f, 6f, 0x40203A58); l.disc(x, y, 96f, 0xFFF9FCFE.toInt()); fill.clearShadowLayer(); l.sign(m, x, y + 146f, 36f)
        }
        scene(c, area) {
            c.type(if (m.hasFix) speed.roundToInt().toString() else "–", x, y + 24f, 92f, if (m.over) 0xFFC4202B.toInt() else ink, 1, bold); c.unit(m, x, y + 58f, 27f, soft)
            val room = w - 160f - 560f
            c.type(m.title, 160f, top + 48f, 36f, ink, 0, bold, max = room); c.type(m.subtitle, 160f, top + 81f, 26f, soft, max = room)
            c.progress(m, 160f, top + 100f, room, tone, false, 0x26203A58)
            c.flat(m, w - 400f, top + 64f, 104f, 1.15f, ink)
            c.type(Format.km(m.tripMeters), w - 140f, top + 58f, 34f, ink, 1, bold, max = 190f); c.type(Format.minutes(m.tripMinutes), w - 140f, top + 94f, 27f, soft, 1, max = 190f)
        }
    }

    // ---------------- 3B navigasyon ----------------

    private fun spatial(c: Canvas, area: RectF, m: DashModel, speed: Float) {
        val x = 226f; val y = h / 2 + 20f; val l0 = w - 322f; val px = w - 176f; val top = h / 2 - 190f; val low = h / 2 + 206f
        val tone = if (m.over) 0xFFFF4A4A.toInt() else 0xFF58B4FF.toInt(); val soft = 0xFFB4C6DC.toInt()
        layer(0, c, area) { l ->
            if (!map) l.sampleMap(w * 0.5f, h * 0.6f, false)
            fill.color = Color.BLACK; fill.shader = radial(x, y, 380f, 0f to "#F2050B16", 0.55f to "#D9050B16", 1f to "#00050B16"); l.drawRect(-w, -h, 2 * w, 2 * h, fill); fill.shader = null
            l.dial(x, y, 198f, white(0.92f), 30)
            shadow(fill, 34f, 12f, Color.BLACK); l.round(l0, top, w - 30f, low, 30f, 0xCC1A2638.toInt()); fill.clearShadowLayer()
            fill.color = Color.BLACK; fill.shader = linear(l0, top, w - 30f, low, 0f to "#47FFFFFF", 0.5f to "#14FFFFFF", 1f to "#0AFFFFFF"); l.drawRoundRect(box, 30f, 30f, fill); fill.shader = null
            line.color = white(0.28f); line.strokeWidth = 2f; l.drawRoundRect(box, 30f, 30f, line)
            l.art(m, px - 68f, top + 26f, 136f, 14f)
            l.sign(m, x, y + 160f, 40f)
            if (m.heading != null) { l.disc(w / 2 + 128f, 78f, 46f, 0x99060C18.toInt()); line.color = white(0.55f); line.strokeWidth = 2f; l.drawCircle(w / 2 + 128f, 78f, 42f, line) }
        }
        scene(c, area) {
            c.wedge(x, y, 120f, 196f, speed, tone); val b = rad(speed); line.color = Color.WHITE; line.strokeWidth = 5f; c.ray(x, y, b, 118f, 200f)
            c.speed(m, speed, x, y + 30f, 108f, 12f); c.unit(m, x, y + 66f, 28f, soft)
            m.heading?.let { c.needle(w / 2 + 128f, 78f, 30f, it) }
            c.type(m.title, px, top + 204f, 32f, Color.WHITE, 1, bold, max = 256f); c.type(m.subtitle, px, top + 237f, 25f, soft, 1, max = 250f)
            c.progress(m, px - 112f, top + 256f, 224f, Color.WHITE, false)
            c.flat(m, px, top + 310f, 88f, 1.05f, Color.WHITE)
            c.type("${Format.km(m.tripMeters)} • ${Format.minutes(m.tripMinutes)}", px, low - 20f, 25f, soft, 1, medium, max = 262f)
        }
    }

    // ---------------- Elektrik performans ----------------

    private fun performance(c: Canvas, area: RectF, m: DashModel, speed: Float, time: Float, road: Float) {
        val top = h - 152f; val x = 226f; val y = 262f; val mx = w - 226f; val cx = w / 2; val hz = h * 0.27f
        val tone = if (m.over) 0xFFFF4A4A.toInt() else 0xFF37D6FF.toInt(); val soft = 0xFFA6C3DE.toInt()
        fun d(t: Float) = 0.03f + t * 0.97f
        fun py(t: Float) = hz + (h - hz) * t
        fun Canvas.lane(a: Float, b: Float, t0: Float, t1: Float, color: Int, s: Shader? = null) { path.rewind(); path.moveTo(cx + a * d(t0), py(t0)); path.lineTo(cx + b * d(t0), py(t0)); path.lineTo(cx + b * d(t1), py(t1)); path.lineTo(cx + a * d(t1), py(t1)); path.close(); fill.color = color; fill.shader = s; drawPath(path, fill); fill.shader = null }
        layer(0, c, area) { l ->
            l.paint(if (m.over) linear(0f, 0f, 0f, h, 0f to "#14060A", 0.27f to "#4A141C", 0.3f to "#1C080C", 1f to "#0A0406") else linear(0f, 0f, 0f, h, 0f to "#030A18", 0.27f to "#0E3560", 0.3f to "#07182E", 1f to "#030A16"))
            l.save(); l.translate(cx, hz); l.scale(1f, 0.14f); l.glow(0f, 0f, 420f, (tone and 0xFFFFFF) or 0x99000000.toInt()); l.restore()
            l.lane(-620f, 620f, 0f, 1.3f, Color.BLACK, linear(0f, hz, 0f, h, 0f to "#000B1E36", 0.35f to "#0B1E36", 1f to "#122B48"))
            for (s in intArrayOf(-1, 1)) { l.lane(s * 612f - 7f, s * 612f + 7f, 0f, 1.3f, 0x80A9CDEB.toInt()); l.lane(s * 206f - 10f, s * 206f + 10f, 0.02f, 1.3f, (tone and 0xFFFFFF) or 0x26000000) }
            l.lane(-92f, 92f, 0f, 0.62f, Color.BLACK, LinearGradient(0f, hz, 0f, py(0.62f), (tone and 0xFFFFFF) or 0x33000000, (tone and 0xFFFFFF) or 0xB3000000.toInt(), Shader.TileMode.CLAMP))
            l.dial(x, y, 206f, 0xFFD5ECFF.toInt(), 28)
            for (i in 0..2) { line.color = (0x4AA8E8) or ((0x66 - i * 0x1C) shl 24); line.strokeWidth = 3f - i * 0.8f; l.arc(mx, y, 206f - i * 9f, 0f, 240f, 3f - i * 0.8f, line.color) }
            l.sign(m, x, y + 158f, 38f)
        }
        scene(c, area) {
            for (i in 0 until 9) { val t = ((i + road) / 9f).pow(2.3f); for (s in intArrayOf(-1, 1)) c.lane(s * 206f - 5f, s * 206f + 5f, t, t + 0.09f * kotlin.math.sqrt(t) + 0.003f, (tone and 0xFFFFFF) or ((90 + 150 * t).toInt().coerceAtMost(240) shl 24)) }
            // Arabanın çevresinde yayılan halkalar
            val gy = top - 26f
            for (i in 0..2) { val q = ((time * 0.25f + i / 3f) % 1f); line.color = (tone and 0xFFFFFF) or (((1 - q) * 150).toInt() shl 24); line.strokeWidth = 2.5f; box.set(cx - 90f - q * 130f, gy - 26f - q * 38f, cx + 90f + q * 130f, gy + 26f + q * 38f); c.drawOval(box, line) }
            c.wedge(x, y, 132f, 204f, speed, tone); c.beam(x, y, 206f, speed, 5f, tone, null)
            c.speed(m, speed, x, y + 28f, 108f, 13f); c.unit(m, x, y + 64f, 28f, soft)
        }
        layer(1, c, area) { l ->
            l.sedan(cx, top - 6f, 0.86f)
            l.panel(24f, top, w - 24f, h - 24f, 26f, tone); l.art(m, 44f, top + 17f, 94f, 14f, false)
        }
        scene(c, area) {
            c.type(Format.km(m.tripMeters), mx, y - 8f, 50f, Color.WHITE, 1, bold, max = 330f); c.type(Format.minutes(m.tripMinutes), mx, y + 38f, 34f, soft, 1, max = 300f); c.type(average(m), mx, y + 128f, 27f, soft, 1, medium, max = 260f)
            c.bar(m, top, tone, soft, time, true)
        }
    }

    // ---------------- Gece görüşü ----------------

    private fun night(c: Canvas, area: RectF, m: DashModel, speed: Float, road: Float) {
        val top = h - 152f; val hz = h * 0.45f; val cx = w / 2; val soft = 0xFFB4C2D4.toInt()
        fun d(t: Float) = 0.03f + t * 0.97f
        fun py(t: Float) = hz + (h - hz) * t
        fun Canvas.lane(a: Float, b: Float, t0: Float, t1: Float, color: Int) { path.rewind(); path.moveTo(cx + a * d(t0), py(t0)); path.lineTo(cx + b * d(t0), py(t0)); path.lineTo(cx + b * d(t1), py(t1)); path.lineTo(cx + a * d(t1), py(t1)); path.close(); fill.color = color; drawPath(path, fill) }
        layer(0, c, area) { l ->
            l.paint(linear(0f, 0f, 0f, hz, 0f to "#050B18", 0.5f to "#0C1A33", 1f to "#2A4468"))
            val rnd = kotlin.random.Random(8)
            repeat(90) { val v = rnd.nextFloat(); l.disc(rnd.nextFloat() * w, rnd.nextFloat() * hz * 0.8f, 0.6f + v * v * 1.8f, white(0.2f + rnd.nextFloat() * 0.7f)) }
            // Hilal: ayı gökyüzü renginde ikinci daire keser
            l.glow(238f, 108f, 130f, 0x4DC4D8F5); l.save(); path.rewind(); path.addCircle(256f, 96f, 32f, Path.Direction.CW); l.clipOutPath(path); l.disc(238f, 108f, 36f, radial(226f, 118f, 60f, 0f to "#FFFFFF", 1f to "#BFCBDD")); l.restore()
            for (k in 0..2) {
                path.rewind(); path.moveTo(-w, hz + 6f); var px = -40f
                while (px <= w + 40f) { val e = abs(px - cx) / cx; path.lineTo(px, hz + 4f - (0.18f + e) * (66f - k * 18f) * (0.62f + 0.38f * sin(px / (118f - k * 17f) + k * 2.1f))); px += 16f }
                path.lineTo(2 * w, hz + 6f); path.close(); fill.color = intArrayOf(0xFF20385A.toInt(), 0xFF14263F.toInt(), 0xFF0B1729.toInt())[k]; l.drawPath(path, fill)
            }
            fill.color = Color.BLACK; fill.shader = linear(0f, hz, 0f, h, 0f to "#16273F", 0.3f to "#0B1524", 1f to "#060B13"); l.drawRect(-w, hz, 2 * w, 2 * h, fill); fill.shader = null
            path.rewind(); path.moveTo(cx - 700f * d(0f), hz); path.lineTo(cx + 700f * d(0f), hz); path.lineTo(cx + 700f * d(1.3f), py(1.3f)); path.lineTo(cx - 700f * d(1.3f), py(1.3f)); path.close()
            fill.color = Color.BLACK; fill.shader = linear(0f, hz, 0f, h, 0f to "#2A3B52", 0.3f to "#1C2736", 1f to "#232D3A"); l.drawPath(path, fill); fill.shader = null
            l.save(); l.clipPath(path); repeat(1500) { val t = rnd.nextFloat().pow(1.4f) * 1.1f; line.strokeWidth = 0.6f + 2f * t; line.color = if (it % 2 == 0) white(0.05f) else 0x26000000; l.drawPoint(cx + (rnd.nextFloat() * 2 - 1) * 700f * d(t), py(t), line) }
            l.save(); l.translate(cx, py(0.34f)); l.scale(1f, 0.34f); l.glow(0f, 0f, 360f, 0x66E4EEFF); l.restore(); l.restore()
            for (s in intArrayOf(-1, 1)) {
                l.lane(s * 640f - 6f, s * 640f + 6f, 0f, 1.3f, 0xA6D9E4F0.toInt())
                // Çelik bariyer ve ayakları
                for (i in 0 until 12) { val t = (i / 11f).pow(2.2f) * 1.1f + 0.01f; val gx = cx + s * 790f * d(t); line.color = 0xFF3A4A60.toInt(); line.strokeWidth = 14f * d(t); l.drawLine(gx, py(t), gx, py(t) - 96f * d(t), line) }
                for (i in 0..1) { val a = 104f - i * 40f; path.rewind(); path.moveTo(cx + s * 790f * d(0f), hz - a * d(0f)); path.lineTo(cx + s * 790f * d(1.2f), py(1.2f) - a * d(1.2f)); path.lineTo(cx + s * 790f * d(1.2f), py(1.2f) - (a - 26f) * d(1.2f)); path.lineTo(cx + s * 790f * d(0f), hz - (a - 26f) * d(0f)); path.close(); fill.color = Color.BLACK; fill.shader = linear(0f, hz - 40f, 0f, h, 0f to "#4A5C74", 0.4f to "#7C8DA3", 1f to "#3E4D61"); l.drawPath(path, fill); fill.shader = null }
            }
        }
        scene(c, area) {
            for (i in 0 until 10) { val t = ((i + road) / 10f).pow(2.3f); for (s in intArrayOf(-1, 1)) c.lane(s * 214f - 7f, s * 214f + 7f, t, t + 0.10f * kotlin.math.sqrt(t) + 0.002f, Color.argb((255 * (0.35f + t).coerceAtMost(0.92f)).toInt(), 236, 242, 250)) }
        }
        layer(1, c, area) { l -> l.sedan(cx, top - 10f, 0.72f); l.panel(24f, top, w - 24f, h - 24f, 26f); l.art(m, 44f, top + 17f, 94f, 14f, false); l.sign(m, cx + 204f, 164f, 44f) }
        scene(c, area) {
            c.speed(m, speed, cx, 206f, 140f, 12f); c.unit(m, cx, 246f, 32f, 0xFFD6E0EC.toInt())
            c.type(Format.km(m.tripMeters), w - 200f, hz + 24f, 46f, Color.WHITE, 1, medium, glow = 6f, max = 320f); c.type(Format.minutes(m.tripMinutes), w - 200f, hz + 66f, 32f, soft, 1, max = 300f)
            c.bar(m, top, 0xFFDDE5EE.toInt(), soft, 0f)
        }
    }

    // ---------------- Siber ekran ----------------

    private fun cyber(c: Canvas, area: RectF, m: DashModel, speed: Float, time: Float) {
        val top = h - 152f; val cx = w / 2; val y0 = 96f; val y1 = top - 34f; val on = if (m.over) 0xFFFF6A55.toInt() else 0xFF46F0DC.toInt()
        fun dim(a: Int) = (on and 0xFFFFFF) or (a shl 24)
        val gl = 112f; val gr = 350f; val rx = w - 252f
        // Yüksek ekranda içerik çerçevenin ortasında dursun
        val yc = y0 + (y1 - y0 - 348f) / 2; val ry = yc + 108f
        layer(0, c, area) { l ->
            l.paint(if (m.over) radial(cx, h * 0.4f, 800f, 0f to "#2A0C0A", 0.6f to "#100504", 1f to "#050202") else radial(cx, h * 0.4f, 800f, 0f to "#06242A", 0.6f to "#041216", 1f to "#020709"))
            line.strokeCap = Paint.Cap.BUTT
            for (s in intArrayOf(-1, 1)) {
                fun fx(v: Float) = cx + s * v
                val e = cx - 34f; val my = (y0 + y1) / 2
                // Dış çerçeve
                shadow(line, 14f, 0f, on); line.color = on; line.strokeWidth = 5f; path.rewind(); path.moveTo(fx(e - 86f), y0); path.lineTo(fx(e - 54f), y0); path.lineTo(fx(e), my - 24f); l.drawPath(path, line)
                path.rewind(); path.moveTo(fx(e - 86f), y1); path.lineTo(fx(e - 54f), y1); path.lineTo(fx(e), my + 24f); l.drawPath(path, line); line.clearShadowLayer()
                line.color = dim(0x40); line.strokeWidth = 16f; l.drawLine(fx(e - 40f), y0 + 46f, fx(e - 12f), my - 44f, line); l.drawLine(fx(e - 40f), y1 - 46f, fx(e - 12f), my + 44f, line)
                // Üst ve alt çizgiler, ortaya doğru köşeli
                for (v in 0..1) { val yy = if (v == 0) y0 else y1; val k = if (v == 0) 1 else -1
                    line.color = dim(0x99); line.strokeWidth = 2f; path.rewind(); path.moveTo(fx(e - 116f), yy); path.lineTo(fx(200f), yy); path.lineTo(fx(166f), yy + k * 34f); path.lineTo(fx(110f), yy + k * 34f); l.drawPath(path, line)
                    shadow(line, 12f, 0f, on); line.color = on; line.strokeWidth = 6f; path.rewind(); path.moveTo(fx(280f), yy + k * 3f); path.lineTo(fx(204f), yy + k * 3f); path.lineTo(fx(172f), yy + k * 35f); l.drawPath(path, line); line.clearShadowLayer()
                    line.color = dim(0x4D); line.strokeWidth = 3f; for (i in 0 until 14) l.drawLine(fx(e - 130f - i * 8f), yy + k * 10f, fx(e - 136f - i * 8f), yy + k * 20f, line) }
            }
            // Grafik ızgarası
            line.color = dim(0x26); line.strokeWidth = 1.4f
            for (i in 0..4) l.drawLine(gl, yc + 54f + i * 34f, gr, yc + 54f + i * 34f, line); for (i in 0..5) l.drawLine(gl + i * (gr - gl) / 5, yc + 54f, gl + i * (gr - gl) / 5, yc + 190f, line)
            l.type("Hız, son 2 dakika", gl, yc + 42f, 21f, dim(0xCC), 0, regular)
            // Radar
            for (q in floatArrayOf(66f, 46f, 26f)) { line.color = dim(if (q > 60f) 0xB3 else 0x59); line.strokeWidth = if (q > 60f) 2.5f else 1.5f; l.drawCircle(rx, ry, q, line) }
            line.color = dim(0x59); l.drawLine(rx - 74f, ry, rx + 74f, ry, line); l.drawLine(rx, ry - 74f, rx, ry + 74f, line)
            fill.color = dim(0x14); for (i in 0..2) for (k in "abcdefg") l.seg(cx, yc + 96f, i, k)
            line.strokeCap = Paint.Cap.ROUND
            l.sign(m, cx, 72f, 40f)
            shadow(fill, 18f, 0f, on); l.round(24f, top, w - 24f, h - 24f, 24f, if (m.over) 0xFF170807.toInt() else 0xFF06181B.toInt()); fill.clearShadowLayer(); line.color = dim(0xB3); line.strokeWidth = 2.5f; l.drawRoundRect(box, 24f, 24f, line)
            l.art(m, 44f, top + 17f, 94f, 14f, false)
        }
        scene(c, area) {
            // Gerçek hız geçmişi
            val hs = m.history
            if (hs.size > 1) {
                val most = max(60f, hs.max() * 1.15f); val g0 = yc + 190f; fun gy(v: Float) = g0 - 136f * (v / most).coerceIn(0f, 1f)
                val step = (gr - gl) / 119f; val sx = gr - (hs.size - 1) * step
                path.rewind(); hs.forEachIndexed { i, v -> if (i == 0) path.moveTo(sx, gy(v)) else path.lineTo(sx + i * step, gy(v)) }
                line.color = dim(0x40); line.strokeWidth = 9f; c.drawPath(path, line); line.color = on; line.strokeWidth = 3f; c.drawPath(path, line)
                path.lineTo(gr, g0); path.lineTo(sx, g0); path.close(); fill.color = Color.BLACK; fill.shader = keep("hist") { LinearGradient(0f, g0 - 136f, 0f, g0, dim(0x73), dim(0x05), Shader.TileMode.CLAMP) }; c.drawPath(path, fill); fill.shader = null
                val lim = m.limit; if (lim != null && lim > 0 && lim < most) { line.color = 0xCCFF5A4A.toInt(); line.strokeWidth = 2f; c.drawLine(gl, gy(lim.toFloat()), gr, gy(lim.toFloat()), line) }
                c.type("En yüksek ${hs.max().roundToInt()} km/h", gl, yc + 270f, 24f, dim(0xD9), 0, medium, max = gr - gl)
            } else c.type("Sürüş başlayınca dolar", gl, yc + 128f, 20f, dim(0x99), 0, max = gr - gl)
            c.type(average(m), gl, yc + 234f, 24f, dim(0xD9), 0, medium, max = gr - gl)
            // Rakamlar
            val s = if (m.hasFix) speed.roundToInt().toString().padStart(3) else "---"
            c.sprite("cy|$s|$on", cx, yc + 96f, -300f, -40f, 300f, 250f) { for (i in 0..2) for (k in when (s[i]) { '-' -> "g"; ' ' -> ""; else -> digits[s[i] - '0'] }) { for (g in 3 downTo 1) { line.color = dim(0x1A); line.strokeWidth = g * 9f; seg(0f, 0f, i, k, line) }; fill.color = on; seg(0f, 0f, i, k) } }
            c.unit(m, cx, yc + 330f, 30f, dim(0xE6))
            // Pusula
            m.heading?.let { c.needle(rx, ry, 46f, it, on) }; c.disc(rx, ry, 6f, on)
            c.type(m.heading?.let { DIRECTIONS[((it + 22.5f) / 45f).toInt() % 8] } ?: "–", rx + 110f, ry + 12f, 36f, on, 1, bold, glow = 8f)
            c.type(Format.km(m.tripMeters), rx - 100f, ry + 128f, 29f, Color.WHITE, 0, bold, max = 118f); c.type(Format.minutes(m.tripMinutes), rx + 140f, ry + 128f, if (m.tripMinutes < 600) 27f else 21f, Color.WHITE, 2, medium, max = 122f)
            for (i in 0 until 16) { val lit = m.hasFix && i * 15 < speed; fill.color = if (!lit) dim(0x1F) else if (i > 12) 0xFFFF5A4A.toInt() else if (i > 8) 0xFFFFB648.toInt() else on; val bx = rx - 100f + i * 15f; c.drawRect(bx, ry + 146f, bx + 11f, ry + 168f, fill) }
            c.bar(m, top, on, dim(0xB3), time, true, on)
        }
    }

    private fun Canvas.seg(cx: Float, y: Float, i: Int, k: Char, p: Paint = fill) { save(); translate(cx - 164f + i * 118f, y); scale(0.62f, 0.62f); segment(k); drawPath(path, p); restore() }

    // ---------------- Ortak parçalar ----------------

    private companion object { val DIRECTIONS = arrayOf("K", "KD", "D", "GD", "G", "GB", "B", "KB") }

    private fun average(m: DashModel) = if (m.tripMinutes < 1) "Ort. –" else "Ort. ${(m.tripMeters / 1000 / (m.tripMinutes / 60.0)).roundToInt()} km/h"

    /** Dairesiz, büyük müzik düğmeleri. */
    private fun Canvas.flat(m: DashModel, x: Float, y: Float, gap: Float, k: Float, ink: Int) {
        fill.color = ink
        for (d in intArrayOf(-1, 1)) {
            val cx = x + d * gap; path.rewind(); path.moveTo(cx - 13f * d * k, y - 16f * k); path.lineTo(cx + 11f * d * k, y); path.lineTo(cx - 13f * d * k, y + 16f * k); path.close(); drawPath(path, fill)
            val e = cx + 12f * d * k; drawRect(min(e, e + 5f * d * k), y - 16f * k, max(e, e + 5f * d * k), y + 16f * k, fill)
        }
        if (m.playing) { round(x - 15f * k, y - 20f * k, x - 5f * k, y + 20f * k, 2.5f, ink); round(x + 5f * k, y - 20f * k, x + 15f * k, y + 20f * k, 2.5f, ink) }
        else { path.rewind(); path.moveTo(x - 13f * k, y - 21f * k); path.lineTo(x + 21f * k, y); path.lineTo(x - 13f * k, y + 21f * k); path.close(); drawPath(path, fill) }
        r.button(Tap.PREV, (x - gap) / K, y / K, 14f * k); r.button(Tap.PLAY, x / K, y / K, 14f * k); r.button(Tap.NEXT, (x + gap) / K, y / K, 14f * k)
    }

    /** Alttaki cam şeridin içi. [wave]: şarkı dalgası da çizilsin. */
    private fun Canvas.bar(m: DashModel, top: Float, tone: Int, soft: Int, time: Float, wave: Boolean = false, ink: Int = Color.WHITE) {
        val room = w - 164f - 400f; val names = if (wave) room - 250f else room
        type(m.title, 164f, top + 50f, 37f, ink, 0, bold, max = names); type(m.subtitle, 164f, top + 83f, 26f, soft, max = names)
        progress(m, 164f, top + 102f, room, tone, false)
        if (wave) wave(m, 164f + room - 226f, top + 52f, 226f, 28f, tone, time)
        flat(m, w - 212f, top + 64f, 118f, 1.2f, ink)
    }

    private fun Canvas.panel(l: Float, t: Float, rr: Float, b: Float, corner: Float, edge: Int = Color.WHITE) {
        shadow(fill, 24f, 4f, Color.BLACK); round(l, t, rr, b, corner, 0xE6141A22.toInt()); fill.clearShadowLayer()
        fill.color = Color.BLACK; fill.shader = linear(0f, t, 0f, b, 0f to "#2EFFFFFF", 0.5f to "#0FFFFFFF", 1f to "#08FFFFFF"); drawRoundRect(box, corner, corner, fill); fill.shader = null
        line.color = (edge and 0xFFFFFF) or 0x4D000000; line.strokeWidth = 2f; drawRoundRect(box, corner, corner, line)
    }

    /** Şarkıya özgü dalga deseni (ses verisi değil, süs): çalınan kısım parlak, çalarken hafifçe oynar. */
    private fun Canvas.wave(m: DashModel, x: Float, y: Float, length: Float, high: Float, tone: Int, time: Float) {
        val n = (length / 8f).toInt(); if (n < 4) return
        val seed = m.title.hashCode(); val p = r.part(m)
        line.strokeWidth = 4f
        for (i in 0 until n) {
            val k = i / (n - 1f); val hill = 0.25f + 0.75f * abs(sin(k * 9f + seed % 7)) * abs(sin(k * 3.1f + 0.4f))
            var a = high * hill * (0.35f + (noise(seed, i) and 63) / 97f); if (m.playing) a *= 0.8f + 0.25f * sin(time * 5f + i * 0.9f)
            line.color = if (m.durationMs <= 0 || k <= p) tone else (tone and 0xFFFFFF) or 0x59000000
            drawLine(x + i * 8f, y - max(1f, a), x + i * 8f, y + max(1f, a), line)
        }
    }

    /** İnce çizgili açık kadran: rakamlar 40'ar. */
    private fun Canvas.dial(x: Float, y: Float, rr: Float, ink: Int, size: Int) {
        arc(x, y, rr, 0f, 240f, 4f, (ink and 0xFFFFFF) or 0x59000000)
        line.strokeCap = Paint.Cap.BUTT
        for (v in 0..240 step 4) { val b = v % 20 == 0; line.color = if (b) ink else (ink and 0xFFFFFF) or 0x80000000.toInt(); line.strokeWidth = if (b) 3.5f else 1.6f; ray(x, y, rad(v.toFloat()), rr - if (b) 26f else 17f, rr - 6f); if (v % 40 == 0) type(v.toString(), x + (rr - 52f) * cos(rad(v.toFloat())), y + (rr - 52f) * sin(rad(v.toFloat())) + size * 0.36f, size.toFloat(), ink, 1, medium) }
        line.strokeCap = Paint.Cap.ROUND
    }

    /** Hıza kadar dolan, dışa doğru parlayan dilim. */
    private fun Canvas.wedge(x: Float, y: Float, inner: Float, outer: Float, speed: Float, tone: Int) {
        val sweep = DashRenderer.angle(speed) - 135f; if (sweep < 0.5f) return
        path.rewind(); box.set(x - outer, y - outer, x + outer, y + outer); path.arcTo(box, 135f, sweep, true); box.set(x - inner, y - inner, x + inner, y + inner); path.arcTo(box, 135f + sweep, -sweep, false); path.close()
        fill.color = Color.BLACK; fill.shader = keep("wedge") { android.graphics.RadialGradient(x, y, outer, intArrayOf(tone and 0xFFFFFF, tone and 0xFFFFFF, (tone and 0xFFFFFF) or 0x99000000.toInt()), floatArrayOf(0f, inner / outer, 1f), Shader.TileMode.CLAMP) }
        drawPath(path, fill); fill.shader = null
    }

    /** Pusula iğnesi: kırmızı (ya da [north]) uç kuzeyi gösterir. */
    private fun Canvas.needle(x: Float, y: Float, size: Float, heading: Float, north: Int = 0xFFFF4A4A.toInt()) {
        save(); translate(x, y); rotate(-heading)
        path.rewind(); path.moveTo(0f, -size); path.lineTo(size * 0.26f, 0f); path.lineTo(-size * 0.26f, 0f); path.close(); fill.color = north; drawPath(path, fill)
        path.rewind(); path.moveTo(0f, size); path.lineTo(size * 0.26f, 0f); path.lineTo(-size * 0.26f, 0f); path.close(); fill.color = white(0.75f); drawPath(path, fill); restore()
    }

    /** Arkadan görünen koyu gri sedan. [y] tekerleklerin bastığı yer. */
    private fun Canvas.sedan(x: Float, y: Float, k: Float) {
        save(); translate(x, y); scale(k, k)
        save(); scale(1f, 0.15f); disc(0f, 0f, 176f, radial(0f, 0f, 176f, 0f to "#F2000000", 0.65f to "#B3000000", 1f to "#00000000")); restore()
        round(-112f, -44f, -72f, 2f, 9f, 0xFF050607.toInt()); round(72f, -44f, 112f, 2f, 9f, 0xFF050607.toInt())
        // Kabin
        path.rewind(); path.moveTo(-96f, -94f); path.cubicTo(-76f, -136f, -60f, -156f, -34f, -160f); path.lineTo(34f, -160f); path.cubicTo(60f, -156f, 76f, -136f, 96f, -94f); path.close()
        fill.color = Color.BLACK; fill.shader = linear(0f, -160f, 0f, -94f, 0f to "#6A7480", 0.2f to "#39424C", 1f to "#1B2127"); drawPath(path, fill); fill.shader = null
        path.rewind(); path.moveTo(-80f, -97f); path.cubicTo(-64f, -132f, -52f, -147f, -32f, -150f); path.lineTo(32f, -150f); path.cubicTo(52f, -147f, 64f, -132f, 80f, -97f); path.close()
        fill.color = Color.BLACK; fill.shader = linear(-80f, -150f, 80f, -97f, 0f to "#0A0E13", 0.42f to "#33424F", 0.55f to "#121A21", 1f to "#06090C"); drawPath(path, fill); fill.shader = null
        // Gövde
        path.rewind(); path.moveTo(-122f, -26f); path.lineTo(-126f, -66f); path.cubicTo(-124f, -88f, -112f, -97f, -92f, -100f); path.lineTo(92f, -100f); path.cubicTo(112f, -97f, 124f, -88f, 126f, -66f); path.lineTo(122f, -26f); path.quadTo(118f, -10f, 100f, -10f); path.lineTo(-100f, -10f); path.quadTo(-118f, -10f, -122f, -26f); path.close()
        fill.color = Color.BLACK; fill.shader = linear(0f, -100f, 0f, -10f, 0f to "#8B96A2", 0.10f to "#56606B", 0.45f to "#2E363F", 0.75f to "#1B2026", 1f to "#0C0F12"); drawPath(path, fill); fill.shader = null
        line.color = white(0.5f); line.strokeWidth = 1.6f; path.rewind(); path.moveTo(-104f, -96f); path.quadTo(0f, -104f, 104f, -96f); drawPath(path, line)
        line.color = 0x80000000.toInt(); line.strokeWidth = 2f; path.rewind(); path.moveTo(-90f, -84f); path.lineTo(-70f, -48f); path.lineTo(70f, -48f); path.lineTo(90f, -84f); drawPath(path, line)
        // Stop lambaları ve ince ışık şeridi
        shadow(fill, 18f, 0f, 0xFFFF2A1E.toInt())
        for (s in intArrayOf(-1, 1)) { path.rewind(); path.moveTo(s * 123f, -78f); path.lineTo(s * 66f, -74f); path.lineTo(s * 70f, -64f); path.lineTo(s * 122f, -62f); path.close(); fill.color = 0xFFE8231C.toInt(); drawPath(path, fill); drawPath(path, fill) }
        fill.clearShadowLayer(); round(-68f, -71f, 68f, -67f, 2f, 0xFFB3201A.toInt())
        for (s in intArrayOf(-1, 1)) { line.color = 0xFFFFC9C2.toInt(); line.strokeWidth = 2.4f; drawLine(s * 118f, -71f, s * 76f, -69.5f, line) }
        round(-30f, -56f, 30f, -38f, 3f, 0xFFDCE2E7.toInt())
        // Tampon ve egzoz
        round(-104f, -30f, 104f, -10f, 8f, 0xFF0B0D10.toInt()); for (s in intArrayOf(-1, 1)) round(s * 78f - 17f, -25f, s * 78f + 17f, -15f, 4f, 0xFF7D8790.toInt())
        restore()
    }
}
