package com.novay.speed

/**
 * Harita görünümü: OpenFreeMap'in ücretsiz, anahtarsız harita karelerini (OpenMapTiles düzeni) tasarımların
 * renkleriyle çizer. Binalar 3 boyutludur.
 */
object MapStyle {
    /** Rota moru: yolların, suyun ve trafik renklerinin hiçbirine benzemez. */
    const val ROUTE_NIGHT = "#A63DFF"
    const val ROUTE_DAY = "#7A22E8"
    const val CREDIT = "© OpenFreeMap © OpenMapTiles © OpenStreetMap"

    private class Colors(
        val ground: String, val green: String, val water: String, val low: String, val high: String,
        val casing: String, val minor: String, val main: String, val fast: String, val fastCasing: String, val rail: String, val text: String, val halo: String
    )
    private val night = Colors("#16404C", "#1C5A4A", "#0E2447", "#1F4A5B", "#336478", "#0C2A34", "#627A9A", "#8297BC", "#E3AA4B", "#6E4F1C", "#3A5F6E", "#F2F7FB", "#0C2A34")
    private val day = Colors("#E9ECEF", "#BFE5BB", "#8FCDF2", "#DADFE4", "#ECEFF2", "#C1C9D1", "#FFFFFF", "#FFFFFF", "#FFCB5C", "#D9962B", "#B4BCC4", "#2A3B52", "#FFFFFF")

    /** Sürücünün aradığı yerler: haritada simge ve adla gösterilir. */
    enum class Poi(val key: String, val sign: String, val color: Int, val classes: List<String>) {
        FUEL("yakit", "⛽", 0xFF1A73E8.toInt(), listOf("fuel")),
        FOOD("yemek", "🍴", 0xFFF08A24.toInt(), listOf("restaurant", "fast_food", "cafe")),
        SHOP("market", "🛒", 0xFF2F9E5B.toInt(), listOf("grocery")),
        HEALTH("saglik", "✚", 0xFFE0433A.toInt(), listOf("hospital", "pharmacy")),
        STAY("otel", "🛏", 0xFFB653C9.toInt(), listOf("lodging")),
        TRAIN("istasyon", "🚆", 0xFF4C6FBF.toInt(), listOf("railway"))
    }

    /** Yakınlığa göre üstel büyüyen kalınlık. */
    private fun width(a: Double, b: Double, c: Double) = """["interpolate",["exponential",1.6],["zoom"],11,$a,15,$b,18,$c]"""
    private fun road(id: String, classes: String, color: String, w: String, from: Int) =
        """{"id":"$id","type":"line","source":"omt","source-layer":"transportation","minzoom":$from,"filter":["match",["get","class"],[$classes],true,false],"layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"$color","line-width":$w}}"""

    /** [big]: yazı büyütme, araba ekranında 1'den büyük. [traffic]: TomTom anahtarı, yoksa trafik çizilmez. */
    fun json(light: Boolean, big: Float = 1f, traffic: String? = null): String {
        fun t(size: Double) = String.format(java.util.Locale.ROOT, "%.1f", size * big)
        val c = if (light) day else night
        val small = """"minor","service","unclassified","residential""""
        val mid = """"tertiary","secondary""""
        val big1 = """"primary""""
        val fast = """"motorway","trunk""""
        fun fill(id: String, layer: String, color: String, filter: String = "") =
            """{"id":"$id","type":"fill","source":"omt","source-layer":"$layer",$filter"paint":{"fill-color":"$color"}}"""
        return """{"version":8,"name":"Novay","glyphs":"https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
"sources":{"omt":{"type":"vector","url":"https://tiles.openfreemap.org/planet"},"route":{"type":"geojson","data":${Route.EMPTY}},"signs":{"type":"geojson","data":${Route.EMPTY}}${traffic?.let { Traffic.sources(it) }.orEmpty()}},
"light":{"anchor":"viewport","color":"#FFFFFF","intensity":${if (light) 0.25 else 0.45},"position":[1.3,210,35]},
"layers":[
{"id":"ground","type":"background","paint":{"background-color":"${c.ground}"}},
${fill("cover", "landcover", c.green, """"filter":["match",["get","class"],["wood","grass"],true,false],""")},
${fill("park", "park", c.green)},
${fill("water", "water", c.water)},
{"id":"river","type":"line","source":"omt","source-layer":"waterway","paint":{"line-color":"${c.water}","line-width":${width(1.0, 6.0, 26.0)}}},
{"id":"rail","type":"line","source":"omt","source-layer":"transportation","minzoom":13,"filter":["==",["get","class"],"rail"],"paint":{"line-color":"${c.rail}","line-width":${width(0.6, 2.0, 6.0)}}},
${road("small-edge", small, c.casing, width(0.8, 11.0, 56.0), 13)},
${road("mid-edge", mid, c.casing, width(2.6, 15.0, 72.0), 11)},
${road("big-edge", big1, c.casing, width(3.4, 18.0, 86.0), 9)},
${road("fast-edge", fast, c.fastCasing, width(4.4, 21.0, 96.0), 6)},
${road("small", small, c.minor, width(0.5, 8.0, 48.0), 13)},
${road("mid", mid, c.main, width(1.8, 12.0, 64.0), 11)},
${road("big", big1, if (light) "#FFE7B0" else "#A9B8D6", width(2.4, 14.0, 76.0), 9)},
${road("fast", fast, c.fast, width(3.2, 17.0, 86.0), 6)},
{"id":"buildings","type":"fill-extrusion","source":"omt","source-layer":"building","minzoom":14,"paint":{
"fill-extrusion-color":["interpolate",["linear"],["coalesce",["get","render_height"],6],0,"${c.low}",40,"${c.high}"],
"fill-extrusion-height":["interpolate",["linear"],["zoom"],14,0,15,["*",0.7,["coalesce",["get","render_height"],6]]],
"fill-extrusion-base":["coalesce",["get","render_min_height"],0],"fill-extrusion-opacity":0.8}},
{"id":"oneway","type":"symbol","source":"omt","source-layer":"transportation","minzoom":15,"filter":["all",["match",["get","class"],[$small,$mid,$big1],true,false],["match",["to-number",["get","oneway"],0],[1,-1],true,false]],
"layout":{"symbol-placement":"line","symbol-spacing":170,"icon-image":"tekyon","icon-size":0.8,"icon-rotate":["case",["==",["to-number",["get","oneway"],0],-1],180,0],"icon-rotation-alignment":"map","icon-pitch-alignment":"map","icon-padding":6},"paint":{}},
${if (traffic == null) "" else Traffic.flowLayer}{"id":"route-edge","type":"line","source":"route","layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"${if (light) "#3B0C85" else "#FFFFFF"}","line-width":["interpolate",["linear"],["zoom"],10,8,15,15,17,25]}},
{"id":"route","type":"line","source":"route","layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"${if (light) ROUTE_DAY else ROUTE_NIGHT}","line-width":["interpolate",["linear"],["zoom"],10,5,15,10.5,17,18]}},
{"id":"route-arrows","type":"symbol","source":"route","minzoom":13,"layout":{"symbol-placement":"line","symbol-spacing":70,"icon-image":"rota-ok","icon-size":["interpolate",["linear"],["zoom"],14,0.35,17,0.6],"icon-rotation-alignment":"map","icon-pitch-alignment":"map","icon-ignore-placement":true,"icon-padding":0},"paint":{}},
{"id":"names","type":"symbol","source":"omt","source-layer":"transportation_name","minzoom":14,
"layout":{"symbol-placement":"line","text-field":["get","name"],"text-font":["Noto Sans Regular"],"text-size":["interpolate",["linear"],["zoom"],14,${t(13.0)},18,${t(21.0)}]},
"paint":{"text-color":"${c.text}","text-halo-color":"${c.halo}","text-halo-width":1.8}},
{"id":"numbers","type":"symbol","source":"omt","source-layer":"transportation_name","minzoom":10,"filter":["all",["has","ref"],["match",["get","class"],["motorway","trunk","primary"],true,false]],
"layout":{"symbol-placement":"line","symbol-spacing":420,"text-rotation-alignment":"viewport","icon-rotation-alignment":"viewport","text-pitch-alignment":"viewport","text-field":["get","ref"],"text-font":["Noto Sans Regular"],"text-size":${t(13.0)},
"icon-image":["match",["get","class"],"motorway","levha-a","levha"],"icon-text-fit":"both","icon-text-fit-padding":[3,6,3,6]},
"paint":{"text-color":["match",["get","class"],"motorway","#FFFFFF","#2B2612"]}},
{"id":"places","type":"symbol","source":"omt","source-layer":"poi","minzoom":15,"filter":["all",["has","name"],["match",["get","class"],[${Poi.entries.flatMap { it.classes }.joinToString(",") { "\"$it\"" }}],true,false]],
"layout":{"icon-image":["match",["get","class"],${Poi.entries.joinToString(",") { p -> "[" + p.classes.joinToString(",") { "\"$it\"" } + "],\"${p.key}\"" }},""],"icon-size":1,"symbol-sort-key":["coalesce",["get","rank"],99],
"text-field":["get","name"],"text-font":["Noto Sans Regular"],"text-size":${t(12.0)},"text-anchor":"top","text-offset":[0,1.2],"text-max-width":8,"text-optional":true,"icon-padding":14},
"paint":{"text-color":"${c.text}","text-halo-color":"${c.halo}","text-halo-width":1.5}},
{"id":"signs","type":"symbol","source":"signs","minzoom":14.5,"layout":{"icon-image":["get","k"],"icon-size":["interpolate",["linear"],["zoom"],15,0.75,17,1.15],"icon-padding":1}},
${if (traffic == null) "" else Traffic.incidentLayer}{"id":"towns","type":"symbol","source":"omt","source-layer":"place","maxzoom":15,"filter":["match",["get","class"],["city","town","village"],true,false],
"layout":{"text-field":["get","name"],"text-font":["Noto Sans Regular"],"text-size":["match",["get","class"],"city",${t(20.0)},"town",${t(17.0)},${t(14.0)}]},
"paint":{"text-color":"${c.text}","text-halo-color":"${c.halo}","text-halo-width":1.8}}
]}"""
    }
}
