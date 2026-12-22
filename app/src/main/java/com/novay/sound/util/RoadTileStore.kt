package com.novay.sound.util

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

        fun query(t: RoadTile): String =
            ("[out:json][timeout:20];way[highway~\"^(motorway|trunk|primary|secondary|tertiary|unclassified|residential|" +
                "living_street|motorway_link|trunk_link|primary_link|secondary_link|tertiary_link)$\"]" +
                "(%.4f,%.4f,%.4f,%.4f);out tags geom;").format(Locale.ROOT, t.south, t.west, t.north, t.east)

        fun parse(json: String): List<Road> {
            val root = JSONObject(json)
            // Sunucu yarıda kestiyse yanıt 200 olsa da eksiktir
            if (root.optString("remark").isNotBlank()) throw IOException("Overpass: ${root.optString("remark").take(80)}")
            val elements = root.getJSONArray("elements")
            return (0 until elements.length()).mapNotNull { i ->
                val e = elements.getJSONObject(i)
                val g = e.optJSONArray("geometry") ?: return@mapNotNull null
                val points = (0 until g.length()).mapNotNull { g.optJSONObject(it) }
                if (points.size < 2) return@mapNotNull null
                val o = e.optJSONObject("tags")
                val tags = o?.keys()?.asSequence()?.associateWith { o.optString(it) }.orEmpty()
                val both = SpeedLimits.fromTags(tags)
                val reversed = tags["oneway"] == "-1"
                val ordered = if (reversed) points.asReversed() else points
                val f = SpeedLimits.parse(tags["maxspeed:forward"]) ?: both
                val b = SpeedLimits.parse(tags["maxspeed:backward"]) ?: both
                Road(
                    id = e.optLong("id"),
                    forward = if (reversed) b else f,
                    backward = if (reversed) f else b,
                    oneway = reversed || tags["oneway"] == "yes" || tags["highway"] == "motorway" || tags["junction"] == "roundabout",
                    lats = DoubleArray(ordered.size) { ordered[it].getDouble("lat") },
                    lons = DoubleArray(ordered.size) { ordered[it].getDouble("lon") }
                )
            }
        }

        fun encode(roads: List<Road>): String = roads.joinToString("\n") { r ->
            "${r.id};${r.forward ?: ""};${r.backward ?: ""};${if (r.oneway) 1 else 0};" +
                r.lats.indices.joinToString(" ") { "${r.lats[it]},${r.lons[it]}" }
        }

        fun decode(text: String): List<Road> = text.lineSequence().filter { it.isNotBlank() }.map { line ->
            val p = line.split(';')
            val pts = p[4].split(' ').map { it.split(',') }
            Road(p[0].toLong(), p[1].toIntOrNull(), p[2].toIntOrNull(), p[3] == "1",
                DoubleArray(pts.size) { pts[it][0].toDouble() }, DoubleArray(pts.size) { pts[it][1].toDouble() })
        }.toList()
    }

    private fun file(t: RoadTile) = File(dir, "${t.y}_${t.x}.txt")

    /** Telefonda kayıtlıysa oradan, değilse internetten. İkisi de olmazsa istisna atar. */
    fun load(t: RoadTile): List<Road> {
        val f = file(t)
        val saved = if (f.exists()) runCatching { decode(f.readText()) }.getOrNull() else null
        if (saved != null && System.currentTimeMillis() - f.lastModified() < MAX_AGE) return saved
        return try {
            download(t).also { save(f, it) }
        } catch (e: Exception) {
            saved ?: throw e   // eski harita hiç yoktan iyidir
        }
    }

    private fun save(f: File, roads: List<Road>) = runCatching {
        dir.mkdirs()
        val tmp = File(dir, f.name + ".tmp")
        tmp.writeText(encode(roads))
        tmp.renameTo(f)
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(MAX_FILES)?.forEach { it.delete() }
    }

    private fun download(t: RoadTile): List<Road> {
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
            conn.setRequestProperty("User-Agent", "NovaySound (speed limit display)")
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.outputStream.use { it.write(("data=" + URLEncoder.encode(q, "UTF-8")).toByteArray()) }
            if (conn.responseCode != 200) throw IOException("Overpass ${conn.responseCode}")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
