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
internal open class DeepDesigns(internal val r: DashRenderer) {
    internal companion object {
        const val K = 3f
        const val TAU = (2 * PI).toFloat()
        const val LEFT_ALIGN = 0
    }

    internal var w = 1140f
    internal var h = 630f

    internal val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    internal val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    internal val image = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    internal val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
    internal val path = Path()
    internal val box = RectF()
    internal val add = PorterDuffXfermode(PorterDuff.Mode.ADD)

    internal val regular = Typeface.DEFAULT
    internal val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    internal val bold = Typeface.create("sans-serif", Typeface.BOLD)
    internal val slanted = Typeface.create("sans-serif-black", Typeface.ITALIC)

    // ---------------- Katmanlar ----------------

    internal class Layer(val bitmap: Bitmap, val area: RectF)
    internal val layers = arrayOfNulls<Layer>(2)
    internal var key: List<Any?> = emptyList()
    /** Her karede yeniden kurulmasın diye saklanan renk geçişleri. */
    internal val shaders = HashMap<String, Shader>()
    internal fun keep(name: String, make: () -> Shader) = shaders.getOrPut(name, make)

    internal fun layer(i: Int, c: Canvas, area: RectF, draw: (Canvas) -> Unit) {
        val l = layers[i] ?: Layer(Bitmap.createBitmap(max(1, c.width), max(1, c.height), Bitmap.Config.ARGB_8888), RectF(area)).also {
            layers[i] = it
            val lc = Canvas(it.bitmap)
            lc.translate(area.left, area.top); lc.scale(area.width() / w, area.height() / h)
            inLayer = true; draw(lc); inLayer = false
        }
        // Alan kayarken eski katman yeni yere çekilir, durunca yeniden çizilir
        c.save()
        c.translate(area.left, area.top)
        c.scale(area.width() / l.area.width(), area.height() / l.area.height())
        c.drawBitmap(l.bitmap, -l.area.left, -l.area.top, image)
        c.restore()
    }

    internal fun scene(c: Canvas, area: RectF, draw: () -> Unit) {
        c.save(); c.translate(area.left, area.top); c.scale(area.width() / w, area.height() / h); draw(); c.restore()
    }

    /** Arkada gerçek harita var: zemin çizilmez. */
    internal var map = false
    internal var inLayer = false
    /** Alt sınıfın tasarımları. */
    internal open fun extra(c: Canvas, area: RectF, d: Design, m: DashModel, speed: Float, time: Float, road: Float) {}

    internal var lastRoad = 0f

    /** Işıyan yazı ve rakamlar: gölge hesabı pahalı, bu yüzden bir kez çizilip resim olarak saklanır. */
    internal class Sprite(val bitmap: Bitmap, val scale: Float)
    internal val sprites = object : LinkedHashMap<String, Sprite>(48, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Sprite>) = size > 40
    }
    /** Bir sahne birimi kaç piksel. */
    internal var px = 1f

    /** ([x], [y]) çevresinde l, t, rr, b sınırları içine çizilen resim. [draw] sıfır noktasına göre çizer. */
    internal fun Canvas.sprite(key: String, x: Float, y: Float, l: Float, t: Float, rr: Float, b: Float, draw: Canvas.() -> Unit) {
        val s = sprites.getOrPut("$key|$px") {
            val bmp = Bitmap.createBitmap(max(1, ((rr - l) * px).toInt() + 1), max(1, ((b - t) * px).toInt() + 1), Bitmap.Config.ARGB_8888)
            Canvas(bmp).apply { scale(px, px); translate(-l, -t); draw() }
            Sprite(bmp, px)
        }
        box.set(x + l, y + t, x + l + s.bitmap.width / s.scale, y + t + s.bitmap.height / s.scale)
        drawBitmap(s.bitmap, null, box, image)
    }
    /** Geçilen sokak sayısı: yol başa sarınca aynı binalar yerinde zıplamasın. */
    internal var block = 0

    /** [still]: alan yer değiştirmiyor. */
    fun draw(c: Canvas, area: RectF, d: Design, m: DashModel, speed: Float, time: Float, road: Float, still: Boolean, map: Boolean) {
        this.map = map
        w = r.w * K; h = r.h * K
        if (still || sprites.isEmpty()) px = area.width() / w
        if (road < lastRoad - 0.5f) block++
        lastRoad = road
        val look = listOf(d, c.width, c.height, m.over, m.limit, m.nextLimit, m.cover, map, m.day, m.bright)
        val k = look + RectF(area)
        if (k != key && (still || key.take(look.size) != look)) { key = k; layers.fill(null); shaders.clear() }
        when (d) {
            Design.NEON -> neon(c, area, m, speed, time)
            Design.CHROME -> chrome(c, area, m, speed)
            Design.COVER -> cover(c, area, m, speed)
            Design.SUNSET -> sunset(c, area, m, speed, road)
            Design.CITY -> city(c, area, m, speed, road)
            Design.ELECTRIC -> electric(c, area, m, speed, road)
            Design.DIALS -> dials(c, area, m, speed)
            Design.ANTIQUE -> antique(c, area, m, speed)
            Design.BIG -> big(c, area, m, speed)
            Design.COCKPIT -> cockpit(c, area, m, speed)
            Design.FULL -> full(c, area, m, speed, night)
            Design.DAY -> full(c, area, m, speed, day)
            Design.ROAD -> road(c, area, m, speed, road)
            Design.RETRO -> retro(c, area, m, speed)
            else -> extra(c, area, d, m, speed, time, road)
        }
    }

    // ---------------- Neon ----------------

    internal fun neon(c: Canvas, area: RectF, m: DashModel, speed: Float, time: Float) {
        val x = w - 325f; val y = h / 2; val oy = (h - 630f) / 2
        val hot = if (m.over) 0xFFFF3B3B.toInt() else 0xFFFF7A3D.toInt()
        layer(0, c, area) { l ->
            if (r.sample) l.sampleMap(w * 0.24f, h * 0.26f, false)
            if (map) { l.drawColor(if (m.bright) 0x33080414 else 0x14080414); return@layer }
            l.paint(radial(x, y, 900f, 0f to "#2A0F45", 0.45f to "#120A26", 1f to "#05040C"))
            l.glow(120f, 120f, 330f, 0x48FF4678); l.glow(480f, h - 20f, 360f, 0x4D286EFF)
        }
        if (!map) scene(c, area) {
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
            if (map) l.shade(0f, oy + 210f, linear(0f, oy + 210f, 0f, h, 0f to "#0005040C", 0.24f to "#D905040C", 1f to "#F505040C"))
            else l.shade(0f, oy + 330f, linear(0f, oy + 330f, 0f, h, 0f to "#0005040C", 0.45f to "#D105040C", 1f to "#F505040C"))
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

    // ---------------- Krom ----------------

    internal fun chrome(c: Canvas, area: RectF, m: DashModel, speed: Float) {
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
            // Kapağın zemindeki yansıması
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

    internal fun metal(x: Float, y: Float, turn: Float) = sweep(
        x, y, turn, 0f to "#F7F9FB", 0.08f to "#8D949C", 0.18f to "#33373C", 0.3f to "#C9CED4", 0.4f to "#6D737A", 0.5f to "#F2F4F6",
        0.6f to "#575C62", 0.72f to "#24272B", 0.84f to "#B8BEC5", 0.93f to "#7B8188", 1f to "#F7F9FB"
    )

    /** Karbon örgü: 24 x 24'lük döşeme. */
    internal fun carbon(): Shader {
        val b = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888); val t = Canvas(b)
        for (j in 0..1) for (i in 0..1) {
            val x = i * 12f; val y = j * 12f
            fill.color = Color.BLACK; fill.shader = if ((i + j) % 2 == 1) linear(x, 0f, x + 12f, 0f, 0f to "#17191C", 0.5f to "#25282D", 1f to "#141619") else linear(0f, y, 0f, y + 12f, 0f to "#0D0E10", 0.5f to "#191B1F", 1f to "#0A0B0C")
            t.drawRect(x, y, x + 12f, y + 12f, fill)
        }
        fill.shader = null
        return android.graphics.BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    // ---------------- Kapak ----------------

    internal fun cover(c: Canvas, area: RectF, m: DashModel, speed: Float) {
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

    // ---------------- Gün batımı ----------------

    internal fun sunset(c: Canvas, area: RectF, m: DashModel, speed: Float, road: Float) {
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
            c.sprite("sun|$s|${m.over}", cx - 8f, hy - 48f, -330f, -230f, 330f, 40f) {
                text.typeface = slanted; text.textSize = 250f; text.textAlign = Paint.Align.CENTER
                text.style = Paint.Style.STROKE; text.strokeWidth = 16f; text.strokeJoin = Paint.Join.ROUND; text.color = 0xFF2A0A52.toInt(); drawText(s, 0f, 0f, text)
                text.style = Paint.Style.FILL
                text.shader = if (m.over) linear(0f, -180f, 0f, 0f, 0f to "#FFFFFF", 0.48f to "#FFC2B8", 0.5f to "#7A0A14", 0.56f to "#FF5A4A", 1f to "#FFE3DC")
                    else linear(0f, -180f, 0f, 0f, 0f to "#EAF6FF", 0.48f to "#7FC4FF", 0.5f to "#3A1D86", 0.56f to "#FF7AD0", 1f to "#FFF3FB")
                drawText(s, 0f, 0f, text); text.shader = null
            }
            c.type(if (m.hasFix) "KM/H" else "GPS YOK", cx, hy - 8f, 32f, Color.WHITE, 1, bold, glow = 13f)
            c.type(Format.km(m.tripMeters), 44f, 76f, 38f, Color.WHITE, 0, bold, glow = 10f)
            c.type(Format.minutes(m.tripMinutes), 44f, 112f, 28f, 0xFFFFC8EC.toInt())
            c.strip(m, top, 0xFFFF4FB8.toInt(), 0xFFE5A8DF.toInt())
        }
    }

    internal fun Canvas.mountains(base: Float, high: Float, seed: Int, top: String, low: String) {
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

    // ---------------- Gece şehri ----------------

    internal fun city(c: Canvas, area: RectF, m: DashModel, speed: Float, road: Float) {
        val hz = h * 0.19f; val cx = w * 0.57f
        val accent = if (m.over) 0xFFFF4A4A.toInt() else night.accent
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
            l.hud(m, night, accent)
        }
        scene(c, area) {
            c.hud(m, speed, night, accent)
        }
    }

    internal val lamps = FloatArray(2 * 4 * 12)
    /** Ön yüzdeki ışıklı pencereler: bina başına tek çizim. */
    internal fun Canvas.windows(x: Float, z: Float, high: Float, seed: Int, near: Float, px: (Float, Float) -> Float, py: (Float, Float) -> Float) {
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

    internal fun mix(color: Int, f: Float): Int {
        fun ch(s: Int, fog: Int): Int { val v = color shr s and 255; return (v + (fog - v) * f).toInt() }
        return Color.rgb(ch(16, 36), ch(8, 78), ch(0, 118))
    }

    /** Aynı sayılar için hep aynı, dağınık sonuç. */
    internal fun noise(a: Int, b: Int): Int {
        var v = a * 374761393 + b * 668265263
        v = (v xor (v ushr 13)) * 1274126177
        return (v xor (v ushr 16)) and 0x7FFFFFFF
    }

    // ---------------- Elektrikli ----------------

    internal fun electric(c: Canvas, area: RectF, m: DashModel, speed: Float, road: Float) {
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

    internal fun Canvas.bracket(x: Float, y: Float, left: Boolean, part: Float, over: Boolean) {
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

    internal fun Canvas.car(x: Float, y: Float) {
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

    // ---------------- Harita üstü paneller ----------------

    internal class Skin(val face: Int, val shade: String?, val track: Int, val bar: Int, val ink: Int, val soft: Int, val accent: Int, val edge: Int, val hot: Int, val a: String, val b: String)
    internal val night = Skin(0xD9060C18.toInt(), "050A14", 0x24FFFFFF, 0xF0081020.toInt(), Color.WHITE, 0xFFA9C4E6.toInt(), 0xFF2A9BFF.toInt(), 0x702A9BFF, 0xFFFF9592.toInt(), "#1E6BFF", "#5FF0FF")
    internal val day = Skin(0xF7FFFFFF.toInt(), null, 0x1F0B2A4A, 0xFAFFFFFF.toInt(), 0xFF0B2A4A.toInt(), 0xFF50627A.toInt(), 0xFF1769E0.toInt(), 0x260B2A4A, 0xFFC4202B.toInt(), "#0F4FB8", "#2FA8FF")

    /** Sol üstte hız, sağ üstte yol bilgisi ve levha, altta müzik. */
    internal fun Canvas.hud(m: DashModel, k: Skin, accent: Int) {
        val top = h - 154f
        if (k.shade != null) {
            fill.color = Color.BLACK; fill.shader = linear(0f, 0f, 430f, 0f, 0f to "#D9${k.shade}", 0.6f to "#80${k.shade}", 1f to "#00${k.shade}"); drawRect(-w, -h, 430f, 2 * h, fill); fill.shader = null
        }
        val cast = if (k.shade != null) Color.BLACK else 0x59203048
        shadow(fill, 26f, 6f, cast); disc(192f, 206f, 172f, k.face); fill.clearShadowLayer()
        line.color = k.edge; line.strokeWidth = 2f; drawCircle(192f, 206f, 172f, line)
        arc(192f, 206f, 150f, 0f, 240f, 16f, k.track)
        line.strokeWidth = 3f
        for (v in 0..240 step 20) { line.color = (k.ink and 0xFFFFFF) or 0x80000000.toInt(); ray(192f, 206f, rad(v.toFloat()), 124f, 134f) }
        sign(m, w - 74f, 74f, 52f)
        shadow(fill, 20f, 5f, cast); round(w - 304f, 34f, w - 142f, 116f, 22f, k.face)
        round(28f, top, w - 28f, h - 28f, 30f, k.bar); fill.clearShadowLayer()
        line.color = if (accent == k.accent) k.edge else (accent and 0xFFFFFF) or 0x70000000; line.strokeWidth = 2f; drawRoundRect(box, 30f, 30f, line)
        art(m, 44f, top + 15f, 96f, 18f, false)
    }

    internal fun Canvas.hud(m: DashModel, speed: Float, k: Skin, accent: Int) {
        beam(192f, 206f, 150f, speed, 16f, accent, if (m.over) null else keep("ring") { sweep(192f, 206f, 130f, 0f to k.a, 0.36f to k.b, 0.77f to k.b, 0.78f to k.a, 1f to k.a) })
        type(if (m.hasFix) speed.roundToInt().toString() else "–", 192f, 246f, 124f, if (m.over) k.hot else k.ink, 1, bold, glow = if (k.shade != null) 12f else 0f)
        unit(m, 192f, 282f, 26f, k.soft)
        type(Format.km(m.tripMeters), w - 223f, 71f, 30f, k.ink, 1, bold, max = 146f); type(Format.minutes(m.tripMinutes), w - 223f, 102f, 24f, k.soft, 1, max = 146f)
        strip(m, h - 162f, accent, k.soft, k.ink, k.track)
    }

    // ---------------- Tam harita ve Gündüz ----------------

    internal fun full(c: Canvas, area: RectF, m: DashModel, speed: Float, k: Skin) {
        val accent = if (m.over) 0xFFE5383B.toInt() else k.accent
        layer(0, c, area) { l ->
            if (!map) l.sampleMap(w * 0.57f, h * 0.52f, k === day)
            l.hud(m, k, accent)
        }
        scene(c, area) { c.hud(m, speed, k, accent) }
    }

    /** Önizlemede ve harita açılamazsa: uydurma bir mahalle, navigasyondaki gibi öne eğik. */
    internal fun Canvas.sampleMap(x: Float, y: Float, light: Boolean) {
        fun pick(l: Long, d: Long) = (if (light) l else d).toInt()
        drawColor(pick(0xFFE9ECE6, 0xFF172030))
        val far = y + h * 0.12f
        save(); translate(x, y)
        concat(Matrix().apply { setValues(floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, -1f / far, 1f)) })
        save(); rotate(-14f)
        val rnd = kotlin.random.Random(4); val step = 190f; val n = 12
        for (i in -n..n) for (j in -n..5) {
            val l = i * step; val t = j * step
            val park = (i * 7 + j * 5).mod(11) == 3
            fill.color = if (park) pick(0xFFC3E3BC, 0xFF17382F) else pick(0xFFF2F2EC, 0xFF1C2738)
            drawRect(l + 14f, t + 14f, l + step - 14f, t + step - 14f, fill)
            if (park) { repeat(9) { disc(l + 30f + rnd.nextFloat() * 130f, t + 30f + rnd.nextFloat() * 130f, 9f + rnd.nextFloat() * 6f, pick(0xFFA5D19B, 0xFF205043)) }; continue }
            // Binalar: gölge, ön yüz, çatı
            for (q in 0..3) {
                val bl = l + 26f + (q % 2) * 74f; val bt = t + 26f + (q / 2) * 74f; val bw = 42f + rnd.nextFloat() * 20f; val bh = 42f + rnd.nextFloat() * 20f; val up = 10f + rnd.nextFloat() * 22f
                fill.color = pick(0x26203040, 0x59000000); drawRect(bl + 8f, bt + 8f, bl + bw + 12f, bt + bh + 12f, fill)
                fill.color = pick(0xFFC9CEC8, 0xFF22314A); drawRect(bl, bt - up, bl + bw, bt + bh, fill)
                fill.color = pick(0xFFE0E3DD, 0xFF33486A); drawRect(bl, bt - up, bl + bw, bt + bh - up, fill)
            }
        }
        line.strokeCap = Paint.Cap.ROUND
        for (i in -n..n step 3) { line.color = pick(0xFFFFFFFF, 0xFF54688A); line.strokeWidth = 34f; drawLine(i * step, -n * step, i * step, 6 * step, line) }
        restore()
        // Nehir ve ana yol kıvrılarak ufka gider
        path.rewind(); path.moveTo(-1500f, -320f); path.cubicTo(-700f, -520f, -300f, -260f, 260f, -560f); path.cubicTo(700f, -800f, 1200f, -520f, 2200f, -900f)
        line.color = pick(0xFF9CCBEA, 0xFF123F66); line.strokeWidth = 96f; drawPath(path, line)
        path.rewind(); path.moveTo(0f, 900f); path.lineTo(0f, -140f); path.cubicTo(0f, -420f, 210f, -480f, 230f, -760f); path.cubicTo(250f, -1100f, 40f, -1300f, 60f, -2600f)
        line.color = pick(0xFFD9A13C, 0xFF6B4E1C); line.strokeWidth = 62f; drawPath(path, line)
        line.color = pick(0xFFFFD98A, 0xFFB98A3A); line.strokeWidth = 52f; drawPath(path, line)
        line.color = pick(0xFF0F4FB8, 0xFF0C4FA8); line.strokeWidth = 32f; drawPath(path, line)
        line.color = pick(0xFF3D8BFF, 0xFF4DB4FF); line.strokeWidth = 24f; drawPath(path, line)
        restore()
        fill.color = Color.BLACK; fill.shader = if (light) linear(0f, 0f, 0f, y * 0.8f, 0f to "#F2DCEBF5", 1f to "#00DCEBF5") else linear(0f, 0f, 0f, y * 0.8f, 0f to "#F20A1220", 1f to "#000A1220")
        drawRect(-w, -h, 2 * w, y * 0.8f, fill); fill.shader = null
        pointer(x, y, if (light) 0xFF1769E0.toInt() else 0xFF2A9BFF.toInt(), light)
    }

    internal fun Canvas.pointer(x: Float, y: Float, tone: Int, light: Boolean) {
        save(); translate(x, y); scale(1f, 0.76f); disc(0f, 0f, 78f, (tone and 0xFFFFFF) or 0x30000000); disc(0f, 0f, 62f, (tone and 0xFFFFFF) or 0x40000000)
        for (s in intArrayOf(1, -1)) {
            path.rewind(); path.moveTo(0f, -54f); path.lineTo(42f * s, 45f); path.lineTo(0f, 22f); path.close()
            fill.color = if (light) (if (s == 1) 0xFF0F4FA8.toInt() else tone) else if (s == 1) 0xFFC4DCF7.toInt() else Color.WHITE; drawPath(path, fill)
        }
        restore()
    }

    // ---------------- Dijital kokpit ----------------

    internal fun cockpit(c: Canvas, area: RectF, m: DashModel, speed: Float) {
        val x = 222f; val y = h / 2 + 12f; val mx = w - 222f; val rr = 204f
        val tone = if (m.over) 0xFFFF4A4A.toInt() else 0xFFFF8A3D.toInt()
        layer(0, c, area) { l ->
            if (!map) l.sampleMap(w / 2, h * 0.6f, false)
            // Kenarlar karanlığa karışsın
            for (s in 0..1) { fill.color = Color.BLACK; fill.shader = if (s == 0) linear(0f, 0f, 470f, 0f, 0f to "#FA04070C", 0.55f to "#D904070C", 1f to "#0004070C") else linear(w, 0f, w - 470f, 0f, 0f to "#FA04070C", 0.55f to "#D904070C", 1f to "#0004070C"); l.drawRect(-w, -h, 2 * w, 2 * h, fill); fill.shader = null }
            for (px in floatArrayOf(x, mx)) {
                shadow(fill, 40f, 10f, Color.BLACK); l.disc(px, y, rr, 0xFF0A0E15.toInt()); fill.clearShadowLayer()
                l.disc(px, y, rr, metal(px, y, -50f)); l.disc(px, y, rr - 5f, 0xFF020305.toInt())
                l.disc(px, y, rr - 9f, radial(px, y - 40f, 260f, 0f to "#1C2532", 0.6f to "#0D121B", 1f to "#05070B"))
            }
            line.strokeCap = Paint.Cap.BUTT
            for (v in 0..240 step 5) {
                val a = rad(v.toFloat()); val big = v % 20 == 0
                line.color = if (v >= 200) 0xFFFF4A4A.toInt() else if (big) Color.WHITE else white(0.45f); line.strokeWidth = if (big) 4f else 2f
                l.ray(x, y, a, if (big) 158f else 166f, 176f)
                if (v % 40 == 0) l.type(v.toString(), x + 132f * cos(a), y + 132f * sin(a) + 9f, 27f, if (v >= 200) 0xFFFF7B70.toInt() else 0xFFE6EDF5.toInt(), 1, medium)
            }
            line.strokeCap = Paint.Cap.ROUND
            l.arc(x, y, 186f, 0f, 240f, 9f, white(0.10f))
            // Sağ kadran: kapak camın arkasında
            l.round2(m, mx, y, rr - 24f, "#8C05070B", "#E005070B")
            line.color = white(0.12f); line.strokeWidth = 9f; l.drawCircle(mx, y, 186f, line)
            l.shine(x, y, rr - 9f); l.shine(mx, y, rr - 9f)
            shadow(fill, 18f, 5f, Color.BLACK); l.round(w / 2 - 128f, 22f, w / 2 + (if (m.limit != null) 34f else 128f), 104f, 22f, 0xE6060C18.toInt()); fill.clearShadowLayer()
            l.sign(m, w / 2 + 92f, 66f, 46f)
        }
        scene(c, area) {
            c.beam(x, y, 186f, speed, 10f, tone, if (m.over) null else keep("ring") { sweep(x, y, 135f, 0f to "#FF4A1F", 0.4f to "#FFC15C", 0.77f to "#FFC15C", 0.78f to "#FF4A1F", 1f to "#FF4A1F") })
            val a = rad(speed); line.color = Color.WHITE; line.strokeWidth = 6f; c.ray(x, y, a, 150f, 194f)
            c.speed(m, speed, x, y + 34f, 108f, 12f); c.unit(m, x, y + 68f, 25f, 0xFFB9C6D6.toInt())
            c.type(m.clock, x, y + 152f, 28f, 0xFFB9C6D6.toInt(), 1, medium)
            val chip = if (m.limit != null) w / 2 - 47f else w / 2
            c.type(Format.km(m.tripMeters), chip, 58f, 29f, Color.WHITE, 1, bold, max = 148f); c.type(Format.minutes(m.tripMinutes), chip, 90f, 24f, 0xFFA9C4E6.toInt(), 1, max = 148f)
            c.ring(m, mx, y, 186f, 9f, tone)
            c.type(m.title, mx, y - 18f, 36f, Color.WHITE, 1, bold, max = 310f); c.type(m.subtitle, mx, y + 20f, 26f, 0xFFD3DCE6.toInt(), 1, max = 300f)
            c.controls(m, mx, y + 90f, 96f, 1f, tone, 0xFF1B0D05.toInt())
        }
    }

    /** Yuvarlak kapak, üstüne yazı okunsun diye karartma. */
    internal fun Canvas.round2(m: DashModel, x: Float, y: Float, radius: Float, top: String, low: String) {
        art(m, x - radius, y - radius, radius * 2, radius, false)
        disc(x, y, radius + 1f, linear(0f, y - radius, 0f, y + radius, 0f to top, 1f to low))
    }

    /** Şarkının ilerleyişi: tepeden saat yönünde dolan halka. */
    internal fun Canvas.ring(m: DashModel, x: Float, y: Float, radius: Float, width: Float, color: Int) {
        val p = r.part(m); if (p <= 0f) return
        box.set(x - radius, y - radius, x + radius, y + radius); line.color = (color and 0xFFFFFF) or 0x38000000; line.strokeWidth = width * 2.2f; drawArc(box, -90f, 360f * p, false, line)
        line.color = color; line.strokeWidth = width; drawArc(box, -90f, 360f * p, false, line)
    }

    /** Camın üstündeki ışık. */
    internal fun Canvas.shine(x: Float, y: Float, radius: Float) {
        save(); path.rewind(); path.addCircle(x, y, radius, Path.Direction.CW); clipPath(path); rotate(-14f, x, y)
        box.set(x - radius * 1.25f, y - radius * 1.5f, x + radius * 0.95f, y - radius * 0.12f)
        fill.color = Color.BLACK; fill.shader = linear(0f, y - radius, 0f, y - radius * 0.12f, 0f to "#36FFFFFF", 1f to "#05FFFFFF"); drawOval(box, fill); fill.shader = null; restore()
    }

    // ---------------- Çift kadran ----------------

    internal fun dials(c: Canvas, area: RectF, m: DashModel, speed: Float) {
        val rr = 252f; val y = h / 2; val lx = 268f; val x = w - 268f; val mid = w / 2
        val amber = if (m.over) 0xFFFF4A3A.toInt() else 0xFFFFB04A.toInt()
        layer(0, c, area) { l ->
            // Fırçalanmış koyu metal pano
            l.paint(linear(0f, 0f, 0f, h, 0f to "#2B2F35", 0.5f to "#15181C", 1f to "#08090B"))
            val rnd = kotlin.random.Random(9); line.strokeCap = Paint.Cap.BUTT
            repeat(420) { val ly = -h * 0.3f + rnd.nextFloat() * h * 1.6f; val lx0 = rnd.nextFloat() * w - w / 3; line.color = if (it % 2 == 0) white(0.02f + rnd.nextFloat() * 0.035f) else 0x14000000; line.strokeWidth = 1f + rnd.nextFloat(); l.drawLine(lx0, ly, lx0 + 200f + rnd.nextFloat() * w, ly, line) }
            for (px in floatArrayOf(lx, x)) {
                shadow(fill, 46f, 20f, Color.BLACK); l.disc(px, y, rr, 0xFF111111.toInt()); fill.clearShadowLayer()
                l.disc(px, y, rr, metal(px, y, -57f)); l.disc(px, y, rr - 11f, metal(px, y, 120f)); l.disc(px, y, rr - 20f, 0xFF040405.toInt())
            }
            l.disc(x, y, rr - 22f, radial(x, y + 30f, 280f, 0f to "#2A1D12", 0.55f to "#130E0A", 1f to "#040302"))
            for (v in 0..240 step 4) {
                val a = rad(v.toFloat()); val big = v % 20 == 0; val red = v > 200
                line.color = if (red) 0xFFFF3B2E.toInt() else if (big) 0xFFFFD79A.toInt() else 0x99FFC46B.toInt(); line.strokeWidth = if (big) 5f else 2f
                if (big) shadow(line, 9f, 0f, amber); l.ray(x, y, a, if (big) 188f else 201f, 215f); line.clearShadowLayer()
                if (big) l.type(v.toString(), x + 161f * cos(a), y + 161f * sin(a) + 10f, 27f, if (red) 0xFFFF6B5E.toInt() else 0xFFFFE2B5.toInt(), 1, bold, glow = 7f)
            }
            line.strokeCap = Paint.Cap.ROUND
            l.round2(m, lx, y, rr - 38f, "#66040302", "#EB040302")
            line.color = 0x2EFFC46B; line.strokeWidth = 10f; l.drawCircle(lx, y, rr - 30f, line)
            l.sign(m, mid, y - 226f, 50f)
        }
        scene(c, area) {
            c.ring(m, lx, y, rr - 30f, 10f, amber)
            c.type(m.title, lx, y - 8f, 42f, Color.WHITE, 1, bold, max = 370f); c.type(m.subtitle, lx, y + 32f, 29f, 0xFFF0D9B8.toInt(), 1, max = 350f)
            c.controls(m, lx, y + 112f, 112f, 1.1f, amber, 0xFF241204.toInt())
            c.type(Format.km(m.tripMeters), mid, y + 232f, 32f, 0xFFFFE2B5.toInt(), 1, bold, max = 210f); c.type(Format.minutes(m.tripMinutes), mid, y + 266f, 25f, 0xFFC9B391.toInt(), 1, max = 200f)
            c.pin(x, y, speed, 202f)
        }
        layer(1, c, area) { l ->
            shadow(fill, 20f, 8f, Color.BLACK); l.disc(x, y, 80f, 0xFF111111.toInt()); fill.clearShadowLayer(); l.disc(x, y, 80f, metal(x, y, 34f))
            l.disc(x, y, 73f, radial(x, y - 30f, 110f, 0f to if (m.over) "#8E1A14" else "#33261A", 1f to if (m.over) "#3A0605" else "#0A0705"))
            l.shine(x, y, rr - 22f); l.shine(lx, y, rr - 38f)
        }
        scene(c, area) { c.speed(m, speed, x, y + 20f, 78f, 9f, Color.WHITE); c.unit(m, x, y + 47f, 20f, 0xFFF0D9B8.toInt()) }
    }

    /** Işıklı kırmızı ibre. */
    internal fun Canvas.pin(x: Float, y: Float, speed: Float, length: Float) {
        save(); translate(x, y); rotate(DashRenderer.angle(speed))
        fill.color = 0x40FF2416; path.rewind(); path.moveTo(-40f, -16f); path.lineTo(length + 6f, -7f); path.lineTo(length + 6f, 7f); path.lineTo(-40f, 16f); path.close(); drawPath(path, fill)
        path.rewind(); path.moveTo(-40f, -9f); path.lineTo(length, -2f); path.lineTo(length, 2f); path.lineTo(-40f, 9f); path.close()
        fill.color = Color.BLACK; fill.shader = keep("needle") { linear(0f, -9f, 0f, 9f, 0f to "#FF9A80", 0.5f to "#FF2A18", 1f to "#8F0B04") }; drawPath(path, fill); fill.shader = null
        restore()
    }

    // ---------------- Antika ----------------

    internal val serif = Typeface.create(Typeface.SERIF, Typeface.BOLD)
    internal fun brass(x: Float, y: Float, turn: Float) = sweep(
        x, y, turn, 0f to "#FFF3C4", 0.08f to "#C79A45", 0.18f to "#6B4716", 0.3f to "#E9C77A", 0.4f to "#A87A30", 0.5f to "#FFF0BE",
        0.6f to "#8A5F22", 0.72f to "#4F3410", 0.84f to "#DDB866", 0.93f to "#B4863A", 1f to "#FFF3C4"
    )

    internal fun antique(c: Canvas, area: RectF, m: DashModel, speed: Float) {
        val x = 330f; val y = h / 2; val rr = 288f; val oy = (h - 630f) / 2; val right = w - 50f
        val ink = 0xFF2E2013.toInt(); val ivory = 0xFFF6E9CC.toInt()
        layer(0, c, area) { l ->
            l.wood()
            shadow(fill, 48f, 22f, Color.BLACK); l.disc(x, y, rr, 0xFF3A2508.toInt()); fill.clearShadowLayer()
            l.disc(x, y, rr, brass(x, y, -57f)); l.disc(x, y, rr - 14f, brass(x, y, 125f)); l.disc(x, y, rr - 26f, 0xFF3A2508.toInt())
            l.disc(x, y, rr - 29f, radial(x - 40f, y - 60f, 380f, 0f to "#FFF8E4", 0.6f to "#F1E2BF", 1f to "#C9AE78"))
            // Çerçevenin kadrana düşen gölgesi
            for (i in 0 until 9) { line.color = Color.argb(26 - i * 2, 60, 36, 8); line.strokeWidth = 5f; l.drawCircle(x, y, rr - 31f - i * 4f, line) }
            line.color = ink; line.strokeWidth = 2f; l.arc(x, y, 236f, 0f, 240f, 2f, ink); l.arc(x, y, 214f, 0f, 240f, 1.5f, ink)
            line.strokeCap = Paint.Cap.BUTT
            for (v in 0..240 step 5) {
                val a = rad(v.toFloat()); line.color = if (v > 200) 0xFF9B1C1C.toInt() else ink; line.strokeWidth = if (v % 20 == 0) 6f else 2f
                l.ray(x, y, a, if (v % 20 == 0) 208f else 214f, 236f)
                if (v % 20 == 0) l.type(v.toString(), x + 180f * cos(a), y + 180f * sin(a) + 11f, 31f, if (v > 200) 0xFF9B1C1C.toInt() else ink, 1, serif)
            }
            line.strokeCap = Paint.Cap.ROUND
            l.type("km/h", x, y - 84f, 30f, ink, 1, serif)
            // Hız penceresi
            shadow(fill, 6f, 2f, 0x80FFFFFF.toInt()); l.round(x - 74f, y + 74f, x + 74f, y + 150f, 10f, 0xFF1A120A.toInt()); fill.clearShadowLayer()
            line.color = Color.BLACK; line.shader = linear(0f, y + 74f, 0f, y + 150f, 0f to "#6B4716", 1f to "#FFF0BE"); line.strokeWidth = 5f; l.drawRoundRect(box, 10f, 10f, line); line.shader = null
            // Pirinç çerçeveli kapak
            val t = oy + 58f
            shadow(fill, 26f, 12f, Color.BLACK); l.round(692f, t - 8f, 692f + 256f, t + 248f, 10f, 0xFF3A2508.toInt()); fill.clearShadowLayer()
            fill.color = Color.BLACK; fill.shader = linear(692f, t, 948f, t + 248f, 0f to "#FFF0BE", 0.3f to "#A87A30", 0.55f to "#F2D48E", 0.8f to "#6B4716", 1f to "#DDB866"); l.drawRoundRect(box, 10f, 10f, fill); fill.shader = null
            l.art(m, 706f, t + 6f, 228f, 4f, false)
            l.sign(m, (950f + w) / 2, oy + 116f, 58f)
            // Pirinç düğme yatağı
            shadow(fill, 14f, 6f, Color.BLACK); l.disc((700f + right) / 2, oy + 552f, 54f, 0xFF3A2508.toInt()); fill.clearShadowLayer(); l.disc((700f + right) / 2, oy + 552f, 54f, brass((700f + right) / 2, oy + 552f, 40f))
        }
        scene(c, area) {
            val s = if (m.hasFix) speed.roundToInt().toString().padStart(3) else "---"
            for (i in 0..2) {
                val dx = x - 47f + i * 47f
                box.set(dx - 21f, y + 80f, dx + 21f, y + 144f); fill.color = Color.BLACK
                fill.shader = keep(if (m.over) "drumRed" else "drum") { if (m.over) linear(0f, y + 80f, 0f, y + 144f, 0f to "#3A0605", 0.5f to "#B3261E", 1f to "#3A0605") else linear(0f, y + 80f, 0f, y + 144f, 0f to "#0E0A06", 0.5f to "#4A3A28", 1f to "#0E0A06") }
                c.drawRoundRect(box, 4f, 4f, fill); fill.shader = null
                c.type(s[i].toString().trim(), dx, y + 130f, 52f, ivory, 1, serif)
            }
            // Mavi çelik ibre ve kadrandaki gölgesi
            for (pass in 0..1) {
                c.save(); c.translate(x + if (pass == 0) 5f else 0f, y + if (pass == 0) 9f else 0f); c.rotate(DashRenderer.angle(speed))
                path.rewind(); path.moveTo(-58f, -4f); path.lineTo(120f, -7f); path.lineTo(150f, -14f); path.lineTo(222f, 0f); path.lineTo(150f, 14f); path.lineTo(120f, 7f); path.lineTo(-58f, 4f); path.close()
                fill.color = 0x40301C06; if (pass == 1) { fill.color = Color.BLACK; fill.shader = keep("steel") { linear(0f, -14f, 0f, 14f, 0f to "#5A7FB0", 0.48f to "#1C355E", 0.52f to "#0C1A33", 1f to "#24406E") } }
                c.drawPath(path, fill); fill.shader = null; c.drawCircle(-58f, 0f, 13f, fill.apply { color = if (pass == 0) 0x40301C06 else 0xFF162B4D.toInt() }); c.restore()
            }
        }
        layer(1, c, area) { l ->
            shadow(fill, 10f, 5f, 0x99000000.toInt()); l.disc(x, y, 27f, 0xFF3A2508.toInt()); fill.clearShadowLayer(); l.disc(x, y, 27f, brass(x, y, 30f)); l.disc(x, y, 11f, radial(x - 3f, y - 4f, 16f, 0f to "#FFF6D0", 1f to "#7A5218"))
            l.shine(x, y, rr - 29f)
        }
        scene(c, area) {
            val sx = (950f + w) / 2; val soft = 0xFFE3C994.toInt()
            c.type(if (m.hasFix) Format.km(m.tripMeters) else "GPS yok", sx, oy + 222f, 30f, ivory, 1, serif, max = w - 970f); c.type(Format.minutes(m.tripMinutes), sx, oy + 256f, 25f, soft, 1, Typeface.SERIF, max = w - 970f)
            c.type(m.title, 700f, oy + 368f, 42f, ivory, 0, serif, max = right - 700f); c.type(m.subtitle, 700f, oy + 410f, 30f, soft, 0, Typeface.SERIF, max = right - 700f)
            c.progress(m, 700f, oy + 438f, right - 700f, 0xFFE9C77A.toInt(), false)
            c.controls(m, (700f + right) / 2, oy + 552f, 136f, 1f, 0x00E9C77A, ink, ivory)
        }
    }

    /** Cilalı ceviz: dalgalı damarlar ve üstten vuran ışık. */
    internal fun Canvas.wood() {
        paint(linear(0f, 0f, w, h, 0f to "#5B3419", 0.45f to "#43240F", 1f to "#2A1508"))
        val rnd = kotlin.random.Random(12)
        for (i in 0 until 150) {
            val base = -h * 0.35f + i * h * 1.7f / 150; val dark = rnd.nextInt(3) > 0; val f = 0.8f + rnd.nextFloat() * 0.5f
            path.rewind(); var x = -w * 0.3f
            while (x <= w * 1.3f) { val y = base + sin(x / 260f + i * 0.05f) * 22f + sin(x / 97f * f + i * 0.21f) * 5f; if (x == -w * 0.3f) path.moveTo(x, y) else path.lineTo(x, y); x += 24f }
            line.color = if (dark) Color.argb(26 + rnd.nextInt(50), 20, 8, 2) else Color.argb(14 + rnd.nextInt(24), 196, 124, 62); line.strokeWidth = 1f + rnd.nextFloat() * 5f; drawPath(path, line)
        }
        paint(linear(0f, 0f, 0f, h, 0f to "#33FFD9A0", 0.3f to "#00FFD9A0", 0.31f to "#00000000", 1f to "#80000000"))
    }

    // ---------------- Sade büyük rakam ----------------

    internal fun big(c: Canvas, area: RectF, m: DashModel, speed: Float) {
        val fy = h - 212f; val top = h - 150f; val rx = w - 150f; val cx = (rx - 90f) / 2 + 10f
        val tone = if (m.over) 0xFFFF3B30.toInt() else 0xFFFF8A3D.toInt()
        val high = min(330f, (fy - 40f) / 0.74f)
        layer(0, c, area) { l ->
            if (r.sample) l.sampleMap(w * 0.70f, h * 0.34f, false)
            if (map) { l.drawColor(if (m.bright) 0xA6050608.toInt() else 0x2E050608); fill.color = Color.BLACK; fill.shader = linear(0f, fy - 60f, 0f, h, 0f to "#00050608", 0.4f to "#E6050608", 1f to "#FA050608"); l.drawRect(-w, fy - 60f, 2 * w, 2 * h, fill); fill.shader = null }
            else {
                l.paint(radial(cx, fy - 120f, 900f, 0f to if (m.over) "#3A1012" else "#232833", 0.5f to "#0D0F14", 1f to "#030405"))
                fill.color = Color.BLACK; fill.shader = linear(0f, fy, 0f, h, 0f to "#1B1E25", 0.35f to "#0A0B0E", 1f to "#030405"); l.drawRect(-w, fy, 2 * w, 2 * h, fill); fill.shader = null
            }
            l.round(36f, fy - 3f, w - 36f, fy + 3f, 3f, white(0.16f))
            l.sign(m, rx, 104f, 70f)
            l.art(m, 40f, top + 14f, 110f, 18f)
        }
        scene(c, area) {
            val s = if (m.hasFix) speed.roundToInt().toString() else "–"
            val wide = high * 0.95f
            fun digits(top: String, mid: String, low: String) { text.typeface = bold; text.textSize = high; text.textAlign = Paint.Align.CENTER; text.color = Color.BLACK; text.shader = linear(0f, -high * 0.74f, 0f, 14f, 0f to top, 0.55f to mid, 1f to low) }
            c.sprite("big|$s|$high|${m.over}", cx, fy - 14f, -wide, -high * 0.9f, wide, 40f) {
                if (m.over) digits("#FFE1DC", "#FF8A7D", "#D92B20") else digits("#FFFFFF", "#E3E8EF", "#8F9AA8")
                text.setShadowLayer(22f, 0f, 6f, Color.BLACK); drawText(s, 0f, 0f, text); text.clearShadowLayer(); text.shader = null
            }
            // Zemindeki yansıma
            if (!map) c.sprite("mirror|$s|$high|${m.over}", cx, fy, -wide, 4f, wide, 74f) {
                digits("#000000", "#000000", "#000000"); text.shader = linear(0f, 0f, 0f, -74f, 0f to if (m.over) "#59FF6A5E" else "#4DC8D2E0", 1f to "#00C8D2E0")
                scale(1f, -1f); drawText(s, 0f, -14f, text); text.shader = null
            }
            val end = 36f + (w - 72f) * (speed / DashRenderer.SCALE_MAX).coerceIn(0f, 1f)
            for (i in 5 downTo 1) c.round(36f, fy - 3f - i * 3f, end, fy + 3f + i * 3f, 3f + i * 3f, (tone and 0xFFFFFF) or 0x14000000)
            c.round(36f, fy - 3f, end, fy + 3f, 3f, tone); c.disc(end, fy, 9f, Color.WHITE)
            c.unit(m, rx, 222f, 32f, 0xFFB7C0CC.toInt())
            c.type(Format.km(m.tripMeters), rx, 290f, 40f, Color.WHITE, 1, bold, glow = if (map) 8f else 0f, max = 240f); c.type(Format.minutes(m.tripMinutes), rx, 328f, 28f, 0xFFB7C0CC.toInt(), 1, max = 230f)
            c.strip(m, top - 4f, tone, 0xFFB7C0CC.toInt())
        }
    }

    // ---------------- Gece yolu ----------------

    internal fun road(c: Canvas, area: RectF, m: DashModel, speed: Float, phase: Float) {
        val hz = h * 0.47f; val cx = w / 2; val top = h - 154f
        val tone = if (m.over) 0xFFFF4A4A.toInt() else 0xFFFFB04A.toInt()
        fun d(t: Float) = 0.03f + t * 0.97f
        fun y(t: Float) = hz + (h - hz) * t
        fun Canvas.lane(x0: Float, x1: Float, t0: Float, t1: Float, color: Int) {
            path.rewind(); path.moveTo(cx + x0 * d(t0), y(t0)); path.lineTo(cx + x1 * d(t0), y(t0)); path.lineTo(cx + x1 * d(t1), y(t1)); path.lineTo(cx + x0 * d(t1), y(t1)); path.close(); fill.color = color; drawPath(path, fill)
        }
        layer(0, c, area) { l ->
            l.paint(linear(0f, 0f, 0f, hz, 0f to "#03050C", 0.55f to "#0A1730", 0.85f to "#1E3354", 1f to "#4A4B5C"))
            val rnd = kotlin.random.Random(21)
            repeat(160) { val v = rnd.nextFloat(); l.disc(rnd.nextFloat() * w * 1.4f - w * 0.2f, rnd.nextFloat() * hz * 0.75f, 0.5f + v * v * 1.5f, white(0.15f + rnd.nextFloat() * 0.7f)) }
            // Ay ve halesi
            l.glow(w * 0.24f, 92f, 190f, 0x40BFD4FF); l.disc(w * 0.24f, 92f, 34f, radial(w * 0.24f - 10f, 82f, 52f, 0f to "#FFFDF2", 0.6f to "#E4E3DA", 1f to "#A9AFC0"))
            for ((mx, my, mr) in listOf(Triple(8f, -8f, 7f), Triple(-10f, 9f, 9f), Triple(12f, 13f, 5f))) l.disc(w * 0.24f + mx, 92f + my, mr, 0x26606880)
            // Uzaktaki şehrin ışığı, tepeler ve ağaçlar
            l.save(); l.translate(cx, hz); l.scale(1f, 0.22f); l.glow(0f, 0f, 420f, 0x8CFFB469.toInt()); l.restore()
            for (k in 0..1) {
                path.rewind(); path.moveTo(-w, hz + 4f); var px = -w * 0.3f
                while (px <= w * 1.3f) { path.lineTo(px, hz - (if (k == 0) 34f else 14f) - (sin(px / 210f + k * 2f) + 1) * (if (k == 0) 26f else 12f)); px += 20f }
                path.lineTo(2 * w, hz + 4f); path.close(); fill.color = if (k == 0) 0xFF16243C.toInt() else 0xFF0B1424.toInt(); l.drawPath(path, fill)
            }
            fill.color = Color.BLACK; fill.shader = linear(0f, hz, 0f, h, 0f to "#0B1420", 0.3f to "#0A110F", 1f to "#050906"); l.drawRect(-w, hz, 2 * w, 2 * h, fill); fill.shader = null
            for (s in intArrayOf(-1, 1)) for (i in 0 until 70) {
                val f = i / 69f; val px = cx + s * (60f + f * f * (w * 0.75f)); val th = (18f + rnd.nextFloat() * 26f) * (0.5f + f * 2.6f); val by = hz + 3f + f * f * 70f
                fill.color = Color.rgb((6 + 8 * (1 - f)).toInt(), (14 + 10 * (1 - f)).toInt(), (20 + 18 * (1 - f)).toInt())
                path.rewind(); for (j in 0..2) { val a = by - th * (0.28f * j); val hw = th * (0.24f - 0.055f * j); path.moveTo(px - hw, a); path.lineTo(px, a - th * 0.46f); path.lineTo(px + hw, a); path.close() }; l.drawPath(path, fill)
            }
            // Asfalt, ince pürüz, far ışığı
            path.rewind(); path.moveTo(cx - 520f * d(0f), hz); path.lineTo(cx + 520f * d(0f), hz); path.lineTo(cx + 520f * d(1.5f), y(1.5f)); path.lineTo(cx - 520f * d(1.5f), y(1.5f)); path.close()
            fill.color = Color.BLACK; fill.shader = linear(0f, hz, 0f, h, 0f to "#1A2230", 0.3f to "#20242B", 1f to "#2E3138"); l.drawPath(path, fill); fill.shader = null
            l.save(); l.clipPath(path)
            repeat(2600) { val t = rnd.nextFloat().pow(1.4f) * 1.2f; line.strokeWidth = 0.6f + 2.4f * t; line.color = if (it % 2 == 0) white(0.03f + rnd.nextFloat() * 0.06f) else 0x30000000; l.drawPoint(cx + (rnd.nextFloat() * 2 - 1) * 520f * d(t), y(t), line) }
            l.save(); l.translate(cx, y(0.62f)); l.scale(1f, 0.42f); l.glow(0f, 0f, 520f, 0x73FFF1CF); l.glow(0f, 60f, 300f, 0x40FFF6E0); l.restore()
            l.restore()
            for (s in intArrayOf(-1, 1)) l.lane(s * 470f - 7f, s * 470f + 7f, 0.004f, 1.4f, 0xE6F2F2EA.toInt())
            // Öndeki arabanın stop lambaları
            for (s in intArrayOf(-1, 1)) { val lx = cx + 330f * d(0.07f) + s * 11f; l.glow(lx, y(0.07f) - 9f, 26f, 0xB3FF2A1E.toInt()); l.disc(lx, y(0.07f) - 9f, 3.4f, 0xFFFFB0A6.toInt()) }
            // Bariyer
            for (i in 0..1) {
                path.rewind(); path.moveTo(cx + 600f * d(0f), hz - (44f - i * 26f) * d(0f)); path.lineTo(cx + 600f * d(1.4f), y(1.4f) - (120f - i * 46f) * d(1.4f)); path.lineTo(cx + 600f * d(1.4f), y(1.4f) - (92f - i * 46f) * d(1.4f)); path.lineTo(cx + 600f * d(0f), hz - (30f - i * 26f) * d(0f)); path.close()
                fill.color = Color.BLACK; fill.shader = linear(cx, 0f, w, 0f, 0f to "#3B4557", 0.6f to "#9AA3AF", 1f to "#D5DAE0"); l.drawPath(path, fill); fill.shader = null
            }
        }
        scene(c, area) {
            for (i in 0 until 10) {
                val t = ((i + phase) / 10f).pow(2.4f)
                for (s in intArrayOf(-1, 1)) c.lane(s * 157f - 6f, s * 157f + 6f, t, t + 0.10f * kotlin.math.sqrt(t) + 0.002f, Color.argb((255 * (0.35f + t).coerceAtMost(0.95f)).toInt(), 244, 244, 236))
            }
            // Kenar direkleri: siyah bant ve reflektör
            for (i in 0 until 6) {
                val t = ((i + phase) / 6f).pow(2.4f) * 1.3f; val k = d(t)
                for (s in intArrayOf(-1, 1)) {
                    if (y(t) > h - 40f) continue // müzik çubuğunun altından görünmesin
                    val px = cx + s * 548f * k; val by = y(t); val hw = 9f * k; val ph = 150f * k
                    c.round(px - hw, by - ph, px + hw, by, hw * 0.5f, 0xFFDDE1E6.toInt()); fill.color = 0xFF15171B.toInt(); c.drawRect(px - hw, by - ph * 0.86f, px + hw, by - ph * 0.58f, fill)
                    c.disc(px, by - ph * 0.72f, 13f * k, 0x4DFFC46B); c.round(px - hw * 0.5f, by - ph * 0.80f, px + hw * 0.5f, by - ph * 0.64f, 1f, 0xFFFFD79A.toInt())
                }
            }
        }
        layer(1, c, area) { l ->
            l.sign(m, w - 78f, 78f, 54f)
            shadow(fill, 26f, 0f, Color.BLACK); l.round(28f, top, w - 28f, h - 28f, 30f, 0xEB0A0E16.toInt()); fill.clearShadowLayer()
            line.color = (tone and 0xFFFFFF) or 0x59000000; line.strokeWidth = 2f; l.drawRoundRect(box, 30f, 30f, line)
            l.art(m, 44f, top + 15f, 96f, 18f, false)
        }
        scene(c, area) {
            c.speed(m, speed, cx, hz - 92f, 196f, 16f); c.unit(m, cx, hz - 50f, 30f, 0xFFD6DEEA.toInt())
            c.type(Format.km(m.tripMeters), w - 150f, 76f, 34f, Color.WHITE, 2, bold, glow = 6f, max = 190f); c.type(Format.minutes(m.tripMinutes), w - 150f, 110f, 26f, 0xFFB9C6D6.toInt(), 2, max = 190f)
            c.strip(m, top - 8f, tone, 0xFFB9C6D6.toInt())
        }
    }

    // ---------------- Retro dijital ----------------

    // Yedi parça: a üst, b sağ üst, c sağ alt, d alt, e sol alt, f sol üst, g orta
    internal val digits = arrayOf("abcdef", "bc", "abged", "abgcd", "fgbc", "afgcd", "afgedc", "abc", "abcdefg", "abcdfg")
    internal fun segment(k: Char) {
        val a = 150f; val b = 122f; val t = 13f
        fun flat(y: Float) { path.rewind(); path.moveTo(4f, y); path.lineTo(4f + t, y - t); path.lineTo(a - 4f - t, y - t); path.lineTo(a - 4f, y); path.lineTo(a - 4f - t, y + t); path.lineTo(4f + t, y + t); path.close() }
        fun tall(x: Float, y: Float) { path.rewind(); path.moveTo(x, y + 4f); path.lineTo(x + t, y + 4f + t); path.lineTo(x + t, y + b - 4f - t); path.lineTo(x, y + b - 4f); path.lineTo(x - t, y + b - 4f - t); path.lineTo(x - t, y + 4f + t); path.close() }
        when (k) { 'a' -> flat(0f); 'g' -> flat(b); 'd' -> flat(2 * b); 'f' -> tall(0f, 0f); 'b' -> tall(a, 0f); 'e' -> tall(0f, b); else -> tall(a, b) }
    }

    internal fun retro(c: Canvas, area: RectF, m: DashModel, speed: Float) {
        val on = if (m.over) 0xFFFF6A55.toInt() else 0xFF6CFFE0.toInt(); val amber = 0xFFFFB648.toInt()
        val oy = (h - 630f) / 2; val x0 = 92f; val y0 = oy + 174f; val mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        val rx = w - 250f; val step = (w - 150f) / 48f
        fun Canvas.cell(i: Int, ox: Float, oy1: Float, draw: () -> Unit) { save(); translate(ox + 40f + i * 206f, oy1); skew(-0.09f, 0f); draw(); restore() }
        fun bar(i: Int) { val t = i / 47f; box.set(76f + i * step, oy + 112f - 14f - 46f * t * t - 10f * t, 76f + i * step + step - 6f, oy + 112f) }
        layer(0, c, area) { l ->
            l.paint(linear(0f, 0f, 0f, h, 0f to "#3A3D42", 0.08f to "#16181B", 0.92f to "#0C0D0F", 1f to "#2B2E33"))
            shadow(fill, 12f, 0f, Color.BLACK); l.round(20f, 20f, w - 20f, h - 20f, 30f, 0xFF030707.toInt()); fill.clearShadowLayer()
            fill.color = Color.BLACK; fill.shader = if (m.over) radial(w * 0.36f, oy + 280f, 700f, 0f to "#2A0E0A", 0.6f to "#120505", 1f to "#050202") else radial(w * 0.36f, oy + 280f, 700f, 0f to "#07251F", 0.6f to "#041210", 1f to "#020606"); l.drawRoundRect(box, 30f, 30f, fill); fill.shader = null
            line.color = Color.BLACK; line.shader = linear(0f, 0f, 0f, h, 0f to "#0A0B0C", 0.5f to "#4A4E55", 1f to "#C9CED4"); line.strokeWidth = 4f; l.drawRoundRect(box, 30f, 30f, line); line.shader = null
            // Sönük parçalar camın arkasında belli belirsiz
            fill.color = (on and 0xFFFFFF) or 0x12000000
            for (i in 0..2) l.cell(i, x0, y0) { for (k in "abcdefg") { segment(k); l.drawPath(path, fill) } }
            for (i in 0 until 48) { bar(i); l.drawRoundRect(box, 3f, 3f, fill) }
            line.color = (on and 0xFFFFFF) or 0x40000000; line.strokeWidth = 2f; l.drawLine(60f, oy + 452f, w - 60f, oy + 452f, line)
            for (v in 0..240 step 40) l.type(v.toString(), 76f + v / 240f * (w - 162f), oy + 142f, 22f, (on and 0xFFFFFF) or 0x99000000.toInt(), 1, mono)
            l.sign(m, rx + 56f, oy + 282f, 54f)
            l.art(m, 62f, oy + 474f, 106f, 12f, false)
        }
        scene(c, area) {
            for (i in 0 until 48) {
                if (!m.hasFix || i * 5 >= speed) break
                bar(i); val color = if (i >= 40) 0xFFFF5A4A.toInt() else if (i >= 26) amber else on
                fill.color = (color and 0xFFFFFF) or 0x30000000; box.inset(-4f, -4f); c.drawRoundRect(box, 6f, 6f, fill); box.inset(4f, 4f); fill.color = color; c.drawRoundRect(box, 3f, 3f, fill)
            }
            val s = if (m.hasFix) speed.roundToInt().toString().padStart(3) else "---"
            c.sprite("seg|$s|$on", x0, y0, -30f, -40f, 660f, 290f) {
                for (i in 0..2) cell(i, 0f, 0f) {
                    for (k in when (s[i]) { '-' -> "g"; ' ' -> ""; else -> digits[s[i] - '0'] }) {
                        segment(k)
                        for (g in 3 downTo 1) { line.color = (on and 0xFFFFFF) or 0x1A000000; line.strokeWidth = g * 11f; drawPath(path, line) }
                        fill.color = on; drawPath(path, fill)
                    }
                }
            }
            c.type(if (m.hasFix) "km/h" else "GPS yok", rx, oy + 206f, 38f, on, 0, mono, glow = 9f, max = 200f)
            c.type(Format.km(m.tripMeters), rx, oy + 384f, 36f, amber, 0, mono, glow = 9f, max = 200f); c.type(Format.minutes(m.tripMinutes), rx, oy + 424f, 28f, amber, 0, mono, glow = 7f, max = 200f)
            val room = w - 192f - 380f
            c.type(m.title, 192f, oy + 516f, 36f, on, 0, mono, glow = 7f, max = room); c.type(m.subtitle, 192f, oy + 552f, 25f, (on and 0xFFFFFF) or 0xBF000000.toInt(), 0, Typeface.MONOSPACE, max = room)
            c.progress(m, 192f, oy + 572f, room, on, false, (on and 0xFFFFFF) or 0x26000000)
            c.controls(m, w - 216f, oy + 530f, 112f, 1.05f, on, 0xFF03211B.toInt(), on)
        }
        layer(1, c, area) { l ->
            // İnce tel ızgara ve cam parlaması
            line.strokeCap = Paint.Cap.BUTT; line.strokeWidth = 1.4f; line.color = 0x47000000
            var y = 22f; while (y < h - 22f) { l.drawLine(22f, y, w - 22f, y, line); y += 5f }
            line.strokeCap = Paint.Cap.ROUND
            path.rewind(); path.moveTo(w * 0.52f, 24f); path.lineTo(w * 0.80f, 24f); path.lineTo(w * 0.56f, h - 24f); path.lineTo(w * 0.28f, h - 24f); path.close()
            fill.color = Color.BLACK; fill.shader = linear(0f, 0f, 0f, h, 0f to "#17FFFFFF", 1f to "#03FFFFFF"); l.drawPath(path, fill); fill.shader = null
        }
    }

    // ---------------- Kapak resmi ----------------

    internal fun picture(m: DashModel): Bitmap = m.cover ?: stock

    /** Kapak yokken: ışıklı daireler ve dalgalar. */
    internal val stock: Bitmap by lazy {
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
    internal fun blurred(src: Bitmap): Bitmap {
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

    internal fun Canvas.art(m: DashModel, x: Float, y: Float, s: Float, corner: Float, raised: Boolean = true) {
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
    internal fun Canvas.strip(m: DashModel, top: Float, tone: Int, soft: Int, ink: Int = Color.WHITE, track: Int = white(0.18f)) {
        val room = w - 184f - 382f
        type(m.title, 184f, top + 56f, 40f, ink, 0, bold, max = room)
        type(m.subtitle, 184f, top + 91f, 27f, soft, max = room)
        progress(m, 184f, top + 112f, room, tone, false, track)
        controls(m, w - 210f, top + 71f, 118f, 1.1f, tone, Color.WHITE, ink)
    }

    internal fun Canvas.speed(m: DashModel, speed: Float, x: Float, y: Float, size: Float, glow: Float, over: Int = 0xFFFF9592.toInt()) =
        type(if (m.hasFix) speed.roundToInt().toString() else "–", x, y, size, if (m.over) over else Color.WHITE, 1, bold, glow = glow)

    internal fun Canvas.unit(m: DashModel, x: Float, y: Float, size: Float, color: Int) = type(if (m.hasFix) "km/h" else "GPS yok", x, y, size, color, 1)

    /** [align]: 0 sol, 1 orta, 2 sağ. */
    internal fun Canvas.type(s: String, x: Float, y: Float, size: Float, color: Int, align: Int = LEFT_ALIGN, face: Typeface = regular, glow: Float = 0f, max: Float = 0f) {
        if (s.isEmpty()) return
        text.textSize = size; text.color = color; text.typeface = face
        text.textAlign = when (align) { 0 -> Paint.Align.LEFT; 1 -> Paint.Align.CENTER; else -> Paint.Align.RIGHT }
        val shown = if (max <= 0f || text.measureText(s) <= max) s else s.take(text.breakText(s, true, max - text.measureText("…"), null)).trimEnd() + "…"
        if (glow <= 0f) { drawText(shown, x, y, text); return }
        if (inLayer) { text.setShadowLayer(glow, 0f, 0f, color); drawText(shown, x, y, text); text.clearShadowLayer(); return }
        val wide = text.measureText(shown); val pad = glow * 2 + 4f
        val from = when (align) { 0 -> 0f; 1 -> -wide / 2; else -> -wide }
        sprite("$shown|$size|$color|$align|${face.hashCode()}|$glow", x, y, from - pad, -size - pad, from + wide + pad, size * 0.3f + pad) {
            text.setShadowLayer(glow, 0f, 0f, color); drawText(shown, 0f, 0f, text); text.clearShadowLayer()
        }
    }

    internal fun Canvas.progress(m: DashModel, x: Float, y: Float, length: Float, color: Int, times: Boolean, track: Int = white(0.18f)) {
        if (m.durationMs <= 0) return
        val p = r.part(m)
        round(x, y, x + length, y + 6f, 3f, track)
        round(x, y - 4f, x + length * p, y + 10f, 7f, (color and 0xFFFFFF) or 0x40000000)
        round(x, y, x + length * p, y + 6f, 3f, color); disc(x + length * p, y + 3f, 10f, color); disc(x + length * p, y + 3f, 7f, Color.WHITE)
        if (times) { type(Format.time(m.positionMs), x, y + 42f, 24f, white(0.72f)); type(Format.time(m.durationMs), x + length, y + 42f, 24f, white(0.72f), 2) }
    }

    internal fun Canvas.controls(m: DashModel, x: Float, y: Float, gap: Float, k: Float, color: Int, ink: Int, side: Int = Color.WHITE) {
        for (d in intArrayOf(-1, 1)) {
            val cx = x + d * gap
            fill.color = side
            path.rewind(); path.moveTo(cx - 12f * d * k, y - 15f * k); path.lineTo(cx + 11f * d * k, y); path.lineTo(cx - 12f * d * k, y + 15f * k); path.close(); drawPath(path, fill)
            val e = cx + 11f * d * k; drawRect(min(e, e + 5f * d * k), y - 15f * k, max(e, e + 5f * d * k), y + 15f * k, fill)
        }
        disc(x, y, 50f * k, (color and 0xFFFFFF) or 0x2E000000); disc(x, y, 44f * k, (color and 0xFFFFFF) or 0x40000000); disc(x, y, 38f * k, color)
        fill.color = ink
        if (m.playing) { drawRect(x - 12f * k, y - 15f * k, x - 4f * k, y + 15f * k, fill); drawRect(x + 4f * k, y - 15f * k, x + 12f * k, y + 15f * k, fill) }
        else { path.rewind(); path.moveTo(x - 11f * k, y - 17f * k); path.lineTo(x + 18f * k, y); path.lineTo(x - 11f * k, y + 17f * k); path.close(); drawPath(path, fill) }
        r.button(Tap.PREV, (x - gap) / K, y / K, 13f * k); r.button(Tap.PLAY, x / K, y / K, 13f * k); r.button(Tap.NEXT, (x + gap) / K, y / K, 13f * k)
    }

    internal fun Canvas.sign(m: DashModel, x: Float, y: Float, s: Float) {
        plate(m, x, y, s)
        // Az ileride sınır değişiyor: sağ alt köşede küçük levha
        m.nextLimit?.takeIf { m.limit != null && it != m.limit }?.let { disc(x + s * 0.80f, y + s * 0.80f, s * 0.64f, 0xFF10151C.toInt()); plate(m.copy(limit = it), x + s * 0.80f, y + s * 0.80f, s * 0.56f) }
    }

    private fun Canvas.plate(m: DashModel, x: Float, y: Float, s: Float) {
        val limit = m.limit ?: return
        shadow(fill, 15f, 5f, 0x99000000.toInt()); disc(x, y, s, Color.WHITE); fill.clearShadowLayer()
        if (limit == SpeedLimits.NONE) { save(); scale(K, K); r.sign(this, m, x / K, y / K, s / K); restore(); return }
        disc(x, y, s, linear(0f, y - s, 0f, y + s, 0f to "#FF4A4A", 1f to "#B80F18")); disc(x, y, s * 0.77f, linear(0f, y - s, 0f, y + s, 0f to "#FFFFFF", 1f to "#D9DCE2"))
        val t = limit.toString(); val size = s * if (t.length >= 3) 0.76f else 0.98f
        type(t, x, y + size * 0.355f, size, 0xFF15161A.toInt(), 1, bold)
    }

    internal fun Canvas.glass(l: Float, t: Float, rr: Float, b: Float, corner: Float) {
        shadow(fill, 29f, 12f, 0x73000000); round(l, t, rr, b, corner, 0x800A0A12.toInt()); fill.clearShadowLayer()
        fill.color = Color.BLACK; fill.shader = linear(0f, t, 0f, b, 0f to "#2BFFFFFF", 1f to "#0DFFFFFF"); drawRoundRect(box, corner, corner, fill); fill.shader = null
        line.color = Color.BLACK; line.shader = linear(l, t, rr, b, 0f to "#8CFFFFFF", 0.4f to "#14FFFFFF", 1f to "#38FFFFFF"); line.strokeWidth = 1.5f; drawRoundRect(box, corner, corner, line); line.shader = null
    }

    internal fun rad(speed: Float) = DashRenderer.angle(speed) * PI.toFloat() / 180f
    internal fun white(a: Float) = Color.argb((255 * a).toInt().coerceIn(0, 255), 255, 255, 255)
    internal fun shadow(p: Paint, radius: Float, dy: Float, color: Int) = p.setShadowLayer(radius, 0f, dy, color)

    internal fun Canvas.ray(x: Float, y: Float, a: Float, from: Float, to: Float) = drawLine(x + from * cos(a), y + from * sin(a), x + to * cos(a), y + to * sin(a), line)
    internal fun Canvas.disc(x: Float, y: Float, radius: Float, color: Int) { fill.color = color; drawCircle(x, y, radius, fill) }
    internal fun Canvas.disc(x: Float, y: Float, radius: Float, s: Shader) { fill.color = Color.BLACK; fill.shader = s; drawCircle(x, y, radius, fill); fill.shader = null }
    internal fun Canvas.round(l: Float, t: Float, rr: Float, b: Float, corner: Float, color: Int) { fill.color = color; box.set(l, t, rr, b); drawRoundRect(box, corner, corner, fill) }
    internal fun Canvas.paint(s: Shader) { fill.color = Color.BLACK; fill.shader = s; drawPaint(fill); fill.shader = null }
    internal fun Canvas.shade(l: Float, t: Float, s: Shader) { fill.color = Color.BLACK; fill.shader = s; drawRect(l - w, t, 2 * w, 2 * h, fill); fill.shader = null }
    internal fun Canvas.glow(x: Float, y: Float, radius: Float, color: Int) = disc(x, y, radius, RadialGradient(x, y, radius, color, color and 0xFFFFFF, Shader.TileMode.CLAMP))
    internal fun Canvas.arc(x: Float, y: Float, radius: Float, from: Float, to: Float, width: Float, color: Int) {
        line.color = color; line.strokeWidth = width; box.set(x - radius, y - radius, x + radius, y + radius)
        drawArc(box, DashRenderer.angle(from), DashRenderer.angle(to) - DashRenderer.angle(from), false, line)
    }
    /** Işıyan hız yayı. */
    internal fun Canvas.beam(x: Float, y: Float, radius: Float, speed: Float, width: Float, color: Int, ring: Shader?) {
        if (speed < 0.3f) return
        for (i in 8 downTo 1) arc(x, y, radius, 0f, speed, width * (1 + i * 0.3f), (color and 0xFFFFFF) or 0x0B000000)
        line.shader = ring; arc(x, y, radius, 0f, speed, width, color); line.shader = null
    }

    internal fun linear(x0: Float, y0: Float, x1: Float, y1: Float, vararg s: Pair<Float, String>) =
        LinearGradient(x0, y0, x1, y1, colors(s), stops(s), Shader.TileMode.CLAMP)
    internal fun radial(x: Float, y: Float, radius: Float, vararg s: Pair<Float, String>) = RadialGradient(x, y, radius, colors(s), stops(s), Shader.TileMode.CLAMP)
    internal fun sweep(x: Float, y: Float, turn: Float, vararg s: Pair<Float, String>) =
        SweepGradient(x, y, colors(s), stops(s)).apply { setLocalMatrix(Matrix().apply { setRotate(turn, x, y) }) }
    internal fun colors(s: Array<out Pair<Float, String>>) = IntArray(s.size) { Color.parseColor(s[it].second) }
    internal fun stops(s: Array<out Pair<Float, String>>) = FloatArray(s.size) { s[it].first }
}
