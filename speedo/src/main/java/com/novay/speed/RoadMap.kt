package com.novay.speed

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.atan2
import kotlin.math.hypot

/** Bir yol parçası: çizim yönündeki ve ters yöndeki hız sınırı (null = bilinmiyor). */
class Road(
    val id: Long,
    val forward: Int?,
    val backward: Int?,
    val oneway: Boolean,
    val lats: DoubleArray,
    val lons: DoubleArray,
    /** Çizim kalınlığı: 0 sokak, 1 ara yol, 2 ana yol, 3 otoyol. */
    val kind: Int = 0,
    val name: String = ""
) {
    private val minLat = lats.min(); private val maxLat = lats.max()
    private val minLon = lons.min(); private val maxLon = lons.max()
    fun near(lat: Double, lon: Double, dLat: Double, dLon: Double) =
        lat > minLat - dLat && lat < maxLat + dLat && lon > minLon - dLon && lon < maxLon + dLon
}

/** Haritada boyanan alan ya da çizgi: göl, nehir, orman. */
class Shape(val kind: Kind, val lats: DoubleArray, val lons: DoubleArray) {
    enum class Kind(val key: Char) { WATER('w'), RIVER('r'), GREEN('g') }
}

/** Yol işareti: haritada simgeyle gösterilir. */
class RoadSign(val kind: Kind, val lat: Double, val lon: Double) {
    enum class Kind(val key: Char, val image: String) { LIGHT('t', "isik"), STOP('s', "dur"), YIELD('y', "yolver"), RAIL('r', "gecit") }

    companion object {
        /** Bir kavşağın her kolunda ayrı ışık kayıtlıdır: [meters] içindeki aynı işaretler tek simge olur. */
        fun merge(l: List<RoadSign>): List<RoadSign> {
            val out = ArrayList<MutableList<RoadSign>>()
            for (s in l) {
                val meters = if (s.kind == Kind.LIGHT || s.kind == Kind.RAIL) 35 else 12
                (out.firstOrNull { it[0].kind == s.kind && Route.meters(it[0].lat, it[0].lon, s.lat, s.lon) < meters } ?: ArrayList<RoadSign>().also { out += it }) += s
            }
            return out.map { g -> RoadSign(g[0].kind, g.map { it.lat }.average(), g.map { it.lon }.average()) }
        }

        fun geoJson(l: Collection<RoadSign>) = l.joinToString(",", """{"type":"FeatureCollection","features":[""", "]}") {
            """{"type":"Feature","properties":{"k":"${it.kind.image}"},"geometry":{"type":"Point","coordinates":[${it.lon},${it.lat}]}}"""
        }
    }
}

class TileData(val roads: List<Road>, val shapes: List<Shape>, val signs: List<RoadSign> = emptyList())

/** Haritanın sabit karesi (yaklaşık 2 x 2 km). Sunucuya tam konum değil, sadece bu kare gider. */
data class RoadTile(val y: Int, val x: Int) {
    val south get() = y * LAT; val north get() = (y + 1) * LAT
    val west get() = x * LON; val east get() = (x + 1) * LON
    companion object {
        const val LAT = 0.02
        const val LON = 0.03
        fun of(lat: Double, lon: Double) = RoadTile(floor(lat / LAT).toInt(), floor(lon / LON).toInt())
    }
}

/** Üzerinde gidilen yolu bulur: uzaklık + gidiş yönü. Saf mantık, testlerde doğrudan çağrılır. */
object RoadMatcher {
    data class Match(val roadId: Long, val limit: Int?, val name: String = "",
        /** Yolun üstünde arabaya en yakın nokta. */
        val lat: Double = 0.0, val lon: Double = 0.0)

    private const val MAX_METERS = 25.0
    private const val M_PER_DEG = 111_320.0

    /** [bearing] derece (kuzey 0, doğu 90); dururken null. [previousId] aynı yolda kalmayı tercih ettirir. */
    fun match(roads: List<Road>, lat: Double, lon: Double, bearing: Float?, previousId: Long? = null): Match? {
        val kx = M_PER_DEG * cos(Math.toRadians(lat))
        val dLat = MAX_METERS / M_PER_DEG
        val dLon = MAX_METERS / kx
        var best: Match? = null
        var bestScore = Double.MAX_VALUE
        for (r in roads) {
            if (!r.near(lat, lon, dLat, dLon)) continue
            for (i in 0 until r.lats.size - 1) {
                val ax = (r.lons[i] - lon) * kx; val ay = (r.lats[i] - lat) * M_PER_DEG
                val bx = (r.lons[i + 1] - lon) * kx; val by = (r.lats[i + 1] - lat) * M_PER_DEG
                val dx = bx - ax; val dy = by - ay
                val len2 = dx * dx + dy * dy
                if (len2 == 0.0) continue
                val t = (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
                val dist = hypot(ax + t * dx, ay + t * dy)
                if (dist > MAX_METERS) continue
                var score = dist
                var along = true
                if (bearing != null) {
                    val roadDir = Math.toDegrees(atan2(dx, dy))
                    val diff = angle(roadDir, bearing.toDouble())   // 0..180
                    along = diff <= 90
                    val skew = if (along) diff else 180 - diff      // 0..90: yola paralel mi?
                    if (skew > 50) continue                         // kesişen yol
                    score += skew * 0.4
                    if (!along && r.oneway) score += 30             // karşı şerit
                }
                if (r.id == previousId) score -= 4
                if (score < bestScore) {
                    bestScore = score
                    // Yön bilinmiyorsa iki yönün sınırı farklıysa söyleme
                    val limit = when {
                        bearing == null && r.forward != r.backward -> null
                        along -> r.forward
                        else -> r.backward
                    }
                    best = Match(r.id, limit, r.name, lat + (ay + t * dy) / M_PER_DEG, lon + (ax + t * dx) / kx)
                }
            }
        }
        return best
    }

    /**
     * Gidilen yolda ileride değişecek hız sınırı ve kaç metre sonra değişeceği. Yol biterse en düz devam eden yola
     * bakılır. [max] metre içinde değişmiyorsa ya da bilinmeyen bir yere gelinirse null.
     */
    fun ahead(roads: List<Road>, id: Long, lat: Double, lon: Double, bearing: Float, now: Int, max: Double): Pair<Int, Double>? {
        var r = roads.firstOrNull { it.id == id } ?: return null
        val kx = M_PER_DEG * cos(Math.toRadians(lat))
        fun dir(a: Int, b: Int) = Math.toDegrees(atan2((r.lons[b] - r.lons[a]) * kx, (r.lats[b] - r.lats[a]) * M_PER_DEG))
        // Arabanın bulunduğu parça
        var seg = 0; var best = Double.MAX_VALUE
        for (i in 0 until r.lats.size - 1) {
            val ax = (r.lons[i] - lon) * kx; val ay = (r.lats[i] - lat) * M_PER_DEG
            val dx = (r.lons[i + 1] - r.lons[i]) * kx; val dy = (r.lats[i + 1] - r.lats[i]) * M_PER_DEG
            val l = dx * dx + dy * dy; if (l == 0.0) continue
            val t = (-(ax * dx + ay * dy) / l).coerceIn(0.0, 1.0); val d = hypot(ax + t * dx, ay + t * dy)
            if (d < best) { best = d; seg = i }
        }
        var forward = angle(dir(seg, seg + 1), bearing.toDouble()) <= 90
        var i = if (forward) seg + 1 else seg
        var gone = Route.meters(lat, lon, r.lats[i], r.lons[i])
        val seen = hashSetOf(r.id)
        while (gone <= max) {
            val end = if (forward) r.lats.size - 1 else 0
            while (i != end && gone <= max) { val n = if (forward) i + 1 else i - 1; gone += Route.meters(r.lats[i], r.lons[i], r.lats[n], r.lons[n]); i = n }
            if (i != end || gone > max) return null
            val la = r.lats[i]; val lo = r.lons[i]; val from = if (forward) dir(i - 1, i) else dir(i + 1, i)
            var next: Road? = null; var nextForward = true; var turn = 40.0
            for (q in roads) {
                if (q.id in seen) continue
                for (f in listOf(true, false)) {
                    if (!f && q.oneway) continue
                    val a = if (f) 0 else q.lats.size - 1; val b = if (f) 1 else q.lats.size - 2
                    if (abs(q.lats[a] - la) > 1e-6 || abs(q.lons[a] - lo) > 1e-6) continue
                    val t = angle(Math.toDegrees(atan2((q.lons[b] - q.lons[a]) * kx, (q.lats[b] - q.lats[a]) * M_PER_DEG)), from)
                    if (t < turn) { turn = t; next = q; nextForward = f }
                }
            }
            r = next ?: return null; forward = nextForward; seen += r.id
            val limit = (if (forward) r.forward else r.backward) ?: return null
            if (limit != now) return limit to gone
            i = if (forward) 0 else r.lats.size - 1
        }
        return null
    }

    private fun angle(a: Double, b: Double): Double {
        val d = abs(a - b) % 360
        return if (d > 180) 360 - d else d
    }
}
