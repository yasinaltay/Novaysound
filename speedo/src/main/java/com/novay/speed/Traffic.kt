package com.novay.speed

import java.net.HttpURLConnection
import java.net.URL

/** TomTom canlı trafik: kullanıcının kendi ücretsiz anahtarıyla. Anahtar yoksa hiçbir istek gitmez. */
object Traffic {
    enum class Check { OK, WRONG_KEY, NO_ANSWER }

    /** Haritada gösterilen olaylar ve simgeleri. */
    enum class Incident(val image: String, val classes: List<String>) {
        CLOSED("kapali", listOf("roadClosed")), WORKS("calisma", listOf("roadWorks", "laneClosed")),
        DANGER("tehlike", listOf("accident", "dangerousConditions", "flooding", "ice", "brokenDownVehicle"))
    }

    private const val BASE = "https://api.tomtom.com/maps/orbis/traffic"
    fun flow(key: String) = "$BASE/flow/vector/tile/{z}/{x}/{y}?apiVersion=2&key=$key"
    fun incidents(key: String) = "$BASE/incidents/vector/tile/{z}/{x}/{y}?apiVersion=2&key=$key"

    /** Anahtar harf ve rakamdan oluşur; başka şey adrese karışmasın. */
    fun clean(s: String): String? = s.trim().takeIf { it.matches(Regex("[A-Za-z0-9_-]{16,128}")) }

    fun answer(code: Int) = when (code) { in 200..299 -> Check.OK; 401, 403 -> Check.WRONG_KEY; else -> Check.NO_ANSWER }

    /** Arka planda çağrılır. Hannover çevresinden bir kare ister. */
    fun check(key: String): Check = runCatching {
        val c = URL(flow(key).replace("{z}", "10").replace("{x}", "539").replace("{y}", "336")).openConnection() as HttpURLConnection
        try { c.connectTimeout = 10_000; c.readTimeout = 10_000; answer(c.responseCode) } finally { c.disconnect() }
    }.getOrDefault(Check.NO_ANSWER)

    private fun quoted(l: List<String>) = l.joinToString(",") { "\"$it\"" }

    /** Yalnız test: anahtar olmadan, her yol sıkışıkmış gibi çizer. */
    @Volatile internal var demo = false

    fun sources(key: String) = if (demo) "" else """,
"flow":{"type":"vector","tiles":["${flow(key)}"],"minzoom":5,"maxzoom":15},
"incidents":{"type":"vector","tiles":["${incidents(key)}"],"minzoom":5,"maxzoom":14}"""

    /** Çizginin yol ortasından sağa kayması. Yol tarifi varken [NAV_OFFSET]: renkler rotanın yanında kalır, altında kaybolmaz. */
    const val OFFSET = """["interpolate",["linear"],["zoom"],12,1,15,2.5,17,6]"""
    const val NAV_OFFSET = """["interpolate",["linear"],["zoom"],10,5,15,9.5,17,16]"""

    /** Yeşil açık, sarı yavaş, kırmızı sıkışık, bordo duruyor ya da kapalı. Gidiş şeridine, yani sağa kayık, rotanın altına çizilir. */
    val flowLayer get() = if (demo) FLOW.replace(""""source":"flow","source-layer":"Traffic flow"""", """"source":"omt","source-layer":"transportation"""").replace("""["get","relative_speed"],1""", "0.3") else FLOW
    private const val FLOW = """{"id":"flow","type":"line","source":"flow","source-layer":"Traffic flow","minzoom":9,"layout":{"line-cap":"butt","line-join":"round"},"paint":{
"line-color":["case",["has","road_closure"],"#7A0F14",["step",["to-number",["get","relative_speed"],1],"#8E1218",0.2,"#E5372B",0.5,"#F7A823",0.8,"#2DB96A"]],
"line-width":["interpolate",["linear"],["zoom"],10,1.8,15,4,17,7],"line-offset":$OFFSET}},
"""
    val incidentLayer get() = if (demo) "" else """{"id":"incidents","type":"symbol","source":"incidents","source-layer":"Traffic incident points","minzoom":11,
"filter":["match",["get","icon_category_0"],[${quoted(Incident.entries.flatMap { it.classes })}],true,false],
"layout":{"icon-image":["match",["get","icon_category_0"],${Incident.entries.joinToString(",") { "[${quoted(it.classes)}],\"${it.image}\"" }},""],"icon-padding":1}},
"""
}
