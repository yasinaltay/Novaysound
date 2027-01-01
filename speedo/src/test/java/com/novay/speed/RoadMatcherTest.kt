package com.novay.speed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoadMatcherTest {
    private fun road(id: Long, f: Int?, b: Int? = f, oneway: Boolean = false, vararg p: Pair<Double, Double>) =
        Road(id, f, b, oneway, DoubleArray(p.size) { p[it].first }, DoubleArray(p.size) { p[it].second })

    private val north = road(1, 100, 70, false, 51.70 to 10.25, 51.71 to 10.25)
    private val crossing = road(2, 30, 30, false, 51.705 to 10.24, 51.705 to 10.26)
    private val roads = listOf(north, crossing)

    @Test fun kavsaktaGidilenYol() {
        assertEquals(1L, RoadMatcher.match(roads, 51.70501, 10.25003, 2f)?.roadId)
        assertEquals(2L, RoadMatcher.match(roads, 51.70501, 10.25003, 91f)?.roadId)
    }
    @Test fun yoneGoreSinir() {
        assertEquals(100, RoadMatcher.match(roads, 51.702, 10.25, 358f)?.limit)
        assertEquals(70, RoadMatcher.match(roads, 51.702, 10.25, 180f)?.limit)
        assertNull("dururken yön bilinmez", RoadMatcher.match(roads, 51.702, 10.25, null)?.limit)
    }
    @Test fun okYolunUstunde() {
        val m = RoadMatcher.match(roads, 51.702, 10.2501, 0f)!!
        assertEquals(51.702, m.lat, 1e-6); assertEquals(10.25, m.lon, 1e-6)
    }
    @Test fun uzakYolSayilmaz() = assertNull(RoadMatcher.match(roads, 51.702, 10.251, 0f))
    @Test fun otoyoldaKarsiSerit() {
        // İki şerit ~15 m arayla; GPS karşı şeride 6 m, kendi şeridine 9 m yakın
        val up = road(3, SpeedLimits.NONE, SpeedLimits.NONE, true, 51.70 to 10.2500, 51.71 to 10.2500)
        val down = road(4, 80, 80, true, 51.71 to 10.24978, 51.70 to 10.24978)
        val lon = 10.24978 + 6 / 69_000.0
        assertEquals(3L, RoadMatcher.match(listOf(up, down), 51.705, lon, 0f)?.roadId)
        assertEquals(4L, RoadMatcher.match(listOf(up, down), 51.705, lon, 180f)?.roadId)
    }
    @Test fun yolaDevam() {
        val a = road(5, 50, 50, false, 51.70 to 10.25, 51.71 to 10.25)
        val b = road(6, 30, 30, false, 51.70 to 10.25010, 51.71 to 10.25010)
        val lon = 10.25006
        assertEquals(6L, RoadMatcher.match(listOf(a, b), 51.705, lon, 0f)?.roadId)
        assertEquals(5L, RoadMatcher.match(listOf(a, b), 51.705, lon, 0f, previousId = 5)?.roadId)
    }
    @Test fun siradakiSinir() {
        val a = road(1, 50, 50, false, 51.700 to 10.25, 51.702 to 10.25)
        val b = road(2, 50, 50, false, 51.703 to 10.25, 51.702 to 10.25)   // ters çizilmiş
        val c = road(3, 100, 70, false, 51.703 to 10.25, 51.710 to 10.25)
        val side = road(4, 30, 30, false, 51.702 to 10.25, 51.702 to 10.26)
        val l = listOf(a, b, c, side)
        val n = RoadMatcher.ahead(l, 1, 51.701, 10.25, 0f, 50, 400.0)!!
        assertEquals(100, n.first); assertEquals(222.6, n.second, 2.0)
        assertNull("uzakta", RoadMatcher.ahead(l, 1, 51.701, 10.25, 0f, 50, 200.0))
        assertNull("ters yönde yol bitiyor", RoadMatcher.ahead(l, 1, 51.701, 10.25, 180f, 50, 400.0))
        assertEquals(50, RoadMatcher.ahead(l, 3, 51.704, 10.25, 180f, 70, 400.0)!!.first)
    }
    @Test fun levhalar() {
        val d = RoadTileStore.parse("""{"elements":[
            {"type":"node","id":1,"lat":51.70000,"lon":10.25000,"tags":{"highway":"traffic_signals"}},{"type":"node","id":2,"lat":51.70010,"lon":10.25010,"tags":{"highway":"traffic_signals"}},
            {"type":"node","id":3,"lat":51.71,"lon":10.25,"tags":{"highway":"stop"}},{"type":"node","id":4,"lat":51.72,"lon":10.25,"tags":{"railway":"level_crossing"}},
            {"type":"way","id":5,"geometry":[{"lat":1.0,"lon":2.0},{"lat":3.0,"lon":4.0}],"tags":{"highway":"primary"}}]}""")
        assertEquals(listOf(RoadSign.Kind.LIGHT, RoadSign.Kind.STOP, RoadSign.Kind.RAIL), d.signs.map { it.kind })
        val t = RoadTileStore.encode(d)
        assertEquals(1, RoadTileStore.decode(t).size); assertTrue(RoadTileStore.decodeShapes(t).isEmpty())
        assertEquals(51.70005, RoadTileStore.decodeSigns(t)[0].lat, 1e-9); assertEquals(3, RoadTileStore.decodeSigns(t).size)
        assertEquals(3, org.json.JSONObject(RoadSign.geoJson(d.signs)).getJSONArray("features").length())
    }
    @Test fun molaZamani() {
        val b = BreakTimer(); var t = 1_000L; val told = ArrayList<Int>()
        fun drive(min: Int, speed: Int) { for (i in 0 until min * 60) { t += 1_000; b.tick(speed, t)?.let { told += it } } }
        drive(119, 80); assertTrue(told.isEmpty()); drive(2, 80); assertEquals(listOf(120), told); drive(30, 80); assertEquals(listOf(120, 150), told)
        drive(20, 0); told.clear(); drive(100, 80); assertTrue("mola verildi", told.isEmpty())
    }
    @Test fun havaOkunur() {
        val w = Weather.parse("""{"current":{"temperature_2m":2.6,"precipitation":0.0,"weather_code":3},"hourly":{"precipitation":[0.0,0.8,0.1]}}""")
        assertEquals(3, w.temp); assertTrue(w.icy); assertTrue(w.rainSoon); assertEquals(Weather.Sky.CLOUD, w.sky)
        assertTrue(Weather.url(51.7293, 10.2527).contains("latitude=51.7&longitude=10.3"))
    }
    @Test fun soylenenAdres() {
        assertEquals("Göttingen Bahnhof", Spoken.address("Göttingen Bahnhof'a git")); assertEquals("Seesen", Spoken.address("navigiere nach Seesen."))
        assertEquals("Hauptstraße 3 Osterode", Spoken.address("Hauptstraße 3 Osterode")); assertEquals("Zuckerfabrik", Spoken.address("Zuckerfabrik"))
    }
    @Test fun karodaTamKonumYok() {
        val t = RoadTile.of(51.72934, 10.25271)
        assertEquals(t, RoadTile.of(51.7211, 10.2409))
        assertTrue(t.south <= 51.72934 && t.north > 51.72934 && t.west <= 10.25271 && t.east > 10.25271)
        assertEquals(RoadTile(-1, -1), RoadTile.of(-0.001, -0.001))
        val q = RoadTileStore.query(t)
        assertTrue(q, q.contains("(51.7200,10.2300,51.7400,10.2600)"))
        assertFalse(q.contains("51.729"))
    }
    @Test fun kayitGidisDonus() {
        val r = RoadTileStore.decode(RoadTileStore.encode(listOf(north, road(9, null, SpeedLimits.NONE, true, 1.0 to 2.0, 3.0 to 4.0))))
        assertEquals(2, r.size)
        assertEquals(70, r[0].backward); assertNull(r[1].forward)
        assertEquals(SpeedLimits.NONE, r[1].backward); assertTrue(r[1].oneway); assertEquals(4.0, r[1].lons[1], 0.0)
        assertTrue(RoadTileStore.decode("").isEmpty())
    }

    @Test fun adKalinlikVeAlanlarSaklanir() {
        val d = TileData(
            listOf(Road(3, 50, 50, false, doubleArrayOf(1.0, 2.0), doubleArrayOf(3.0, 4.0), 2, "Bahnhofstraße 1a")),
            listOf(Shape(Shape.Kind.GREEN, doubleArrayOf(1.0, 2.0, 1.5), doubleArrayOf(3.0, 4.0, 5.0)))
        )
        val t = RoadTileStore.encode(d)
        val r = RoadTileStore.decode(t).single()
        assertEquals("Bahnhofstraße 1a", r.name); assertEquals(2, r.kind)
        val g = RoadTileStore.decodeShapes(t).single()
        assertEquals(Shape.Kind.GREEN, g.kind); assertEquals(5.0, g.lons[2], 0.0)
        // Eski kayıt biçimi de okunur
        assertEquals("", RoadTileStore.decode("5;50;50;0;1.0,2.0 3.0,4.0").single().name)
    }
}
