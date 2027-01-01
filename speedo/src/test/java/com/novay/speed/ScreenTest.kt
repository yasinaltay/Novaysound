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
        // Açık renkli kapakta da yazılar okunmalı; kapak değişince katman yenilenmeli
        val light = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFF4E9B0.toInt()) }
        val same = DashRenderer()
        val before = render(Design.COVER, MainActivity.SAMPLE, 1140, 630, r = same).getPixel(200, 250)
        val b = render(Design.COVER, MainActivity.SAMPLE.copy(cover = light), 1140, 630, r = same)
        save(b, "kapak-5-acik")
        assertTrue(before != b.getPixel(200, 250))
        save(render(Design.DAY, DashModel(needsPermission = true), 1140, 630), "izin")
        assertEquals(Design.entries.size * 4 + 2, out.listFiles { f -> f.isFile }!!.size)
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
                model = MainActivity.SAMPLE.copy(speed = 48, limit = 50, heading = 20f, voice = if (w == 1400) "Seni dinliyorum…" else "", listening = w == 1400); this.map = true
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

    @Test fun adresler() {
        val s = Settings(app)
        s.places = listOf(Place.of("Ev", " Am Scheebrink 1,\nOsterode ")!!, Place.of("", "Göttingen Bahnhof")!!)
        assertEquals(listOf(Place("Ev", "Am Scheebrink 1, Osterode"), Place("Göttingen Bahnhof", "Göttingen Bahnhof")), s.places)
        assertNull(Place.of("Boş", "  "))
        assertEquals("geo:0,0?q=K%C3%B6ln%20%26%20Dom", Directions.geo("Köln & Dom").toString())
        assertTrue(Directions.openOnPhone(app.also { shadowOf(it).checkActivities(false) }.let { object : android.content.ContextWrapper(it) { override fun startActivity(i: android.content.Intent) = super.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }, "Köln"))
        assertEquals("google.navigation:q=K%C3%B6ln", shadowOf(app).nextStartedActivity.data.toString())

        assertEquals(Geo.Query("Köln Dom"), Geo.parse("geo:0,0?q=K%C3%B6ln+Dom")); assertEquals(Geo.Point(Hit("Ev", "", 51.7, 10.2)), Geo.parse("geo:0,0?q=51.7,10.2(Ev)"))
        assertEquals(Geo.Point(Hit("Seçilen yer", "", 51.7, 10.2)), Geo.parse("geo:51.7,10.2")); assertNull(Geo.parse("https://x")); assertNull(Geo.parse("geo:0,0"))
        val car = car()
        val rows = (CarPlacesScreen(car).onGetTemplate() as ListTemplate).singleList!!.items.map { it as Row }
        assertEquals(listOf("Yakınımda ara", "Ev", "Göttingen Bahnhof"), rows.map { it.title.toString() })
        Directions.openInCar(car, "Köln")
        val sent = car.startCarAppIntents.single()
        assertEquals("androidx.car.app.action.NAVIGATE", sent.action); assertEquals("geo:0,0?q=K%C3%B6ln", sent.data.toString())
        CarAddressScreen(car).onGetTemplate(); CarNearbyScreen(car).onGetTemplate()
    }

    @Test fun haritaStiliGecerli() {
        for (light in listOf(true, false)) {
            val j = org.json.JSONObject(MapStyle.json(light, 1.4f))
            assertEquals(8, j.getInt("version")); assertTrue(j.getJSONArray("layers").length() > 12)
            assertEquals("https://tiles.openfreemap.org/planet", j.getJSONObject("sources").getJSONObject("omt").getString("url"))
        }
    }

    /** Yol tarifi şeridi her tasarımda: müzik düğmeleri şeridin altında kalmamalı. */
    @Test fun yolTarifiHerTasarimda() {
        val nav = NavState(turn = Turn.LEFT, distance = "250 m", street = "Klaus-Groth-Straße", then = Turn.ROUNDABOUT, time = "1 sa 42 dk", rest = "162 km · 22:17")
        val dir = File("build/ekranlar/yoltarifi").apply { mkdirs() }
        for (d in Design.entries) for ((w, h) in listOf(1140 to 630, 1600 to 720)) {
            val v = DashView(app, d, live = false).apply { model = MainActivity.SAMPLE.copy(nav = nav) }
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); v.layout(0, 0, w, h)
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
            File(dir, "${d.key}-$w.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val found = HashSet<Tap>(); val under = DashRenderer.strip(w.toFloat(), h.toFloat())
            for (y in 0 until h step 6) for (x in 0 until w step 6) v.hit(x.toFloat(), y.toFloat())?.let { found += it; if (it == Tap.PREV) assertTrue("$d", y > under * 0.8) }
            assertEquals("$d", Tap.entries.toSet() - Tap.SEARCH - Tap.CENTER, found)
        }
        for (t in Turn.entries) { val b = Bitmap.createBitmap(1140, 630, Bitmap.Config.ARGB_8888); DashRenderer().drawNav(Canvas(b), RectF(0f, 0f, 1140f, 630f), nav.copy(turn = t, exit = 2, then = t)); File(dir, "ok-${t.name}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    @Test fun aramaDugmesiVeHava() {
        val dir = File("build/ekranlar/arama").apply { mkdirs() }
        for (d in Design.entries) for ((w, h) in listOf(1140 to 630, 1600 to 720)) for (bright in listOf(false, true)) {
            val v = DashView(app, d, live = false).apply { map = d.map != Design.Map.NEVER; model = MainActivity.SAMPLE.copy(nextLimit = 70, bright = bright, day = bright, weather = Weather(3, Weather.Sky.entries[d.ordinal % 6])) }
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); v.layout(0, 0, w, h)
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(if (bright) 0xFFE9ECEF.toInt() else 0xFF16404C.toInt()); v.draw(c)
            File(dir, "${d.key}-$w-${if (bright) "gunduz" else "gece"}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val found = HashSet<Tap>(); for (y in 0 until h step 6) for (x in 0 until w step 6) v.hit(x.toFloat(), y.toFloat())?.let { found += it }
            assertEquals("$d", d.map != Design.Map.NEVER, Tap.SEARCH in found); assertTrue("$d", found.containsAll(listOf(Tap.PREV, Tap.PLAY, Tap.NEXT)))
        }
    }

    @Test fun ortalaDugmesi() {
        for (d in listOf(Design.SPATIAL, Design.NEON)) {
            val v = DashView(app, d, live = false).apply { map = true; free = true; model = MainActivity.SAMPLE.copy(weather = Weather(3, Weather.Sky.RAIN), nav = NavState(distance = "250 m", street = "A")) }
            v.measure(View.MeasureSpec.makeMeasureSpec(1140, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(630, View.MeasureSpec.EXACTLY)); v.layout(0, 0, 1140, 630)
            val b = Bitmap.createBitmap(1140, 630, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
            val found = HashSet<Tap>(); for (y in 0 until 630 step 6) for (x in 0 until 1140 step 6) v.hit(x.toFloat(), y.toFloat())?.let { found += it }
            assertTrue("$d", Tap.CENTER in found && Tap.SEARCH !in found && Tap.STOP in found)
        }
    }

    @Test fun trafik() {
        assertNull(Traffic.clean("kısa")); assertNull(Traffic.clean("abcdefghijklmnop&x=1")); assertEquals("AbCdEfGh12345678", Traffic.clean(" AbCdEfGh12345678 "))
        assertEquals(Traffic.Check.WRONG_KEY, Traffic.answer(403)); assertEquals(Traffic.Check.OK, Traffic.answer(200)); assertEquals(Traffic.Check.NO_ANSWER, Traffic.answer(500))
        assertTrue(!MapStyle.json(true).contains("tomtom"))
        val j = org.json.JSONObject(MapStyle.json(true, 1f, "AbCdEfGh12345678"))
        val ids = j.getJSONArray("layers").let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("id") } }
        assertTrue("trafik rotayı örtmemeli", ids.indexOf("flow") in 0 until ids.indexOf("route-edge")); assertTrue(ids.indexOf("route-arrows") > ids.indexOf("route")); assertTrue("incidents" in ids); assertEquals(ids.size, ids.toSet().size)
        assertTrue(j.getJSONObject("sources").getJSONObject("flow").getJSONArray("tiles").getString(0).endsWith("&key=AbCdEfGh12345678"))
    }

    @Test fun parkYeri() {
        val s = Settings(app); val p = Parked(51.7, 10.25, 1_700_000_000_000, "Am Scheebrink"); s.parked = p; assertEquals(p, s.parked)
        s.parked = null; assertNull(s.parked)
    }

    @Test fun yolTarifiIlerler() {
        val lat = DoubleArray(21) { 51.70 + minOf(it, 10) * 0.001 }; val lon = DoubleArray(21) { 10.25 + maxOf(0, it - 10) * 0.001 }
        val bare = Route(lat, lon, emptyList(), listOf(0.0 to 0.0))
        val r = Route(lat, lon, listOf(Step(Turn.RIGHT, bare.along[10], "Bahnhofstraße"), Step(Turn.ARRIVE, bare.length, "Ev")), listOf(0.0 to 0.0, bare.along[10] to 80.0, bare.length to 140.0))
        Navigator.start(app, Hit("Ev", "", lat[20], lon[20])); assertTrue(Navigator.state()!!.note.isNotEmpty())
        Navigator.use(r)
        fun fix(a: Double, o: Double) = Navigator.onFix(Location("gps").apply { latitude = a; longitude = o; speed = 12f })
        val on = fix(51.705, 10.25008)!!
        assertEquals("Ok rotanın üstüne oturur", 10.25, on.longitude, 1e-6)
        val s = Navigator.state()!!
        assertEquals(Turn.RIGHT, s.turn); assertEquals("550 m", s.distance); assertEquals("Bahnhofstraße", s.street); assertEquals("2 dk", s.time)
        assertNull("Rotadan uzakta", fix(51.705, 10.252))
        fix(51.709, 10.25); fix(51.71, 10.2505); assertEquals(Turn.ARRIVE, Navigator.state()!!.turn)
        fix(51.71, 10.2550); fix(51.71, 10.2599); assertEquals("Hedefe vardın", Navigator.state()!!.note)
        Navigator.stop(); assertNull(Navigator.state()); assertTrue(!Navigator.active)
    }

    @Test fun simge() {
        val b = Bitmap.createBitmap(432, 432, Bitmap.Config.ARGB_8888)
        for (id in listOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground)) app.getDrawable(id)!!.apply { setBounds(0, 0, 432, 432); draw(Canvas(b)) }
        File("build/ekranlar/telefon").mkdirs(); File("build/ekranlar/telefon/simge.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun hizRozetsizKapak() {
        val base = "content://com.novay.sound.artwork/art?u=https%3A%2F%2Fi.ytimg.com%2Fvi%2Fabc%2Fhq.jpg"
        val plain = android.net.Uri.parse(base)
        assertEquals(plain, MusicLink.plainCover(plain))
        assertEquals("https://i.ytimg.com/vi/abc/hq.jpg", MusicLink.plainCover(android.net.Uri.parse("$base&spd=86&lim=100")).run { assertNull(getQueryParameter("spd")); getQueryParameter("u") })
    }

    @Test fun dugmelereDokunma() {
        for (d in Design.entries) for ((w, h) in listOf(1140 to 630, 1400 to 620, 800 to 600)) {
            val r = DashRenderer()
            render(d, MainActivity.SAMPLE, w, h, r = r)
            val found = HashMap<Tap, Int>()
            for (y in 0 until h step 4) for (x in 0 until w step 4) r.hit(x.toFloat(), y.toFloat())?.let { found.merge(it, 1, Int::plus) }
            assertEquals("$d $w", setOf(Tap.PREV, Tap.PLAY, Tap.NEXT), found.keys)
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
        assertEquals(3, t.mapActionStrip!!.actions.size)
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
        assertEquals(6, rows.size)
        val groups = (CarDesignScreen(car).onGetTemplate() as ListTemplate).sectionedLists.also { l -> assertEquals(listOf("Haritalı", "Haritasız"), l.map { it.header.toString() }) }.flatMap { it.itemList.items }.map { it as Row }
        assertEquals(Design.Group.entries.map { it.title }, groups.map { it.title.toString() })
        assertEquals("Seçili: Sade büyük rakam", groups[0].texts[0].toString())
        val all = Design.Group.entries.flatMap { g ->
            val r = (CarDesignGroupScreen(car, g).onGetTemplate() as ListTemplate).singleList!!.items.map { it as Row }
            assertTrue("$g sürüşte sığmaz: ${r.size}", r.size <= 6)
            r
        }
        assertEquals(Design.entries.map { it.title }.toSet(), all.map { it.title.toString() }.toSet())
        assertEquals("Sade büyük rakam", all.single { it.texts[0].toString() == "Seçili" }.title.toString())
    }

    /** Her sekme gerçek telefon genişliğinde çizilir ve kaydedilir. */
    @Test @Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi") fun telefonEkranlari() {
        val gun = 86_400_000L; val now = System.currentTimeMillis()
        Settings(app).trips = listOf(1 to 24_300.0, 2 to 8_200.0, 4 to 61_500.0, 5 to 12_000.0, 12 to 30_000.0)
            .map { (d, m) -> Trip(now - d * gun, now - d * gun + (m / 13 * 1000).toLong(), m, 102 - d) }
        Settings(app).places = listOf(Place("Ev", "Am Scheebrink 1, Osterode am Harz"), Place("İş", "Bahnhofstraße 10, Göttingen"))
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val content = a.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0)
        fun walk(v: View, out: ArrayList<View> = ArrayList()): List<View> { out += v; if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), out); return out }
        val dir = File("build/ekranlar/telefon").apply { mkdirs() }
        for (t in MainActivity.Tab.entries) {
            a.open(t)
            Previews.settled().get(); shadowOf(android.os.Looper.getMainLooper()).idle()
            val scroll = walk(content).filterIsInstance<android.widget.ScrollView>().single()
            val w = 822
            scroll.getChildAt(0).measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
            val h = scroll.getChildAt(0).measuredHeight + 160
            content.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            content.layout(0, 0, w, h)
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            content.draw(Canvas(b))
            File(dir, "${t.ordinal}-${t.name}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        a.open(MainActivity.Tab.DESIGNS)
        fun cards() = walk(content).filter { it.tag is Design }
        val withMap = cards().map { it.tag as Design }
        assertTrue(withMap.all { it.map != Design.Map.NEVER })
        walk(content).filterIsInstance<android.widget.TextView>().first { it.text == "Haritasız" }.performClick()
        val cards = cards()
        assertTrue(cards.all { (it.tag as Design).map == Design.Map.NEVER }); assertEquals(Design.entries.size, cards.size + withMap.size)
        Settings(a).autoDay = true
        cards.first { it.tag == Design.DIALS }.performClick()
        assertEquals(Design.DIALS, Settings(a).design); assertTrue("Seçim Gündüz ayarına takılmamalı", !Settings(a).autoDay)
        Settings(a).autoDay = true
        assertTrue(!Settings(a).choose(Design.DAY)); assertTrue(Settings(a).autoDay)
        assertTrue(Settings(a).choose(Design.LUX)); Settings(a).choose(Design.DIALS)
        a.open(MainActivity.Tab.SETTINGS)
        walk(content).filterIsInstance<android.widget.TextView>().first { it.text == "+10" }.performClick()
        assertEquals(10, Settings(a).tolerance)
    }

    @Test @Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi") fun aramaEkrani() {
        val main = shadowOf(android.os.Looper.getMainLooper())
        val s = Settings(app); val ev = Place("Ev", "Hauptstraße 3, Osterode", 51.7270, 10.2530)
        s.places = listOf(ev, Place("İş", "Bahnhofstraße 10, Göttingen")); assertEquals(ev, s.places[0]); assertNull(s.places[1].hit)
        val m = app.getSystemService(android.location.LocationManager::class.java)
        shadowOf(m).setLastKnownLocation("gps", Location("gps").apply { latitude = 51.73; longitude = 10.25; time = 5 })
        val hits = RouteService.parseHits("""{"features":[
          {"geometry":{"coordinates":[9.4366,54.7833]},"properties":{"osm_key":"place","osm_value":"city","name":"Flensburg","state":"Schleswig-Holstein","country":"Deutschland","countrycode":"DE"}},
          {"geometry":{"coordinates":[9.4370,54.7741]},"properties":{"osm_key":"railway","osm_value":"station","name":"Flensburg","street":"Am Bundesbahnhof","housenumber":"5","postcode":"24937","city":"Flensburg","countrycode":"DE"}},
          {"geometry":{"coordinates":[9.40,54.70]},"properties":{"osm_key":"highway","osm_value":"motorway_junction","name":"Flensburg","postcode":"24976","city":"Oeversee","countrycode":"DE"}}]}""")
        assertEquals(listOf("Şehir merkezi · Schleswig-Holstein", "Tren istasyonu · Am Bundesbahnhof 5, 24937 Flensburg", "Otoban çıkışı · 24976 Oeversee"), hits.map { it.about })
        assertEquals(hits[1], Hit.load(hits[1].save()))
        val old = SearchActivity.find; var asked = 0
        SearchActivity.find = { _, _ -> asked++; hits }
        try {
            val c = Robolectric.buildActivity(SearchActivity::class.java).setup(); val a = c.get()
            val content = a.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0)
            fun walk(v: View, out: ArrayList<View> = ArrayList()): List<View> { out += v; if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), out); return out }
            fun shot(n: String) {
                content.measure(View.MeasureSpec.makeMeasureSpec(822, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1300, View.MeasureSpec.EXACTLY)); content.layout(0, 0, 822, 1300)
                val b = Bitmap.createBitmap(822, 1300, Bitmap.Config.ARGB_8888); content.draw(Canvas(b))
                File("build/ekranlar/telefon").mkdirs(); File("build/ekranlar/telefon/arama-$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            s.recents = hits.take(2); shot("1-bos")
            val field = walk(content).filterIsInstance<android.widget.EditText>().single()
            for (t in listOf("Fle", "Flen", "Flens", "Flensburg")) field.setText(t)
            for (i in 0 until 40) { main.idleFor(java.time.Duration.ofMillis(200)); if (walk(content).any { it.tag == "hit" }) break; Thread.sleep(50) }
            assertEquals("Yazarken sunucu yalnız bir kez sorulur", 1, asked); shot("2-sonuc")
            walk(content).filter { it.tag == "hit" }.also { assertEquals(3, it.size) }[1].performClick()
            assertEquals("Flensburg", Navigator.goal!!.name); assertEquals(Hit.Kind.STATION, s.recents[0].kind); assertEquals(2, s.recents.size); assertTrue(a.isFinishing)
        } finally { SearchActivity.find = old; Navigator.stop() }
    }

    @Test fun arabadaYolculuklar() {
        val car = car(); val s = Settings(car)
        assertTrue((CarTripsScreen(car).onGetTemplate() as ListTemplate).singleList!!.items.isEmpty())
        val now = System.currentTimeMillis()
        s.trip = String.format(java.util.Locale.ROOT, "24300;%d;%d;102", now - 1_860_000, now)
        s.trips = listOf(Trip(now - 90_000_000, now - 88_000_000, 12_000.0, 80))
        val rows = (CarTripsScreen(car).onGetTemplate() as ListTemplate).singleList!!.items.map { it as Row }
        assertEquals("24,3 km · 31 dk", rows[0].title.toString()); assertEquals("Bu yolculuk", rows[0].texts[0].toString())
        assertEquals(2, rows.size)
    }

    /** Evde GPS yokken harita telefonun bildiği yerde açılmalı, hız ondan hesaplanmamalı. */
    @Test fun gpsYokkenYer() {
        shadowOf(app).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
        val m = app.getSystemService(android.location.LocationManager::class.java)
        shadowOf(m).setLastKnownLocation("network", Location("network").apply { latitude = 51.73; longitude = 10.25; time = 5; speed = 20f })
        var place: Location? = null; var n = 0
        val t = DriveTracker(app, CoroutineScope(Dispatchers.Main), Settings(app), { place = it }) { n++ }
        t.start()
        assertEquals(51.73, place!!.latitude, 0.0); assertTrue(!place!!.hasSpeed()); assertEquals(0, n); assertTrue(!t.hasFix)
        t.onLocation(Location("gps").apply { latitude = 51.8; longitude = 10.2; speed = 10f })
        assertEquals(51.8, t.place!!.latitude, 0.0)
        t.stop()
        val s = Settings(app); s.map = true; s.design = Design.CHROME; assertNotNull(s.mapHint()); s.design = Design.SPATIAL; assertNull(s.mapHint())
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
