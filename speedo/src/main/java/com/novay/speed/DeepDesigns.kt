package com.novay.speed

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.text.TextPaint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Derinlikli tasarımlar: metal, ışıma, cam, 3 boyutlu şehir, şarkı kapağı.
 *
 * Pahalı parçalar (gölge, metal, bulanık zemin) iki katmana bir kez çizilip saklanır: arka ve ön. Her karede
 * yalnızca ikisinin arasındaki hareketli parça ile ibre, rakam ve yazılar çizilir.
 * Ölçüler en az 1140 x 630'luk bir sahneye göredir ([DashRenderer] sahnesinin 3 katı).
 */
internal class DeepDesigns(private val r: DashRenderer) {
    private companion object {
        const val K = 3f
        const val TAU = (2 * PI).toFloat()
        const val LEFT_ALIGN = 0
    }

    private var w = 1140f
    private var h = 630f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val image = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val box = RectF()
    private val add = PorterDuffXfermode(PorterDuff.Mode.ADD)

    private val regular = Typeface.DEFAULT
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val bold = Typeface.create("sans-serif", Typeface.BOLD)
    private val slanted = Typeface.create("sans-serif-black", Typeface.ITALIC)

    // ---------------- Katmanlar ----------------

    private class Layer(val bitmap: Bitmap, val area: RectF)
    private val layers = arrayOfNulls<Layer>(2)
    private var key: List<Any?> = emptyList()
    /** Her karede yeniden kurulmasın diye saklanan renk geçişleri. */
    private val shaders = HashMap<String, Shader>()
    private fun keep(name: String, make: () -> Shader) = shaders.getOrPut(name, make)

    private fun layer(i: Int, c: Canvas, area: RectF, draw: (Canvas) -> Unit) {
        val l = layers[i] ?: Layer(Bitmap.createBitmap(max(1, c.width), max(1, c.height), Bitmap.Config.ARGB_8888), RectF(area)).also {
            layers[i] = it
            val lc = Canvas(it.bitmap)
            lc.translate(area.left, area.top); lc.scale(area.width() / w, area.height() / h)
            draw(lc)
        }
        // Alan kayarken eski katman yeni yere çekilir, durunca yeniden çizilir
        c.save()
        c.translate(area.left, area.top)
        c.scale(area.width() / l.area.width(), area.height() / l.area.height())
        c.drawBitmap(l.bitmap, -l.area.left, -l.area.top, image)
        c.restore()
    }

    private fun scene(c: Canvas, area: RectF, draw: () -> Unit) {
        c.save(); c.translate(area.left, area.top); c.scale(area.width() / w, area.height() / h); draw(); c.restore()
    }

    private var lastRoad = 0f
    /** Geçilen sokak sayısı: yol başa sarınca aynı binalar yerinde zıplamasın. */
    private var block = 0

    /** [still]: alan yer değiştirmiyor. */
    fun draw(c: Canvas, area: RectF, d: Design, m: DashModel, speed: Float, time: Float, road: Float, still: Boolean) {
        w = r.w * K; h = r.h * K
        if (road < lastRoad - 0.5f) block++
        lastRoad = road
        val look = listOf(d, c.width, c.height, m.over, m.limit, m.cover)
        val k = look + RectF(area)
        if (k != key && (still || key.take(look.size) != look)) { key = k; layers.fill(null); shaders.clear() }
        when (d) {
            Design.NEON -> neon(c, area, m, speed, time)
            Design.CHROME -> chrome(c, area, m, speed)
            Design.COVER -> cover(c, area, m, speed)
            Design.SUNSET -> sunset(c, area, m, speed, road)
            Design.CITY -> city(c, area, m, speed, road)
            else -> electric(c, area, m, speed, road)
        }
    }

    // ---------------- 1. Neon ----------------

    private fun neon(c: Canvas, area: RectF, m: DashModel, speed: Float, time: Float) {
        val x = w - 325f; val y = h / 2; val oy = (h - 630f) / 2
        val hot = if (m.over) 0xFFFF3B3B.toInt() else 0xFFFF7A3D.toInt()
        layer(0, c, area) { l ->
            l.paint(radial(x, y, 900f, 0f to "#2A0F45", 0.45f to "#120A26", 1f to "#05040C"))
            l.glow(120f, 120f, 330f, 0x48FF4678); l.glow(480f, h - 20f, 360f, 0x4D286EFF)
        }
        scene(c, area) {
            line.xfermode = add
            line.color = Color.BLACK; line.shader = keep("ribbon") { linear(0f, 0f, x, 0f, 0f to "#8CFF8A3D", 0.55f to "#80FF3D9A", 1f to "#8C8C5CFF") }
            for (i in 0 until 26) {
                val k = i / 25f
                path.rewind()
                var px = -12f
                while (px <= x) {
                    val e = min(1f, max(0f, px / x)); val amp = 1 - e * 0.55f
                    val py = oy + 200f + sin(px / 170f + k * 1.3f + time * 0.9f) * 80f * amp + sin(px / 62f + k * 4f - time * 1.4f) * 22f * amp + (k - 0.5f) * 170f * (1 - e * 0.35f) + e * 80f
                    if (px < 0f) path.moveTo(px, py) else path.lineTo(px, py)
                    px += 14f
                }
                line.strokeWidth = if (i % 5 == 0) 2.8f else 1.2f
                c.drawPath(path, line)
                if (i % 5 == 0) { line.strokeWidth = 11f; line.alpha = 50; c.drawPath(path, line); line.alpha = 255 }
            }
            line.xfermode = null; line.shader = null
        }
        layer(1, c, area) { l ->
            l.shade(0f, oy + 330f, linear(0f, oy + 330f, 0f, h, 0f to "#0005040C", 0.45f to "#D105040C", 1f to "#F505040C"))
            shadow(fill, 78f, 0f, if (m.over) 0xFFE02040.toInt() else 0xFF7A3DFF.toInt()); l.disc(x, y, 272f, 0xFF0A0616.toInt()); fill.clearShadowLayer()
            for (i in 0 until 7) {
                line.color = Color.BLACK; line.shader = sweep(x, y, 115f + i * 7f, 0f to "#FF7A3D", 0.3f to "#FF2F7D", 0.6f to "#7B4DFF", 0.82f to "#33C6FF", 1f to "#FF7A3D")
                line.strokeWidth = 1.8f; l.drawCircle(x, y, 296f - i * 5.5f, line)
            }
            line.shader = null
            l.disc(x, y, 256f, radial(x, y - 60f, 330f, 0f to "#231338", 0.7f to "#0D0819", 1f to "#07040F"))
            line.strokeCap = Paint.Cap.BUTT
            for (v in 0..240 step 5) {
                val a = rad(v.toFloat()); val big = v % 20 == 0
                line.color = if (v > 200) 0xFFFF4A5A.toInt() else if (big) 0xE6FFFFFF.toInt() else 0x80FFFFFF.toInt(); line.strokeWidth = if (big) 4f else 1.8f
                l.ray(x, y, a, if (big) 218f else 226f, 238f)
                if (v % 40 == 0) l.type(v.toString(), x + 190f * cos(a), y + 190f * sin(a) + 9f, 26f, if (v > 200) 0xFFFF6A75.toInt() else 0xFFD8D2EA.toInt(), 1, medium)
            }
            line.strokeCap = Paint.Cap.ROUND
            l.arc(x, y, 250f, 0f, 240f, 9f, 0x14FFFFFF)
            l.art(m, 46f, oy + 300f, 176f, 20f)
            l.sign(m, w - 62f, 62f, 46f)
        }
        scene(c, area) {
            val ring = if (m.over) null else keep("ring") { sweep(x, y, 135f, 0f to "#FF2F7D", 0.28f to "#FF7A3D", 0.5f to "#FFC15C", 0.76f to "#FF3D6A", 1f to "#FF2F7D") }
            c.beam(x, y, 250f, speed, 11f, hot, ring)
            c.disc(x + 250f * cos(rad(speed)), y + 250f * sin(rad(speed)), 20f, 0x66FFB35C); c.disc(x + 250f * cos(rad(speed)), y + 250f * sin(rad(speed)), 12f, Color.WHITE)
            c.speed(m, speed, x, y + 48f, 168f, 24f); c.unit(m, x, y + 88f, 27f, 0xFFC9BFE6.toInt())
            c.type("${Format.km(m.tripMeters)}   ${Format.minutes(m.tripMinutes)}", x, y + 196f, 24f, Color.WHITE, 1, medium, max = 250f)
            val room = x - 296f - 248f - 14f
            c.type(m.title, 248f, oy + 352f, 44f, Color.WHITE, 0, bold, max = room)
            c.type(m.subtitle, 248f, oy + 394f, 29f, 0xFFD9B9D2.toInt(), max = room)
            c.progress(m, 248f, oy + 424f, room - 20f, hot, true)
            c.controls(m, 236f, oy + 552f, 118f, 1.1f, hot, 0xFF1B0710.toInt())
        }
    }

    // ---------------- 2. Krom ----------------

    private fun chrome(c: Canvas, area: RectF, m: DashModel, speed: Float) {
        val x = 345f; val y = h / 2; val R = 292f; val oy = (h - 630f) / 2
        val tone = 0xFFFF3322.toInt()
        val right = w - 50f
        layer(0, c, area) { l ->
            l.paint(carbon()); l.paint(linear(0f, 0f, w, h, 0f to "#1FFFFFFF", 0.35f to "#00FFFFFF", 0.36f to "#00000000", 1f to "#A6000000"))
            shadow(fill, 50f, 22f, Color.BLACK); l.disc(x, y, R, 0xFF111111.toInt()); fill.clearShadowLayer()
            l.disc(x, y, R, metal(x, y, -57f)); l.disc(x, y, R - 12.6f, metal(x, y, 120f)); l.disc(x, y, R - 22.5f, 0xFF050506.toInt())
            l.disc(x, y, R - 24f, radial(x, y + 40f, 330f, 0f to "#22262C", 0.55f to "#101215", 1f to "#030304"))
            line.strokeWidth = 5f; line.strokeCap = Paint.Cap.BUTT
            for (i in 0 until 180) { val a = i / 180f * TAU; line.color = white(0.01f + 0.03f * abs(sin(a * 2 + 0.6f))); l.ray(x, y, a, 96f, 170f) }
            shadow(line, 18f, 0f, tone); l.arc(x, y, 246f, 200f, 240f, 12f, 0xFFFF2A2A.toInt()); line.clearShadowLayer()
            for (v in 0..240 step 4) {
                val a = rad(v.toFloat()); val big = v % 20 == 0
                line.color = if (big) Color.WHITE else white(0.55f); line.strokeWidth = if (big) 5f else 2f
                if (big) shadow(line, 9f, 0f, 0xFFBFE4FF.toInt())
                l.ray(x, y, a, if (big) 222f else 236f, 252f); line.clearShadowLayer()
                if (big) l.type(v.toString(), x + 192f * cos(a), y + 192f * sin(a) + 11f, 31f, if (v > 200) 0xFFFF6B60.toInt() else 0xFFF3F8FF.toInt(), 1, bold, glow = 7f)
            }
            line.strokeCap = Paint.Cap.ROUND
            l.round(x - 78f, y + 128f, x + 78f, y + 178f, 8f, 0xFF040505.toInt())
            line.color = 0xFF3A3F45.toInt(); line.strokeWidth = 2f; l.drawRoundRect(box, 8f, 8f, line)
            // Kapak ve zemindeki yansıması
            val s = 250f; val t = oy + 56f
            l.save(); l.clipRect(700f, t + s + 4f, 700f + s, t + s + 48f); l.translate(0f, 2 * (t + s) + 4f); l.scale(1f, -1f)
            image.alpha = 80; box.set(700f, t, 700f + s, t + s); l.drawBitmap(picture(m), null, box, image); image.alpha = 255; l.restore()
            l.art(m, 700f, t, s, 14f)
            l.sign(m, (950f + w) / 2, oy + 116f, 60f)
        }
        scene(c, area) {
            c.type(if (m.hasFix) Format.km(m.tripMeters) else "GPS yok", x, y + 163f, 29f, 0xFFFFB648.toInt(), 1, medium, glow = 9f, max = 140f)
            c.save(); c.translate(x, y); c.rotate(DashRenderer.angle(speed))
            fill.color = 0x40FF2416
            path.rewind(); path.moveTo(-50f, -17f); path.lineTo(242f, -7f); path.lineTo(242f, 7f); path.lineTo(-50f, 17f); path.close(); c.drawPath(path, fill)
            path.rewind(); path.moveTo(-50f, -9f); path.lineTo(236f, -2f); path.lineTo(236f, 2f); path.lineTo(-50f, 9f); path.close()
            fill.color = Color.BLACK; fill.shader = keep("needle") { linear(0f, -9f, 0f, 9f, 0f to "#FF9A80", 0.5f to "#FF2A18", 1f to "#8F0B04") }
            c.drawPath(path, fill); fill.shader = null
            c.restore()
        }
        layer(1, c, area) { l ->
            shadow(fill, 22f, 8f, Color.BLACK); l.disc(x, y, 86f, 0xFF111111.toInt()); fill.clearShadowLayer()
            l.disc(x, y, 86f, metal(x, y, 34f))
            l.disc(x, y, 78f, radial(x, y - 30f, 110f, 0f to if (m.over) "#8E1A14" else "#2C3036", 1f to if (m.over) "#3A0605" else "#08090A"))
            // Cam parlaması
            l.save(); path.rewind(); path.addCircle(x, y, R - 26f, Path.Direction.CW); l.clipPath(path)
            l.rotate(-14f, x - 30f, y - 190f); box.set(x - 330f, y - 360f, x + 270f, y - 20f)
            fill.color = Color.BLACK; fill.shader = linear(0f, y - R, 0f, y - 20f, 0f to "#42FFFFFF", 1f to "#03FFFFFF"); l.drawOval(box, fill); fill.shader = null; l.restore()
        }
        scene(c, area) {
            c.speed(m, speed, x, y + 22f, 84f, 10f, Color.WHITE); c.unit(m, x, y + 50f, 21f, 0xFFC4CBD4.toInt())
            val sx = (950f + w) / 2
            c.type(Format.minutes(m.tripMinutes), sx, oy + 222f, 30f, Color.WHITE, 1, medium, max = w - 970f)
            c.type("yolda", sx, oy + 252f, 22f, 0xFF9AA2AC.toInt(), 1)
            c.type(m.title, 700f, oy + 408f, 46f, Color.WHITE, 0, bold, max = right - 700f)
            c.type(m.subtitle, 700f, oy + 448f, 30f, 0xFFB4BBC4.toInt(), max = right - 700f)
            c.progress(m, 700f, oy + 474f, right - 700f, tone, false)
            c.controls(m, (700f + right) / 2, oy + 556f, 130f, 1.1f, tone, Color.WHITE)
        }
    }

    private fun metal(x: Float, y: Float, turn: Float) = sweep(
        x, y, turn, 0f to "#F7F9FB", 0.08f to "#8D949C", 0.18f to "#33373C", 0.3f to "#C9CED4", 0.4f to "#6D737A", 0.5f to "#F2F4F6",
        0.6f to "#575C62", 0.72f to "#24272B", 0.84f to "#B8BEC5", 0.93f to "#7B8188", 1f to "#F7F9FB"
    )

    /** Karbon örgü: 24 x 24'lük döşeme. */
    private fun carbon(): Shader {
        val b = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888); val t = Canvas(b)
        for (j in 0..1) for (i in 0..1) {
            val x = i * 12f; val y = j * 12f
            fill.color = Color.BLACK; fill.shader = if ((i + j) % 2 == 1) linear(x, 0f, x + 12f, 0f, 0f to "#17191C", 0.5f to "#25282D", 1f to "#141619") else linear(0f, y, 0f, y + 12f, 0f to "#0D0E10", 0.5f to "#191B1F", 1f to "#0A0B0C")
            t.drawRect(x, y, x + 12f, y + 12f, fill)
        }
        fill.shader = null
        return android.graphics.BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    // ---------------- 3. Kapak ----------------

    private fun cover(c: Canvas, area: RectF, m: DashModel, speed: Float) {
        val oy = (h - 630f) / 2; val right = w - 54f; val split = h - 186f
        val gx = 494f + 196f; val gy = (44f + split) / 2 + 4f
        val ix = (gx + 170f + right) / 2
        layer(0, c, area) { l ->
            l.save(); val side = max(w, h) * 1.15f
            box.set(w / 2 - side / 2, h / 2 - side / 2, w / 2 + side / 2, h / 2 + side / 2)
            l.drawColor(0xFF120A18.toInt()); l.drawBitmap(blurred(picture(m)), null, box, image); l.restore()
            l.paint(if (m.over) linear(0f, 0f, 0f, h, 0f to "#B3780A12", 1f to "#D9300308") else linear(0f, 0f, 0f, h, 0f to "#66080410", 1f to "#AD080410"))
            l.art(m, 54f, oy + 54f, 392f, 30f)
            l.glass(494f, 44f, right, split, 38f); l.glass(494f, split + 26f, right, h - 40f, 38f)
            l.arc(gx, gy, 150f, 0f, 240f, 20f, white(0.16f))
            l.sign(m, ix, gy - 100f, 66f)
        }
        scene(c, area) {
            c.type(m.title, 54f, oy + 512f, 48f, Color.WHITE, 0, bold, max = 392f)
            c.type(m.subtitle, 54f, oy + 552f, 30f, white(0.82f), max = 392f)
            c.progress(m, 54f, oy + 580f, 392f, Color.WHITE, false)
            c.beam(gx, gy, 150f, speed, 20f, if (m.over) 0xFFFF5A5A.toInt() else 0xFFFFFFFF.toInt(), null)
            c.speed(m, speed, gx, gy + 44f, 132f, 0f); c.unit(m, gx, gy + 84f, 28f, white(0.85f))
            val room = right - gx - 190f
            c.type(Format.km(m.tripMeters), ix, gy + 40f, 40f, Color.WHITE, 1, bold, max = room)
            c.type(Format.minutes(m.tripMinutes), ix, gy + 78f, 28f, white(0.85f), 1, max = room)
            c.type(m.clock, ix, gy + 136f, 36f, Color.WHITE, 1, medium)
            c.controls(m, (494f + right) / 2, (split + 26f + h - 40f) / 2, 150f, 1.25f, Color.WHITE, 0xFF26101E.toInt())
        }
    }

    // ---------------- 4. Gün batımı ----------------

    private fun sunset(c: Canvas, area: RectF, m: DashModel, speed: Float, road: Float) {
        val hy = h * 0.59f; val cx = w / 2; val sy = hy - 72f
        val top = h - 174f
        layer(0, c, area) { l ->
            l.paint(if (m.over) linear(0f, 0f, 0f, hy, 0f to "#2A0410", 0.5f to "#7A1020", 0.8f to "#E0352F", 1f to "#FF7A3D") else linear(0f, 0f, 0f, hy, 0f to "#12063A", 0.5f to "#5B1680", 0.8f to "#E0357F", 1f to "#FF9A4D"))
            val rnd = kotlin.random.Random(5)
            repeat(90) { l.disc(rnd.nextFloat() * w, rnd.nextFloat() * hy * 0.55f, 0.6f + rnd.nextFloat() * 1.2f, white(rnd.nextFloat() * 0.8f)) }
            shadow(fill, 95f, 0f, 0xFFFF5A8A.toInt()); l.disc(cx, sy, 205f, 0xFFFF6A6A.toInt()); fill.clearShadowLayer()
            l.disc(cx, sy, 205f, linear(0f, sy - 205f, 0f, hy, 0f to "#FFF0A0", 0.4f to "#FFB14D", 0.75f to "#FF4F83", 1f to "#D62A90"))
            l.mountains(hy, 170f, 11, "#4C1A86", "#8A2A90"); l.mountains(hy, 96f, 23, "#1D0A48", "#3C1268")
            fill.color = Color.BLACK; fill.shader = linear(0f, hy, 0f, h, 0f to "#4A0F6B", 0.25f to "#1B0838", 1f to "#07031A"); l.drawRect(-w, hy, 2 * w, 2 * h, fill); fill.shader = null
            l.save(); l.clipRect(-w, hy, 2 * w, 2 * h)
            for (i in -40..40) for (wide in 0..1) { line.color = if (wide == 0) 0x20FF46C8 else 0x9EFF46C8.toInt(); line.strokeWidth = if (wide == 0) 9f else 2f; l.drawLine(cx + i * 26f, hy, cx + i * 230f, hy + 258f, line) }
            l.restore()
            shadow(line, 17f, 0f, 0xFFFF5ABF.toInt()); line.color = 0xFFFFD0F0.toInt(); line.strokeWidth = 3f; l.drawLine(-w, hy, 2 * w, hy, line); line.clearShadowLayer()
        }
        scene(c, area) {
            for (i in 0 until 13) {
                val p = (i + road) / 13f; val y = hy + (h - hy) * p.pow(2.3f)
                line.color = Color.argb((255 * min(1f, 0.2f + p * 0.65f)).toInt(), 255, 80, 210); line.strokeWidth = 1f + p * 2.4f
                c.drawLine(-w, y, 2 * w, y, line)
            }
        }
        layer(1, c, area) { l ->
            shadow(fill, 22f, 0f, 0xFFFF3DC8.toInt()); l.round(34f, top, w - 34f, h - 32f, 26f, 0xE00C0424.toInt()); fill.clearShadowLayer()
            line.color = Color.BLACK; line.shader = linear(34f, 0f, w - 34f, 0f, 0f to "#FF5ABF", 1f to "#4FC8FF"); line.strokeWidth = 2.5f; l.drawRoundRect(box, 26f, 26f, line); line.shader = null
            l.art(m, 50f, top + 16f, 110f, 14f, false)
            l.sign(m, w - 74f, 74f, 50f)
        }
        scene(c, area) {
            val s = if (m.hasFix) speed.roundToInt().toString() else "–"
            text.typeface = slanted; text.textSize = 250f; text.textAlign = Paint.Align.CENTER
            val base = hy - 48f
            text.style = Paint.Style.STROKE; text.strokeWidth = 16f; text.strokeJoin = Paint.Join.ROUND; text.color = 0xFF2A0A52.toInt(); c.drawText(s, cx - 8f, base, text)
            text.style = Paint.Style.FILL
            text.shader = keep("digits") {
                if (m.over) linear(0f, base - 180f, 0f, base, 0f to "#FFFFFF", 0.48f to "#FFC2B8", 0.5f to "#7A0A14", 0.56f to "#FF5A4A", 1f to "#FFE3DC")
                else linear(0f, base - 180f, 0f, base, 0f to "#EAF6FF", 0.48f to "#7FC4FF", 0.5f to "#3A1D86", 0.56f to "#FF7AD0", 1f to "#FFF3FB")
            }
            c.drawText(s, cx - 8f, base, text); text.shader = null
            c.type(if (m.hasFix) "KM/H" else "GPS YOK", cx, hy - 8f, 32f, Color.WHITE, 1, bold, glow = 13f)
            c.type(Format.km(m.tripMeters), 44f, 76f, 38f, Color.WHITE, 0, bold, glow = 10f)
            c.type(Format.minutes(m.tripMinutes), 44f, 112f, 28f, 0xFFFFC8EC.toInt())
            c.strip(m, top, 0xFFFF4FB8.toInt(), 0xFFE5A8DF.toInt())
        }
    }

    private fun Canvas.mountains(base: Float, high: Float, seed: Int, top: String, low: String) {
        val rnd = kotlin.random.Random(seed)
        path.rewind(); path.moveTo(-w, base)
        for (i in -8..24) {
            val x = i / 16f * w; val e = min(1.2f, abs(x - w / 2) / (w / 2))
            path.lineTo(x, base - high * (0.15f + e * 0.95f) * (0.45f + rnd.nextFloat() * 0.6f))
        }
        path.lineTo(2 * w, base); path.close()
        fill.color = Color.BLACK; fill.shader = linear(0f, base - high, 0f, base, 0f to top, 1f to low); drawPath(path, fill); fill.shader = null
        line.color = 0x8CFF82DC.toInt(); line.strokeWidth = 2f; drawPath(path, line)
    }

    // ---------------- 5. Gece şehri ----------------

    private fun city(c: Canvas, area: RectF, m: DashModel, speed: Float, road: Float) {
        val hz = h * 0.19f; val cx = w * 0.57f; val gx = 192f; val gy = 206f; val top = h - 154f
        val accent = if (m.over) 0xFFFF4A4A.toInt() else 0xFF2A9BFF.toInt()
        fun px(x: Float, z: Float) = cx + x * 450f / (z + 360f)
        fun py(z: Float, y: Float = 0f) = hz + (h - hz + 60f) * 360f / (z + 360f) - y * 450f / (z + 360f)
        fun Canvas.quad(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float, x4: Float, y4: Float, color: Int) {
            path.rewind(); path.moveTo(x1, y1); path.lineTo(x2, y2); path.lineTo(x3, y3); path.lineTo(x4, y4); path.close(); fill.color = color; drawPath(path, fill)
        }
        fun Canvas.lane(a: Float, b: Float, color: Int) = quad(px(a, -200f), py(-200f), px(b, -200f), py(-200f), px(b, 3300f), py(3300f), px(a, 3300f), py(3300f), color)
        layer(0, c, area) { l ->
            l.paint(linear(0f, 0f, 0f, hz + 90f, 0f to "#050914", 0.7f to "#14294A", 1f to "#24507A"))
            fill.color = Color.BLACK; fill.shader = linear(0f, hz + 30f, 0f, h, 0f to "#1A3552", 0.3f to "#0D1A2C", 1f to "#0A1220"); l.drawRect(-w, hz + 30f, 2 * w, 2 * h, fill); fill.shader = null
            for (x in -1500..1500 step 300) if (x != 0) l.lane(x - 24f, x + 24f, 0xFF2A4A6C.toInt())
            l.lane(-46f, 46f, 0xFF3A5F88.toInt())
            shadow(fill, 34f, 0f, accent); l.lane(-22f, 22f, accent); fill.clearShadowLayer()
            fill.color = Color.BLACK; fill.shader = if (m.over) linear(0f, hz + 60f, 0f, h, 0f to "#FFB0A0", 1f to "#FF4A4A") else linear(0f, hz + 60f, 0f, h, 0f to "#7FE0FF", 1f to "#1E8BFF"); l.lane(-22f, 22f, Color.WHITE); fill.shader = null
        }
        scene(c, area) {
            for (k in 8 downTo 0) {
                val z0 = (k - road) * 300f
                if (z0 > -200f) for (s in intArrayOf(-1, 1)) c.quad(px(s * 46f, z0), py(z0), px(s * 1800f, z0), py(z0), px(s * 1800f, z0 + 50f), py(z0 + 50f), px(s * 46f, z0 + 50f), py(z0 + 50f), 0xFF2A4A6C.toInt())
                val z = z0 + 70f
                if (z < -210f) continue
                val f = (z / 2300f).coerceIn(0f, 1f)
                val side = mix(0xFF162842.toInt(), f); val front = mix(0xFF2B4666.toInt(), f); val roof = mix(0xFF547EAA.toInt(), f)
                for (j in 7 downTo 0) for (s in intArrayOf(-1, 1)) {
                    val x = s * (150f + 300f * (j / 2) + if (j % 2 == 0) -62f else 62f)
                    val seed = noise(k + block, j * 2 + (s + 1) / 2)
                    val high = (60f + (seed and 255)) * if (j < 2) 0.55f else 1f
                    val back = z + 85f + (seed shr 8 and 63)
                    val l = px(x - 48f, z); val rr = px(x + 48f, z)
                    val near = if (s > 0) x - 48f else x + 48f
                    if (if (s > 0) min(l, px(near, back)) > w + 60f else max(rr, px(near, back)) < -60f) continue
                    val t = py(z, high); val b = py(z)
                    if (t > h + 20f) continue
                    c.quad(px(near, z), b, px(near, back), py(back), px(near, back), py(back, high), px(near, z), t, side)
                    c.quad(l, t, rr, t, px(x + 48f, back), py(back, high), px(x - 48f, back), py(back, high), roof)
                    fill.color = front; c.drawRect(l, t, rr, b, fill)
                    if (z < 1500f) c.windows(x, z, high, seed, 1f - f, ::px, ::py)
                }
            }
        }
        layer(1, c, area) { l ->
            fill.color = Color.BLACK; fill.shader = linear(0f, hz - 20f, 0f, hz + 140f, 0f to "#003C82BE", 0.5f to "#575AAAE1", 1f to "#003C82BE"); l.drawRect(-w, hz - 20f, 2 * w, hz + 140f, fill); fill.shader = null
            l.save(); l.translate(cx, h - 218f); l.scale(1f, 0.72f); l.disc(0f, 0f, 64f, (accent and 0xFFFFFF) or 0x48000000)
            shadow(fill, 17f, 12f, Color.BLACK); fill.color = 0xFFCFE6FF.toInt()
            path.rewind(); path.moveTo(0f, -54f); path.lineTo(40f, 44f); path.lineTo(0f, 22f); path.lineTo(-40f, 44f); path.close(); l.drawPath(path, fill); fill.clearShadowLayer()
            fill.color = Color.WHITE; path.rewind(); path.moveTo(0f, -54f); path.lineTo(-40f, 44f); path.lineTo(0f, 22f); path.close(); l.drawPath(path, fill); l.restore()
            fill.color = Color.BLACK; fill.shader = linear(0f, 0f, 430f, 0f, 0f to "#EB050A14", 0.65f to "#99050A14", 1f to "#00050A14"); l.drawRect(-w, -h, 430f, 2 * h, fill); fill.shader = null
            l.disc(gx, gy, 168f, 0xBF060C18.toInt()); l.arc(gx, gy, 152f, 0f, 240f, 16f, white(0.13f))
            line.color = white(0.5f); line.strokeWidth = 3f; for (v in 0..240 step 20) l.ray(gx, gy, rad(v.toFloat()), 126f, 136f)
            l.sign(m, w - 74f, 74f, 52f)
            l.round(w - 304f, 34f, w - 142f, 116f, 20f, 0xCC060C18.toInt())
            shadow(fill, 26f, 0f, Color.BLACK); l.round(28f, top, w - 28f, h - 28f, 28f, 0xF0081020.toInt()); fill.clearShadowLayer()
            line.color = (accent and 0xFFFFFF) or 0x70000000; line.strokeWidth = 2f; l.drawRoundRect(box, 28f, 28f, line)
            l.art(m, 44f, top + 15f, 96f, 16f, false)
        }
        scene(c, area) {
            c.beam(gx, gy, 152f, speed, 16f, accent, if (m.over) null else keep("ring") { sweep(gx, gy, 130f, 0f to "#1E6BFF", 0.36f to "#5FF0FF", 0.77f to "#5FF0FF", 0.78f to "#1E6BFF", 1f to "#1E6BFF") })
            c.speed(m, speed, gx, gy + 40f, 124f, 12f); c.unit(m, gx, gy + 76f, 26f, 0xFFA9C4E6.toInt())
            c.type(Format.km(m.tripMeters), w - 223f, 71f, 30f, Color.WHITE, 1, bold, max = 146f); c.type(Format.minutes(m.tripMinutes), w - 223f, 102f, 24f, 0xFFA9C4E6.toInt(), 1, max = 146f)
            c.strip(m, top - 8f, accent, 0xFFA9C4E6.toInt())
        }
    }

    private val lamps = FloatArray(2 * 4 * 12)
    /** Ön yüzdeki ışıklı pencereler: bina başına tek çizim. */
    private fun Canvas.windows(x: Float, z: Float, high: Float, seed: Int, near: Float, px: (Float, Float) -> Float, py: (Float, Float) -> Float) {
        var n = 0; var i = 0
        var y = 20f
        while (y < high - 12f && n < lamps.size - 1) {
            for (k in 0 until 4) if (noise(seed, i++) and 7 > 3 && n < lamps.size - 1) { lamps[n++] = px(x - 31f + k * 21f, z); lamps[n++] = py(z, y) }
            y += 26f
        }
        if (n == 0) return
        line.strokeCap = Paint.Cap.SQUARE; line.strokeWidth = 10f * 450f / (z + 360f); line.color = Color.argb((230 * near).toInt(), 255, 214, 140)
        drawPoints(lamps, 0, n, line); line.strokeCap = Paint.Cap.ROUND
    }

    private fun mix(color: Int, f: Float): Int {
        fun ch(s: Int, fog: Int): Int { val v = color shr s and 255; return (v + (fog - v) * f).toInt() }
        return Color.rgb(ch(16, 36), ch(8, 78), ch(0, 118))
    }

    /** Aynı sayılar için hep aynı, dağınık sonuç. */
    private fun noise(a: Int, b: Int): Int {
        var v = a * 374761393 + b * 668265263
        v = (v xor (v ushr 13)) * 1274126177
        return (v xor (v ushr 16)) and 0x7FFFFFFF
    }

    // ---------------- 6. Elektrikli ----------------

    private fun electric(c: Canvas, area: RectF, m: DashModel, speed: Float, road: Float) {
        val cx = w / 2; val oy = (h - 630f) / 2; val hz = oy + 232f
        val tone = if (m.over) 0xFFFF4A4A.toInt() else 0xFF3DFFC6.toInt()
        fun Canvas.lane(x0: Float, x1: Float, t0: Float, t1: Float, shader: Shader?, color: Int = Color.WHITE) {
            fun x(v: Float, t: Float) = cx + v * (0.05f + t * 0.95f)
            fun y(t: Float) = hz + (h - hz) * t
            path.rewind(); path.moveTo(x(x0, t0), y(t0)); path.lineTo(x(x1, t0), y(t0)); path.lineTo(x(x1, t1), y(t1)); path.lineTo(x(x0, t1), y(t1)); path.close()
            fill.color = color; fill.shader = shader; drawPath(path, fill); fill.shader = null
        }
        layer(0, c, area) { l ->
            l.paint(if (m.over) radial(cx, oy + 250f, 760f, 0f to "#4A1418", 0.4f to "#200A0C", 1f to "#090303") else radial(cx, oy + 250f, 760f, 0f to "#17343A", 0.4f to "#0B1A20", 1f to "#030709"))
            l.lane(-398f, 398f, 0f, 1.2f, linear(0f, hz, 0f, h, 0f to if (m.over) "#00783C3C" else "#003C6E78", 0.4f to if (m.over) "#2A1416" else "#142A31", 1f to if (m.over) "#3C1E20" else "#1C3942"))
            l.lane(-150f, 150f, 0f, 1.2f, LinearGradient(0f, hz, 0f, h, intArrayOf(tone and 0xFFFFFF, (tone and 0xFFFFFF) or 0x29000000, (tone and 0xFFFFFF) or 0x0D000000), null, Shader.TileMode.CLAMP))
            val edge = (tone and 0xFFFFFF)
            for (s in intArrayOf(-1, 1)) for (wide in 0..1) {
                val a = if (wide == 0) 0x30000000 else 0xFF000000.toInt(); val e = if (wide == 0) 13f else 5f
                l.lane(s * 153f - e, s * 153f + e, 0.04f, 1.2f, LinearGradient(0f, hz, 0f, hz + (h - hz) * 0.4f, edge, edge or a, Shader.TileMode.CLAMP))
            }
        }
        scene(c, area) {
            for (i in 0 until 9) {
                val t = ((i + road) / 9f).pow(2.2f)
                val color = Color.argb((255 * (0.12f + t * 0.7f).coerceAtMost(1f)).toInt(), 220, 240, 245)
                for (s in intArrayOf(-1, 1)) c.lane(s * 390f - 6f, s * 390f + 6f, t, t + 0.06f * kotlin.math.sqrt(t) + 0.004f, null, color)
            }
        }
        layer(1, c, area) { l ->
            l.car(cx, h - 200f)
            l.art(m, 124f, oy + 92f, 196f, 22f)
            l.sign(m, w - 210f, oy + 166f, 72f)
        }
        scene(c, area) {
            c.bracket(620f, h / 2, true, if (m.hasFix) speed / DashRenderer.SCALE_MAX else 0f, m.over)
            c.bracket(w - 620f, h / 2, false, r.part(m), m.over)
            c.speed(m, speed, cx, oy + 170f, 164f, 14f); c.unit(m, cx, oy + 210f, 29f, 0xFF9FD6CC.toInt())
            val soft = 0xFF9FC4C2.toInt()
            c.type(m.title, 222f, oy + 342f, 38f, Color.WHITE, 1, bold, max = 236f)
            c.type(m.subtitle, 222f, oy + 380f, 27f, soft, 1, max = 236f)
            c.controls(m, 222f, oy + 470f, 93f, 1f, tone, 0xFF04261D.toInt())
            c.type(Format.km(m.tripMeters), w - 210f, oy + 330f, 46f, Color.WHITE, 1, bold, max = 236f); c.type("mesafe", w - 210f, oy + 362f, 24f, soft, 1)
            c.type(Format.minutes(m.tripMinutes), w - 210f, oy + 434f, if (m.tripMinutes < 600) 46f else 38f, Color.WHITE, 1, bold, max = 250f); c.type("yolda", w - 210f, oy + 466f, 24f, soft, 1)
        }
    }

    private fun Canvas.bracket(x: Float, y: Float, left: Boolean, part: Float, over: Boolean) {
        val span = (0.17f * PI).toFloat(); val n = 36
        line.strokeCap = Paint.Cap.BUTT
        val hsv = floatArrayOf(0f, 0.75f, 1f)
        for (i in 0 until n) {
            val k = i / (n - 1f)
            val a = if (left) PI.toFloat() - span + 2 * span * k else span - 2 * span * k
            val lit = part > 0f && k <= part
            hsv[0] = if (over && left) 4f else if (left) 165f + 25f * k else 190f - 25f * k
            val color = if (lit) Color.HSVToColor(hsv) else white(0.09f)
            if (lit) { line.color = (color and 0xFFFFFF) or 0x38000000; line.strokeWidth = 22f; ray(x, y, a, 540f, 584f) }
            line.color = color; line.strokeWidth = 11f; ray(x, y, a, 546f, 578f)
        }
        line.strokeCap = Paint.Cap.ROUND
    }

    private fun Canvas.car(x: Float, y: Float) {
        save(); translate(x, y + 58f); scale(1f, 0.16f); disc(0f, 0f, 150f, radial(0f, 0f, 150f, 0f to "#F0000000", 0.7f to "#B3000000", 1f to "#00000000")); restore()
        round(x - 104f, y + 20f, x - 66f, y + 68f, 10f, 0xFF050708.toInt()); round(x + 66f, y + 20f, x + 104f, y + 68f, 10f, 0xFF050708.toInt())
        path.rewind(); path.moveTo(x - 112f, y + 44f); path.cubicTo(x - 122f, y - 6f, x - 108f, y - 18f, x - 86f, y - 26f); path.cubicTo(x - 68f, y - 78f, x - 46f, y - 88f, x, y - 90f)
        path.cubicTo(x + 46f, y - 88f, x + 68f, y - 78f, x + 86f, y - 26f); path.cubicTo(x + 108f, y - 18f, x + 122f, y - 6f, x + 112f, y + 44f); path.close()
        fill.color = Color.BLACK; fill.shader = linear(0f, y - 90f, 0f, y + 50f, 0f to "#F4FAFB", 0.35f to "#A9B8BD", 0.55f to "#DFE9EC", 0.75f to "#7B8B91", 1f to "#39464B"); drawPath(path, fill)
        path.rewind(); path.moveTo(x - 70f, y - 28f); path.cubicTo(x - 56f, y - 70f, x - 40f, y - 78f, x, y - 79f); path.cubicTo(x + 40f, y - 78f, x + 56f, y - 70f, x + 70f, y - 28f); path.close()
        fill.color = Color.BLACK; fill.shader = linear(x - 70f, y - 79f, x + 70f, y - 28f, 0f to "#0A1215", 0.45f to "#31474F", 0.55f to "#0D171B", 1f to "#05090B"); drawPath(path, fill); fill.shader = null
        shadow(fill, 22f, 0f, 0xFFFF2A3A.toInt()); round(x - 102f, y - 8f, x + 102f, y + 1f, 4f, 0xFFFF4552.toInt()); fill.clearShadowLayer()
        round(x - 36f, y + 12f, x + 36f, y + 30f, 4f, 0xFFE9EEF0.toInt()); round(x - 84f, y + 38f, x + 84f, y + 50f, 5f, 0xFF12191C.toInt())
    }

    // ---------------- Kapak resmi ----------------

    private fun picture(m: DashModel): Bitmap = m.cover ?: stock

    /** Kapak yokken: ışıklı daireler ve dalgalar. */
    private val stock: Bitmap by lazy {
        val b = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = linear(0f, 0f, 300f, 300f, 0f to "#FF7A3D", 0.5f to "#D1246F", 1f to "#3A1482"); c.drawPaint(p); p.shader = null
        for (i in 0 until 9) { p.color = Color.argb(33, 255, 200 - i * 18, 150 - i * 6); c.drawCircle(210f - i * 7, 105f + i * 11, 125f - i * 13, p) }
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f
        val q = Path()
        for (i in 0 until 26) {
            q.rewind(); var x = 0f
            while (x <= 300f) { val y = 215f + i * 4 + sin(x / 35f + i * 0.22f) * 17f * (1 - i / 40f); if (x == 0f) q.moveTo(x, y) else q.lineTo(x, y); x += 5f }
            p.color = Color.argb((255 * (0.5f - i * 0.015f)).toInt(), 255, 235, 220); c.drawPath(q, p)
        }
        b
    }

    /** Kapağın renkleri: küçültülüp üç kez yayılır, büyütülünce yumuşak bir zemin olur. */
    private fun blurred(src: Bitmap): Bitmap {
        val n = 48; val rad = 7
        val b = Bitmap.createScaledBitmap(src, n, n, true).copy(Bitmap.Config.ARGB_8888, true)
        var a = IntArray(n * n); b.getPixels(a, 0, n, 0, 0, n, n)
        repeat(6) { pass ->
            val o = IntArray(n * n)
            for (i in 0 until n) for (j in 0 until n) {
                var sr = 0; var sg = 0; var sb = 0
                for (d in -rad..rad) {
                    val q = (j + d).coerceIn(0, n - 1); val v = if (pass % 2 == 0) a[i * n + q] else a[q * n + i]
                    sr += v shr 16 and 255; sg += v shr 8 and 255; sb += v and 255
                }
                o[if (pass % 2 == 0) i * n + j else j * n + i] = Color.rgb(sr / (2 * rad + 1), sg / (2 * rad + 1), sb / (2 * rad + 1))
            }
            a = o
        }
        b.setPixels(a, 0, n, 0, 0, n, n)
        return b
    }

    private fun Canvas.art(m: DashModel, x: Float, y: Float, s: Float, corner: Float, raised: Boolean = true) {
        if (raised) shadow(fill, 34f, 16f, 0xA6000000.toInt())
        round(x, y, x + s, y + s, corner, Color.BLACK); fill.clearShadowLayer()
        val p = picture(m); val side = min(p.width, p.height).toFloat()
        val fit = Matrix().apply { setTranslate(-(p.width - side) / 2, -(p.height - side) / 2); postScale(s / side, s / side); postTranslate(x, y) }
        // Köşeleri yumuşak: kırpma yerine resim dolgusu
        image.shader = android.graphics.BitmapShader(p, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(fit) }
        box.set(x, y, x + s, y + s); drawRoundRect(box, corner, corner, image); image.shader = null
        fill.color = Color.BLACK; fill.shader = linear(x, y, x + s, y + s, 0f to "#38FFFFFF", 0.45f to "#00FFFFFF", 1f to "#00FFFFFF"); drawRoundRect(box, corner, corner, fill); fill.shader = null
        line.color = white(0.18f); line.strokeWidth = 1.5f; drawRoundRect(box, corner, corner, line)
    }

    // ---------------- Ortak parçalar ----------------

    /** Altta müzik şeridi: ad, sanatçı, ilerleme ve düğmeler. Zemini ve kapağı katmanda. */
    private fun Canvas.strip(m: DashModel, top: Float, tone: Int, soft: Int) {
        val room = w - 184f - 382f
        type(m.title, 184f, top + 56f, 40f, Color.WHITE, 0, bold, max = room)
        type(m.subtitle, 184f, top + 91f, 27f, soft, max = room)
        progress(m, 184f, top + 112f, room, tone, false)
        controls(m, w - 210f, top + 71f, 118f, 1.1f, tone, Color.WHITE)
    }

    private fun Canvas.speed(m: DashModel, speed: Float, x: Float, y: Float, size: Float, glow: Float, over: Int = 0xFFFF9592.toInt()) =
        type(if (m.hasFix) speed.roundToInt().toString() else "–", x, y, size, if (m.over) over else Color.WHITE, 1, bold, glow = glow)

    private fun Canvas.unit(m: DashModel, x: Float, y: Float, size: Float, color: Int) = type(if (m.hasFix) "km/h" else "GPS yok", x, y, size, color, 1)

    /** [align]: 0 sol, 1 orta, 2 sağ. */
    private fun Canvas.type(s: String, x: Float, y: Float, size: Float, color: Int, align: Int = LEFT_ALIGN, face: Typeface = regular, glow: Float = 0f, max: Float = 0f) {
        if (s.isEmpty()) return
        text.textSize = size; text.color = color; text.typeface = face
        text.textAlign = when (align) { 0 -> Paint.Align.LEFT; 1 -> Paint.Align.CENTER; else -> Paint.Align.RIGHT }
        if (glow > 0f) text.setShadowLayer(glow, 0f, 0f, color)
        val shown = if (max <= 0f || text.measureText(s) <= max) s else s.take(text.breakText(s, true, max - text.measureText("…"), null)).trimEnd() + "…"
        drawText(shown, x, y, text); text.clearShadowLayer()
    }

    private fun Canvas.progress(m: DashModel, x: Float, y: Float, length: Float, color: Int, times: Boolean) {
        if (m.durationMs <= 0) return
        val p = r.part(m)
        round(x, y, x + length, y + 6f, 3f, white(0.18f))
        round(x, y - 4f, x + length * p, y + 10f, 7f, (color and 0xFFFFFF) or 0x40000000)
        round(x, y, x + length * p, y + 6f, 3f, color); disc(x + length * p, y + 3f, 8f, Color.WHITE)
        if (times) { type(Format.time(m.positionMs), x, y + 42f, 24f, white(0.72f)); type(Format.time(m.durationMs), x + length, y + 42f, 24f, white(0.72f), 2) }
    }

    private fun Canvas.controls(m: DashModel, x: Float, y: Float, gap: Float, k: Float, color: Int, ink: Int) {
        for (d in intArrayOf(-1, 1)) {
            val cx = x + d * gap
            fill.color = Color.WHITE
            path.rewind(); path.moveTo(cx - 12f * d * k, y - 15f * k); path.lineTo(cx + 11f * d * k, y); path.lineTo(cx - 12f * d * k, y + 15f * k); path.close(); drawPath(path, fill)
            val e = cx + 11f * d * k; drawRect(min(e, e + 5f * d * k), y - 15f * k, max(e, e + 5f * d * k), y + 15f * k, fill)
        }
        disc(x, y, 50f * k, (color and 0xFFFFFF) or 0x2E000000); disc(x, y, 44f * k, (color and 0xFFFFFF) or 0x40000000); disc(x, y, 38f * k, color)
        fill.color = ink
        if (m.playing) { drawRect(x - 12f * k, y - 15f * k, x - 4f * k, y + 15f * k, fill); drawRect(x + 4f * k, y - 15f * k, x + 12f * k, y + 15f * k, fill) }
        else { path.rewind(); path.moveTo(x - 11f * k, y - 17f * k); path.lineTo(x + 18f * k, y); path.lineTo(x - 11f * k, y + 17f * k); path.close(); drawPath(path, fill) }
        r.button(Tap.PREV, (x - gap) / K, y / K, 13f * k); r.button(Tap.PLAY, x / K, y / K, 13f * k); r.button(Tap.NEXT, (x + gap) / K, y / K, 13f * k)
    }

    private fun Canvas.sign(m: DashModel, x: Float, y: Float, s: Float) {
        val limit = m.limit ?: return
        shadow(fill, 15f, 5f, 0x99000000.toInt()); disc(x, y, s, Color.WHITE); fill.clearShadowLayer()
        if (limit == SpeedLimits.NONE) { save(); scale(K, K); r.sign(this, m, x / K, y / K, s / K); restore(); return }
        disc(x, y, s, linear(0f, y - s, 0f, y + s, 0f to "#FF4A4A", 1f to "#B80F18")); disc(x, y, s * 0.77f, linear(0f, y - s, 0f, y + s, 0f to "#FFFFFF", 1f to "#D9DCE2"))
        val t = limit.toString(); val size = s * if (t.length >= 3) 0.76f else 0.98f
        type(t, x, y + size * 0.355f, size, 0xFF15161A.toInt(), 1, bold)
    }

    private fun Canvas.glass(l: Float, t: Float, rr: Float, b: Float, corner: Float) {
        shadow(fill, 29f, 12f, 0x73000000); round(l, t, rr, b, corner, 0x800A0A12.toInt()); fill.clearShadowLayer()
        fill.color = Color.BLACK; fill.shader = linear(0f, t, 0f, b, 0f to "#2BFFFFFF", 1f to "#0DFFFFFF"); drawRoundRect(box, corner, corner, fill); fill.shader = null
        line.color = Color.BLACK; line.shader = linear(l, t, rr, b, 0f to "#8CFFFFFF", 0.4f to "#14FFFFFF", 1f to "#38FFFFFF"); line.strokeWidth = 1.5f; drawRoundRect(box, corner, corner, line); line.shader = null
    }

    private fun rad(speed: Float) = DashRenderer.angle(speed) * PI.toFloat() / 180f
    private fun white(a: Float) = Color.argb((255 * a).toInt().coerceIn(0, 255), 255, 255, 255)
    private fun shadow(p: Paint, radius: Float, dy: Float, color: Int) = p.setShadowLayer(radius, 0f, dy, color)

    private fun Canvas.ray(x: Float, y: Float, a: Float, from: Float, to: Float) = drawLine(x + from * cos(a), y + from * sin(a), x + to * cos(a), y + to * sin(a), line)
    private fun Canvas.disc(x: Float, y: Float, radius: Float, color: Int) { fill.color = color; drawCircle(x, y, radius, fill) }
    private fun Canvas.disc(x: Float, y: Float, radius: Float, s: Shader) { fill.color = Color.BLACK; fill.shader = s; drawCircle(x, y, radius, fill); fill.shader = null }
    private fun Canvas.round(l: Float, t: Float, rr: Float, b: Float, corner: Float, color: Int) { fill.color = color; box.set(l, t, rr, b); drawRoundRect(box, corner, corner, fill) }
    private fun Canvas.paint(s: Shader) { fill.color = Color.BLACK; fill.shader = s; drawPaint(fill); fill.shader = null }
    private fun Canvas.shade(l: Float, t: Float, s: Shader) { fill.color = Color.BLACK; fill.shader = s; drawRect(l - w, t, 2 * w, 2 * h, fill); fill.shader = null }
    private fun Canvas.glow(x: Float, y: Float, radius: Float, color: Int) = disc(x, y, radius, RadialGradient(x, y, radius, color, color and 0xFFFFFF, Shader.TileMode.CLAMP))
    private fun Canvas.arc(x: Float, y: Float, radius: Float, from: Float, to: Float, width: Float, color: Int) {
        line.color = color; line.strokeWidth = width; box.set(x - radius, y - radius, x + radius, y + radius)
        drawArc(box, DashRenderer.angle(from), DashRenderer.angle(to) - DashRenderer.angle(from), false, line)
    }
    /** Işıyan hız yayı. */
    private fun Canvas.beam(x: Float, y: Float, radius: Float, speed: Float, width: Float, color: Int, ring: Shader?) {
        if (speed < 0.3f) return
        for (i in 8 downTo 1) arc(x, y, radius, 0f, speed, width * (1 + i * 0.3f), (color and 0xFFFFFF) or 0x0B000000)
        line.shader = ring; arc(x, y, radius, 0f, speed, width, color); line.shader = null
    }

    private fun linear(x0: Float, y0: Float, x1: Float, y1: Float, vararg s: Pair<Float, String>) =
        LinearGradient(x0, y0, x1, y1, colors(s), stops(s), Shader.TileMode.CLAMP)
    private fun radial(x: Float, y: Float, radius: Float, vararg s: Pair<Float, String>) = RadialGradient(x, y, radius, colors(s), stops(s), Shader.TileMode.CLAMP)
    private fun sweep(x: Float, y: Float, turn: Float, vararg s: Pair<Float, String>) =
        SweepGradient(x, y, colors(s), stops(s)).apply { setLocalMatrix(Matrix().apply { setRotate(turn, x, y) }) }
    private fun colors(s: Array<out Pair<Float, String>>) = IntArray(s.size) { Color.parseColor(s[it].second) }
    private fun stops(s: Array<out Pair<Float, String>>) = FloatArray(s.size) { s[it].first }
}
