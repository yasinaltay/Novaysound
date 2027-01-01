package com.novay.speed

import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * OpenStreetMap yollarını kare kare indirir ve telefonda saklar (45 gün). Sık gidilen yollarda
 * internete hiç sorulmaz. Tüm fonksiyonlar arka plan iş parçacığında çağrılmalı.
 */
class RoadTileStore(private val dir: File) {
    companion object {
        private const val MAX_AGE = 45L * 24 * 3_600_000
        private const val MAX_FILES = 300
        private val SERVERS = listOf(
            "https://overpass-api.de/api/interpreter",
            "https://overpass.private.coffee/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter"
        )
        @Volatile private var preferred = 0

        fun query(t: RoadTile): String {
            val box = "(%.4f,%.4f,%.4f,%.4f)".format(Locale.ROOT, t.south, t.west, t.north, t.east)
            return "[out:json][timeout:20];(way[highway~\"^(motorway|trunk|primary|secondary|tertiary|unclassified|residential|" +
                "living_street|motorway_link|trunk_link|primary_link|secondary_link|tertiary_link)$\"]$box;" +
                "way[natural~\"^(water|wood)$\"]$box;way[waterway~\"^(river|canal)$\"]$box;way[landuse=forest]$box;way[leisure=park]$box;" +
                "node[highway~\"^(traffic_signals|stop|give_way)$\"]$box;node[railway=level_crossing]$box;);" +
                "out tags geom;"
        }

        private fun kind(highway: String?) = when (highway?.removeSuffix("_link")) {
            "motorway" -> 3
            "trunk", "primary" -> 2
            "secondary", "tertiary" -> 1
            else -> 0
        }

        private fun shape(tags: Map<String, String>) = when {
            tags["natural"] == "water" -> Shape.Kind.WATER
            tags["waterway"] != null -> Shape.Kind.RIVER
            else -> Shape.Kind.GREEN
        }

        fun parse(json: String): TileData {
            val root = JSONObject(json)
            // Sunucu yarıda kestiyse yanıt 200 olsa da eksiktir
            if (root.optString("remark").isNotBlank()) throw IOException("Overpass: ${root.optString("remark").take(80)}")
            val elements = root.getJSONArray("elements")
            val roads = ArrayList<Road>()
            val shapes = ArrayList<Shape>()
            val signs = ArrayList<RoadSign>()
            for (i in 0 until elements.length()) {
                val e = elements.getJSONObject(i)
                if (e.optString("type") == "node") { sign(e)?.let { signs += it }; continue }
                val g = e.optJSONArray("geometry") ?: continue
                val points = (0 until g.length()).mapNotNull { g.optJSONObject(it) }
                if (points.size < 2) continue
                val o = e.optJSONObject("tags")
                val tags = o?.keys()?.asSequence()?.associateWith { o.optString(it) }.orEmpty()
                if ("highway" !in tags) {
                    shapes += Shape(shape(tags), DoubleArray(points.size) { points[it].getDouble("lat") }, DoubleArray(points.size) { points[it].getDouble("lon") })
                    continue
                }
                val both = SpeedLimits.fromTags(tags)
                val reversed = tags["oneway"] == "-1"
                val ordered = if (reversed) points.asReversed() else points
                val f = SpeedLimits.parse(tags["maxspeed:forward"]) ?: both
                val b = SpeedLimits.parse(tags["maxspeed:backward"]) ?: both
                roads += Road(
                    id = e.optLong("id"),
                    forward = if (reversed) b else f,
                    backward = if (reversed) f else b,
                    oneway = reversed || tags["oneway"] == "yes" || tags["highway"] == "motorway" || tags["junction"] == "roundabout",
                    lats = DoubleArray(ordered.size) { ordered[it].getDouble("lat") },
                    lons = DoubleArray(ordered.size) { ordered[it].getDouble("lon") },
                    kind = kind(tags["highway"]),
                    // Satır ve alan ayırıcıları kayda girmesin
                    name = (tags["name"] ?: tags["ref"]).orEmpty().replace(Regex("[;\\s]+"), " ").trim()
                )
            }
            return TileData(roads, shapes, RoadSign.merge(signs))
        }

        private fun sign(e: JSONObject): RoadSign? {
            val t = e.optJSONObject("tags") ?: return null
            val k = when (t.optString("highway")) {
                "traffic_signals" -> RoadSign.Kind.LIGHT; "stop" -> RoadSign.Kind.STOP; "give_way" -> RoadSign.Kind.YIELD
                else -> if (t.optString("railway") == "level_crossing") RoadSign.Kind.RAIL else return null
            }
            return RoadSign(k, e.getDouble("lat"), e.getDouble("lon"))
        }

        fun encode(roads: List<Road>): String = roads.joinToString("\n") { r ->
            "${r.id};${r.forward ?: ""};${r.backward ?: ""};${if (r.oneway) 1 else 0};" +
                r.lats.indices.joinToString(" ") { "${r.lats[it]},${r.lons[it]}" } +
                ";${r.kind};${r.name}"
        }

        /** Yollar, alanlar ve levhalar aynı dosyada; alan satırları #, levhalar @ ile başlar. Son satır sürümdür. */
        fun encode(d: TileData): String = encode(d.roads) + d.shapes.joinToString("") { s ->
            "\n#${s.kind.key};" + s.lats.indices.joinToString(" ") { "${s.lats[it]},${s.lons[it]}" }
        } + d.signs.joinToString("") { "\n@${it.kind.key};${it.lat},${it.lon}" } + "\n$VERSION"

        /** Levhaların eklendiği sürüm. Bu satır yoksa kayıt eskidir, internet varsa yenilenir. */
        private const val VERSION = "@@2"

        fun decodeSigns(text: String): List<RoadSign> = text.lineSequence().filter { it.length > 3 && it[0] == '@' && it[1] != '@' }.map { l ->
            val p = l.substring(3).split(',')
            RoadSign(RoadSign.Kind.entries.first { it.key == l[1] }, p[0].toDouble(), p[1].toDouble())
        }.toList()

        fun decodeShapes(text: String): List<Shape> = text.lineSequence().filter { it.startsWith("#") }.map { line ->
            val pts = line.substring(3).split(' ').map { it.split(',') }
            Shape(Shape.Kind.entries.first { it.key == line[1] }, DoubleArray(pts.size) { pts[it][0].toDouble() }, DoubleArray(pts.size) { pts[it][1].toDouble() })
        }.toList()

        fun decode(text: String): List<Road> = text.lineSequence().filter { it.isNotBlank() && it[0] != '#' && it[0] != '@' }.map { line ->
            val p = line.split(';')
            val pts = p[4].split(' ').map { it.split(',') }
            Road(p[0].toLong(), p[1].toIntOrNull(), p[2].toIntOrNull(), p[3] == "1",
                DoubleArray(pts.size) { pts[it][0].toDouble() }, DoubleArray(pts.size) { pts[it][1].toDouble() },
                p.getOrNull(5)?.toIntOrNull() ?: 0, p.getOrNull(6).orEmpty())
        }.toList()
    }

    private fun file(t: RoadTile) = File(dir, "${t.y}_${t.x}.txt")

    /** Telefonda kayıtlıysa oradan, değilse internetten. İkisi de olmazsa istisna atar. */
    fun load(t: RoadTile): TileData {
        val f = file(t)
        val text = if (f.exists()) runCatching { f.readText() }.getOrNull() else null
        val saved = text?.let { runCatching { TileData(decode(it), decodeShapes(it), decodeSigns(it)) }.getOrNull() }
        if (saved != null && text.endsWith(VERSION) && System.currentTimeMillis() - f.lastModified() < MAX_AGE) return saved
        return try {
            download(t).also { save(f, it) }
        } catch (e: Exception) {
            saved ?: throw e   // eski harita hiç yoktan iyidir
        }
    }

    private fun save(f: File, data: TileData) = runCatching {
        dir.mkdirs()
        val tmp = File(dir, f.name + ".tmp")
        tmp.writeText(encode(data))
        tmp.renameTo(f)
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(MAX_FILES)?.forEach { it.delete() }
    }

    private fun download(t: RoadTile): TileData {
        var last: Exception? = null
        for (n in SERVERS.indices) {
            val i = (preferred + n) % SERVERS.size
            try {
                return parse(post(SERVERS[i], query(t))).also { preferred = i }
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IOException("Harita sunucusu yok")
    }

    private fun post(endpoint: String, q: String): String {
        val conn = URL(endpoint).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 6_000
            conn.readTimeout = 25_000
            conn.doOutput = true
            conn.setRequestProperty("User-Agent", "NovayHiz (speed limit and map display)")
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.outputStream.use { it.write(("data=" + URLEncoder.encode(q, "UTF-8")).toByteArray()) }
            if (conn.responseCode != 200) throw IOException("Overpass ${conn.responseCode}")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
