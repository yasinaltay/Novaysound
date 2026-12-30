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

class TileData(val roads: List<Road>, val shapes: List<Shape>)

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

    private fun angle(a: Double, b: Double): Double {
        val d = abs(a - b) % 360
        return if (d > 180) 360 - d else d
    }
}
