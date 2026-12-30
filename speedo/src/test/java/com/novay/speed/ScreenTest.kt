package com.novay.speed

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.location.Location
import android.view.View
import androidx.car.app.HandshakeInfo
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.testing.ScreenController
import androidx.car.app.testing.TestCarContext
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Çizim ve şablon testleri. Görüntüler build/ekranlar klasörüne yazılır, CI'da incelenir. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ScreenTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val out = File("build/ekranlar").apply { mkdirs() }

    @Before fun izin() = shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

    /** Gerçekte Auto bağlanırken bildirir: destekli Car App API düzeyi 7. */
    private fun car() = TestCarContext.createCarContext(app).apply { updateHandshakeInfo(HandshakeInfo("com.google.android.projection.gearhead", 7)) }

    private fun save(b: Bitmap, name: String) = File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }

    private fun render(d: Design, m: DashModel, w: Int, h: Int, map: Boolean = false, r: DashRenderer = DashRenderer()): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        if (map) c.drawColor(0xFF38414E.toInt())
        r.draw(c, RectF(0f, 0f, w.toFloat(), h.toFloat()), d, m, m.speed.toFloat(), 1.2f, 0.3f, map)
        return b
    }

    @Test fun tasarimlarCizilir() {
        val uzun = MainActivity.SAMPLE.copy(
            speed = 188, limit = 120, title = "Çok uzun bir şarkı adı burada yazıyor ve sığmıyor", subtitle = "Uzun isimli bir sanatçı ve arkadaşları",
            tripMeters = 1_234_000.0, tripMinutes = 754
        )
        for (d in Design.entries) {
            save(render(d, MainActivity.SAMPLE, 1140, 630), "${d.key}-1-normal")
            save(render(d, uzun, 1400, 620), "${d.key}-2-genis-uzun")
            save(render(d, MainActivity.SAMPLE.copy(limit = SpeedLimits.NONE), 800, 600, map = true), "${d.key}-3-dar-harita")
            save(render(d, DashModel(clock = "21:10"), 1140, 630), "${d.key}-4-gps-yok")
        }
        save(render(Design.DAY, DashModel(needsPermission = true), 1140, 630), "izin")
        assertEquals(Design.entries.size * 4 + 1, out.listFiles { f -> f.isFile && f.name != "telefon.png" }!!.size)
    }

    @Test fun haritaVerisiOkunur() {
        val d = RoadTileStore.parse(
            """{"elements":[
              {"type":"way","id":1,"tags":{"highway":"primary","name":"Hauptstraße; B 243","maxspeed":"70"},"geometry":[{"lat":51.72,"lon":10.25},{"lat":51.73,"lon":10.25}]},
              {"type":"way","id":2,"tags":{"natural":"water"},"geometry":[{"lat":51.72,"lon":10.25},{"lat":51.73,"lon":10.25},{"lat":51.73,"lon":10.26}]},
              {"type":"way","id":3,"tags":{"waterway":"river"},"geometry":[{"lat":51.72,"lon":10.25},{"lat":51.73,"lon":10.25}]}]}"""
        )
        assertEquals(1, d.roads.size); assertEquals(2, d.roads[0].kind); assertEquals(70, d.roads[0].forward)
        assertEquals("Hauptstraße B 243", d.roads[0].name)
        assertEquals(listOf(Shape.Kind.WATER, Shape.Kind.RIVER), d.shapes.map { it.kind })
    }

    /** Uydurma bir şehir: harita her tasarımın arkasında, sesli komut bilgisi üstte. */
    @Test fun haritaCizilir() {
        val lat = 51.729; val lon = 10.251
        val t = RoadTile.of(lat, lon)
        fun way(id: Long, kind: Int, vararg p: Pair<Double, Double>) =
            Road(id, 50, 50, false, DoubleArray(p.size) { lat + p[it].second / 111_320 }, DoubleArray(p.size) { lon + p[it].first / 68_900 }, kind, "Bahnhofstraße")
        val roads = ArrayList<Road>()
        for (i in -8..8) { roads += way(i + 100L, 0, i * 90.0 to -900.0, i * 90.0 + 60 to 900.0); roads += way(i + 200L, if (i % 4 == 0) 1 else 0, -900.0 to i * 110.0, 900.0 to i * 110.0 + 80) }
        roads += way(1, 2, 0.0 to -900.0, 0.0 to 120.0, 150.0 to 400.0, 150.0 to 900.0); roads += way(2, 3, -900.0 to 300.0, 900.0 to 420.0)
        fun shape(k: Shape.Kind, vararg p: Pair<Double, Double>) = Shape(k, DoubleArray(p.size) { lat + p[it].second / 111_320 }, DoubleArray(p.size) { lon + p[it].first / 68_900 })
        val data = TileData(roads, listOf(shape(Shape.Kind.GREEN, 30.0 to 30.0, 200.0 to 30.0, 200.0 to 200.0, 30.0 to 180.0), shape(Shape.Kind.RIVER, -300.0 to -900.0, -120.0 to 0.0, -300.0 to 900.0)))
        for (d in Design.entries.filter { it.map != Design.Map.NEVER }) for ((w, h) in listOf(1140 to 630, 1400 to 620)) {
            val map = RoadMapLayer(app, d, { mapOf(t to data) }, { "Bahnhofstraße" })
            val dash = DashView(app, d, live = false).apply {
                model = MainActivity.SAMPLE.copy(speed = 48, limit = 50, voice = if (w == 1400) "Seni dinliyorum…" else "", listening = w == 1400); this.map = true
            }
            for (v in listOf<View>(map, dash)) { v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); v.layout(0, 0, w, h) }
            map.onLocation(Location("gps").apply { latitude = lat; longitude = lon; speed = 13.3f; bearing = 20f })
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(b); map.draw(c); dash.draw(c)
            val dir = File("build/ekranlar/harita").apply { mkdirs() }
            File(dir, "${d.key}-$w.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            // Zemin tek renk kalmamalı
            val seen = HashSet<Int>(); for (y in 0 until h step 7) for (x in 0 until w step 7) seen += b.getPixel(x, y)
            assertTrue("$d", seen.size > 20)
        }
    }

    @Test fun dugmelereDokunma() {
        for (d in Design.entries) for ((w, h) in listOf(1140 to 630, 1400 to 620, 800 to 600)) {
            val r = DashRenderer()
            render(d, MainActivity.SAMPLE, w, h, r = r)
            val found = HashMap<Tap, Int>()
            for (y in 0 until h step 4) for (x in 0 until w step 4) r.hit(x.toFloat(), y.toFloat())?.let { found.merge(it, 1, Int::plus) }
            assertEquals("$d $w", Tap.entries.toSet(), found.keys)
            // En küçük hedef bile yaklaşık 60 x 60 piksel
            found.forEach { (t, n) -> assertTrue("$d $w $t $n", n * 16 > 1_500) }
            assertNull(r.hit(1f, 1f))
        }
    }

    @Test fun arabaSablonu() {
        val car = car()
        val screen = DashScreen(car)
        val c = ScreenController(screen)
        c.moveToState(Lifecycle.State.RESUMED)
        val t = screen.onGetTemplate() as NavigationTemplate
        assertEquals(4, t.actionStrip!!.actions.size)
        assertEquals(2, t.mapActionStrip!!.actions.size)
        c.moveToState(Lifecycle.State.DESTROYED)
    }

    @Test fun izinYoksaIzinDugmesi() {
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        val t = DashScreen(car()).onGetTemplate() as NavigationTemplate
        assertEquals("İzin ver", t.actionStrip!!.actions.single().title.toString())
    }

    @Test fun arabaAyarlari() {
        val car = car()
        val s = Settings(car)
        s.design = Design.BIG
        val main = CarSettingsScreen(car).onGetTemplate() as ListTemplate
        val rows = main.singleList!!.items.map { it as Row }
        assertEquals("Tasarım", rows[0].title.toString())
        assertEquals("Sade büyük rakam", rows[0].texts[0].toString())
        val designs = CarDesignScreen(car).onGetTemplate() as ListTemplate
        val d = designs.singleList!!.items.map { it as Row }
        assertEquals(6, d.size)
        assertEquals("Diğer tasarımlar", d[5].title.toString())
        val rest = (CarDesignScreen(car, 5).onGetTemplate() as ListTemplate).singleList!!.items.map { (it as Row).title.toString() }
        assertEquals(listOf("Tam harita", "Kartlar", "Retro dijital"), rest)
        assertEquals(6, rows.size)
        assertEquals("Seçili", d[3].texts[0].toString())
    }

    @Test fun telefonEkrani() {
        Settings(app).trips = listOf(Trip(1_798_600_000_000, 1_798_601_860_000, 24_300.0, 102))
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val root = a.findViewById<View>(android.R.id.content)
        val page = (root as android.view.ViewGroup).getChildAt(0) as android.widget.ScrollView
        val inner = page.getChildAt(0)
        inner.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        inner.layout(0, 0, 1000, inner.measuredHeight)
        val b = Bitmap.createBitmap(1000, inner.measuredHeight, Bitmap.Config.ARGB_8888)
        inner.draw(Canvas(b).apply { drawColor(0xFF0D0A12.toInt()) })
        save(b, "telefon")
        // Üçüncü tasarıma dokun
        val cards = ArrayList<View>()
        fun walk(v: View) { if (v is android.widget.LinearLayout && v.isClickable) cards += v; if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(inner)
        assertEquals(Design.entries.size, cards.size)
        cards[2].performClick()
        assertEquals(Design.DIALS, Settings(a).design)
    }

    @Test fun gpsHizi() {
        val s = Settings(app)
        var n = 0
        val t = DriveTracker(app, CoroutineScope(Dispatchers.Main), s) { n++ }
        assertTrue(!t.hasFix)
        t.onLocation(Location("gps").apply { latitude = 51.72; longitude = 10.25; speed = 23.9f })
        assertEquals(86, t.speed); assertTrue(t.hasFix); assertEquals(1, n)
        t.onLocation(Location("gps").apply { latitude = 51.72; longitude = 10.25; speed = 0.5f })
        assertEquals(0, t.speed)
        t.stop()
        assertNotNull(s.trip)
    }
}
