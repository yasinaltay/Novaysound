package com.novay.speed

/**
 * Harita görünümü: OpenFreeMap'in ücretsiz, anahtarsız harita karelerini (OpenMapTiles düzeni) tasarımların
 * renkleriyle çizer. Binalar 3 boyutludur.
 */
object MapStyle {
    const val CREDIT = "© OpenFreeMap © OpenMapTiles © OpenStreetMap"

    private class Colors(
        val ground: String, val green: String, val water: String, val low: String, val high: String,
        val casing: String, val minor: String, val main: String, val fast: String, val fastCasing: String, val rail: String, val text: String, val halo: String
    )
    private val night = Colors("#101B2D", "#13312F", "#0F3A5E", "#24395A", "#4A6A98", "#0A1220", "#33486B", "#4A6592", "#C08F3F", "#5A421A", "#23324C", "#DCE8F8", "#0A1220")
    private val day = Colors("#EDF0EE", "#C9E6C2", "#A9D5F0", "#DDE1E4", "#F7F8F9", "#CDD3D6", "#FFFFFF", "#FFFFFF", "#FFD37A", "#DDA23C", "#C2C9CE", "#2A3B52", "#FFFFFF")

    /** Yakınlığa göre üstel büyüyen kalınlık. */
    private fun width(a: Double, b: Double, c: Double) = """["interpolate",["exponential",1.6],["zoom"],11,$a,15,$b,18,$c]"""
    private fun road(id: String, classes: String, color: String, w: String, from: Int) =
        """{"id":"$id","type":"line","source":"omt","source-layer":"transportation","minzoom":$from,"filter":["match",["get","class"],[$classes],true,false],"layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"$color","line-width":$w}}"""

    fun json(light: Boolean): String {
        val c = if (light) day else night
        val small = """"minor","service","unclassified","residential""""
        val mid = """"tertiary","secondary""""
        val big = """"primary""""
        val fast = """"motorway","trunk""""
        fun fill(id: String, layer: String, color: String, filter: String = "") =
            """{"id":"$id","type":"fill","source":"omt","source-layer":"$layer",$filter"paint":{"fill-color":"$color"}}"""
        return """{"version":8,"name":"Novay","glyphs":"https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
"sources":{"omt":{"type":"vector","url":"https://tiles.openfreemap.org/planet"}},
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
${road("big-edge", big, c.casing, width(3.4, 18.0, 86.0), 9)},
${road("fast-edge", fast, c.fastCasing, width(4.4, 21.0, 96.0), 6)},
${road("small", small, c.minor, width(0.5, 8.0, 48.0), 13)},
${road("mid", mid, c.main, width(1.8, 12.0, 64.0), 11)},
${road("big", big, if (light) "#FFE7B0" else "#6E86B4", width(2.4, 14.0, 76.0), 9)},
${road("fast", fast, c.fast, width(3.2, 17.0, 86.0), 6)},
{"id":"buildings","type":"fill-extrusion","source":"omt","source-layer":"building","minzoom":14,"paint":{
"fill-extrusion-color":["interpolate",["linear"],["coalesce",["get","render_height"],6],0,"${c.low}",40,"${c.high}"],
"fill-extrusion-height":["interpolate",["linear"],["zoom"],14,0,15,["*",1.25,["coalesce",["get","render_height"],6]]],
"fill-extrusion-base":["coalesce",["get","render_min_height"],0],"fill-extrusion-opacity":0.92}},
{"id":"names","type":"symbol","source":"omt","source-layer":"transportation_name","minzoom":14,
"layout":{"symbol-placement":"line","text-field":["get","name"],"text-font":["Noto Sans Regular"],"text-size":["interpolate",["linear"],["zoom"],14,11,18,17]},
"paint":{"text-color":"${c.text}","text-halo-color":"${c.halo}","text-halo-width":1.6}}
]}"""
    }
}
