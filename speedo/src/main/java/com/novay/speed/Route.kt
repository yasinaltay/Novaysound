package com.novay.speed

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Dönüş türü: ekrandaki ok ve söylenecek söz. */
enum class Turn(val say: String) {
    STRAIGHT("düz devam et"), LEFT("sola dön"), RIGHT("sağa dön"), SLIGHT_LEFT("hafif sola dön"), SLIGHT_RIGHT("hafif sağa dön"),
    SHARP_LEFT("keskin sola dön"), SHARP_RIGHT("keskin sağa dön"), UTURN("geri dön"), KEEP_LEFT("solda kal"), KEEP_RIGHT("sağda kal"),
    EXIT_LEFT("soldan çık"), EXIT_RIGHT("sağdan çık"), MERGE("yola katıl"), ROUNDABOUT("döner kavşağa gir"), FERRY("feribota bin"), ARRIVE("hedefe varacaksın");

    companion object {
        /** Valhalla'nın dönüş numarası. null: sürücüye söylenecek bir şey yok (yol adı değişti, kavşaktan çıkış gibi). */
        fun of(type: Int): Turn? = when (type) {
            4, 5, 6 -> ARRIVE
            9 -> SLIGHT_RIGHT; 10 -> RIGHT; 11 -> SHARP_RIGHT; 12, 13 -> UTURN; 14 -> SHARP_LEFT; 15 -> LEFT; 16 -> SLIGHT_LEFT
            17, 22 -> STRAIGHT
            18, 20 -> EXIT_RIGHT; 19, 21 -> EXIT_LEFT; 23 -> KEEP_RIGHT; 24 -> KEEP_LEFT
            25, 37, 38 -> MERGE; 26 -> ROUNDABOUT; 28 -> FERRY
            else -> null
        }
    }
}

/** Bir dönüş: rotanın başından [at] metre sonra. [exit]: döner kavşakta kaçıncı çıkış. */
class Step(val turn: Turn, val at: Double, val street: String, val exit: Int = 0) {
    val words get() = if (turn == Turn.ROUNDABOUT && exit > 0) "döner kavşakta $exit. çıkıştan çık" else turn.say
}

/** Hesaplanmış rota. [times]: rotanın belli noktalarına (metre) varış süresi (saniye). */
class Route(val lats: DoubleArray, val lons: DoubleArray, val steps: List<Step>, private val times: List<Pair<Double, Double>>) {
    /** Her noktanın rotanın başına uzaklığı, metre. */
    val along = DoubleArray(lats.size).also { a -> for (i in 1 until a.size) a[i] = a[i - 1] + meters(lats[i - 1], lons[i - 1], lats[i], lons[i]) }
    val length get() = along.last()

    /** [at] metredeyken kalan süre. */
    fun secondsLeft(at: Double): Double {
        val total = times.last().second
        val i = times.indexOfLast { it.first <= at }.coerceAtLeast(0)
        if (i >= times.size - 1) return 0.0
        val (m0, s0) = times[i]; val (m1, s1) = times[i + 1]
        return total - s0 - (s1 - s0) * if (m1 > m0) ((at - m0) / (m1 - m0)).coerceIn(0.0, 1.0) else 0.0
    }

    /** Haritaya çizilecek çizgi. */
    fun geoJson(): String {
        val s = StringBuilder("""{"type":"FeatureCollection","features":[{"type":"Feature","properties":{},"geometry":{"type":"LineString","coordinates":[""")
        for (i in lats.indices) { if (i > 0) s.append(','); s.append('[').append(lons[i]).append(',').append(lats[i]).append(']') }
        return s.append("]}}]}").toString()
    }

    companion object {
        const val EMPTY = """{"type":"FeatureCollection","features":[]}"""
        fun meters(aLat: Double, aLon: Double, bLat: Double, bLon: Double) =
            hypot((bLon - aLon) * cos(Math.toRadians((aLat + bLat) / 2)), bLat - aLat) * 111_320.0

        /** 6 basamaklı sıkıştırılmış çizgi. */
        fun decode(s: String): Pair<DoubleArray, DoubleArray> {
            val lats = ArrayList<Double>(); val lons = ArrayList<Double>()
            var i = 0; var lat = 0L; var lon = 0L
            fun next(): Long {
                var shift = 0; var r = 0L
                while (true) { val b = s[i++].code - 63; r = r or ((b and 31).toLong() shl shift); shift += 5; if (b < 32) break }
                return if (r and 1L != 0L) (r shr 1).inv() else r shr 1
            }
            while (i < s.length) { lat += next(); lon += next(); lats += lat / 1e6; lons += lon / 1e6 }
            return lats.toDoubleArray() to lons.toDoubleArray()
        }

        private fun words(a: JSONArray?) = if (a == null) emptyList() else (0 until a.length()).map { i -> a.optJSONObject(i)?.optString("text") ?: a.optString(i) }.filter { it.isNotBlank() }

        /** Valhalla yanıtı. [name]: hedefin adı. */
        fun parse(json: String, name: String): Route {
            val leg = JSONObject(json).getJSONObject("trip").getJSONArray("legs").getJSONObject(0)
            val (lats, lons) = decode(leg.getString("shape"))
            if (lats.size < 2) throw IOException("Rota boş")
            val bare = Route(lats, lons, emptyList(), listOf(0.0 to 0.0))
            val list = leg.getJSONArray("maneuvers").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
            fun at(m: JSONObject) = bare.along[m.optInt("begin_shape_index").coerceIn(0, lats.size - 1)]
            fun street(m: JSONObject): String {
                val sign = m.optJSONObject("sign")
                return (words(sign?.optJSONArray("exit_toward_elements")).take(2).takeIf { it.isNotEmpty() }
                    ?: words(m.optJSONArray("street_names")).take(2)).joinToString(" / ")
            }
            val steps = ArrayList<Step>(); val times = ArrayList<Pair<Double, Double>>(); var sec = 0.0
            list.forEachIndexed { i, m ->
                times += at(m) to sec; sec += m.optDouble("time", 0.0)
                val t = Turn.of(m.optInt("type")) ?: return@forEachIndexed
                // Döner kavşakta sürücüyü ilgilendiren, çıkılacak yolun adıdır
                val out = list.getOrNull(i + 1)?.takeIf { t == Turn.ROUNDABOUT && it.optInt("type") == 27 }
                steps += Step(t, at(m), if (t == Turn.ARRIVE) name else street(out ?: m), m.optInt("roundabout_exit_count"))
            }
            times += bare.length to sec
            return Route(lats, lons, steps, times)
        }
    }
}

/** Arabanın rotadaki yeri. */
class RouteFollower(val route: Route) {
    var at = 0.0
        private set
    /** Rotaya uzaklık, metre. */
    var off = 0.0
        private set
    var lat = route.lats[0]
        private set
    var lon = route.lons[0]
        private set
    private var seen = false

    fun update(la: Double, lo: Double) {
        val r = route; val kx = 111_320.0 * cos(Math.toRadians(la))
        var best = Double.MAX_VALUE; var bestAt = at; var bLat = la; var bLon = lo; var d0 = 0.0
        for (i in 0 until r.lats.size - 1) {
            // Aynı yoldan iki kez geçen rotada ileri atlamasın: yalnız yakın çevreye bakılır
            if (seen && (r.along[i + 1] < at - 150 || r.along[i] > at + 1_500)) continue
            val ax = (r.lons[i] - lo) * kx; val ay = (r.lats[i] - la) * 111_320.0
            val dx = (r.lons[i + 1] - r.lons[i]) * kx; val dy = (r.lats[i + 1] - r.lats[i]) * 111_320.0
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
            val d = hypot(ax + t * dx, ay + t * dy); val here = r.along[i] + t * (r.along[i + 1] - r.along[i])
            val score = d + if (seen) kotlin.math.abs(here - at) * 0.01 else here * 0.0001
            if (score < best) { best = score; d0 = d; bestAt = here; bLat = r.lats[i] + t * (r.lats[i + 1] - r.lats[i]); bLon = r.lons[i] + t * (r.lons[i + 1] - r.lons[i]) }
        }
        if (best == Double.MAX_VALUE) { off = 1e6; return }
        off = d0; at = bestAt; lat = bLat; lon = bLon; seen = true
    }

    val left get() = (route.length - at).coerceAtLeast(0.0)
    /** Sıradaki dönüş ve ondan sonraki. */
    fun next(): Pair<Step?, Step?> { val i = route.steps.indexOfFirst { it.at > at + 4 }; return route.steps.getOrNull(i) to if (i < 0) null else route.steps.getOrNull(i + 1) }
}

/** Adres aramasında bulunan yer. */
data class Hit(val name: String, val detail: String, val lat: Double, val lon: Double, val kind: Kind = Kind.PLACE) {
    enum class Kind(val label: String, val icon: Int) {
        CITY("Şehir merkezi", R.drawable.ic_s_city), VILLAGE("Köy", R.drawable.ic_s_city), DISTRICT("Semt", R.drawable.ic_s_city),
        STREET("Sokak", R.drawable.ic_s_street), HOUSE("Adres", R.drawable.ic_s_place), JUNCTION("Otoban çıkışı", R.drawable.ic_s_street),
        STATION("Tren istasyonu", R.drawable.ic_s_train), BUS("Otobüs durağı", R.drawable.ic_s_train), AIRPORT("Havaalanı", R.drawable.ic_s_plane),
        SHOP("Mağaza", R.drawable.ic_s_shop), FOOD("Yeme içme", R.drawable.ic_s_shop), FUEL("Benzinlik", R.drawable.ic_s_place), PARKING("Otopark", R.drawable.ic_s_place), PHARMACY("Eczane", R.drawable.ic_s_shop), CHARGE("Şarj istasyonu", R.drawable.ic_s_place), HOTEL("Otel", R.drawable.ic_s_place),
        PLACE("", R.drawable.ic_s_place);

        companion object {
            /** OpenStreetMap etiketi. */
            fun of(key: String, value: String): Kind = when (key) {
                "place" -> when (value) { "city", "town", "municipality" -> CITY; "village", "hamlet", "isolated_dwelling" -> VILLAGE; "suburb", "quarter", "neighbourhood", "borough", "city_district" -> DISTRICT; "house" -> HOUSE; else -> PLACE }
                "highway" -> when (value) { "motorway_junction" -> JUNCTION; "bus_stop" -> BUS; "services", "rest_area" -> PLACE; else -> STREET }
                "railway" -> if (value == "station" || value == "halt") STATION else PLACE
                "aeroway" -> if (value == "aerodrome") AIRPORT else PLACE
                "building" -> HOUSE
                "shop" -> SHOP
                "tourism" -> if (value in setOf("hotel", "guest_house", "hostel", "motel", "apartment")) HOTEL else PLACE
                "amenity" -> when (value) { "restaurant", "fast_food", "cafe", "bar", "pub", "ice_cream", "food_court" -> FOOD; "fuel" -> FUEL; "parking" -> PARKING; "pharmacy" -> PHARMACY; "charging_station" -> CHARGE; "bus_station" -> BUS; else -> PLACE }
                else -> PLACE
            }
        }
    }

    /** Listede adın altında yazan: tür ve adres. */
    val about get() = listOf(kind.label.takeIf { it != name }.orEmpty(), detail).filter { it.isNotBlank() }.joinToString(" · ")
    fun same(o: Hit) = Route.meters(lat, lon, o.lat, o.lon) < 30

    private fun clean(s: String) = s.replace(Regex("\\s+"), " ").trim()
    fun save() = listOf(clean(name), clean(detail), lat, lon, kind.name).joinToString("\t")

    companion object {
        fun load(line: String): Hit? {
            val p = line.split('\t'); if (p.size != 5) return null
            return Hit(p[0], p[1], p[2].toDoubleOrNull() ?: return null, p[3].toDoubleOrNull() ?: return null, Kind.entries.firstOrNull { it.name == p[4] } ?: Kind.PLACE)
        }
    }
}

/** Anahtarsız, ücretsiz ortak sunucular. Arka plan iş parçacığında çağrılmalı; yalnız kullanıcı istediğinde sorulur. */
object RouteService {
    class Refused(message: String) : IOException(message)

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Konum yaklaşık 1 km'ye yuvarlanır: yalnız yakındaki sonuçları öne almak için. */
    fun searchUrl(q: String, lat: Double?, lon: Double?) = "https://photon.komoot.io/api?limit=6&lang=de&q=" + enc(q.trim()) +
        if (lat != null && lon != null) String.format(Locale.ROOT, "&lat=%.2f&lon=%.2f", lat, lon) else ""

    fun routeUrl(lat: Double, lon: Double, heading: Float?, to: Hit): String {
        val from = JSONObject().put("lat", lat).put("lon", lon)
        if (heading != null) from.put("heading", heading.roundToInt() % 360).put("heading_tolerance", 60)
        val q = JSONObject().put("locations", JSONArray().put(from).put(JSONObject().put("lat", to.lat).put("lon", to.lon)))
            .put("costing", "auto").put("units", "kilometers")
        return "https://valhalla1.openstreetmap.de/route?json=" + enc(q.toString())
    }

    /** Yakındaki yerler, en yakını başta. Konum yaklaşık 100 metreye yuvarlanır. */
    fun nearbyUrl(n: Nearby, lat: Double, lon: Double) = String.format(Locale.ROOT, "https://photon.komoot.io/reverse?lat=%.3f&lon=%.3f&radius=15&limit=15&lang=de", lat, lon) + n.tags.joinToString("") { "&osm_tag=" + enc(it) }

    fun nearby(n: Nearby, lat: Double, lon: Double): List<Hit> {
        val out = ArrayList<Hit>()
        // Adı olmayan otopark da işe yarar: türü ad olur, sokağı altında yazar
        for (h in parseHits(get(nearbyUrl(n, lat, lon)), n.title)) if (out.none { it.same(h) }) out += h
        return out.sortedBy { Route.meters(lat, lon, it.lat, it.lon) }
    }

    fun parseHits(json: String, unnamed: String = ""): List<Hit> {
        val a = JSONObject(json).getJSONArray("features")
        return (0 until a.length()).mapNotNull { i ->
            val f = a.getJSONObject(i); val p = f.getJSONObject("properties"); val c = f.getJSONObject("geometry").getJSONArray("coordinates")
            val road = listOf(p.optString("street"), p.optString("housenumber")).filter { it.isNotBlank() }.joinToString(" ")
            val place = listOf(p.optString("postcode"), p.optString("city").ifBlank { p.optString("county") }).filter { it.isNotBlank() }.joinToString(" ")
            val name = p.optString("name").ifBlank { unnamed }.ifBlank { road }.ifBlank { place }
            if (name.isBlank()) null else Hit(name, listOf(road, place, p.optString("state").takeIf { p.optString("city").isBlank() }.orEmpty(), p.optString("country").takeIf { p.optString("countrycode") != "DE" }.orEmpty()).filter { it.isNotBlank() && it != name }.joinToString(", "), c.getDouble(1), c.getDouble(0), if (p.optString("housenumber").isNotBlank() && p.optString("name").isBlank()) Hit.Kind.HOUSE else Hit.Kind.of(p.optString("osm_key"), p.optString("osm_value")))
        }.let { l -> if (unnamed.isEmpty()) l.distinctBy { it.name to it.about } else l }
    }

    fun search(q: String, lat: Double?, lon: Double?) = parseHits(get(searchUrl(q, lat, lon)))
    fun route(lat: Double, lon: Double, heading: Float?, to: Hit) = Route.parse(get(routeUrl(lat, lon, heading, to)), to.name)

    internal fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 20_000
            c.setRequestProperty("User-Agent", "NovayHiz/${BuildConfig.VERSION_NAME} (Android; com.novay.speed)")
            return when (c.responseCode) {
                200 -> c.inputStream.bufferedReader().use { it.readText() }
                400 -> throw Refused("Bu adrese araba yolu bulunamadı")
                else -> throw IOException("HTTP ${c.responseCode}")
            }
        } finally { c.disconnect() }
    }
}
