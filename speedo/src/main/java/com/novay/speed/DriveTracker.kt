package com.novay.speed

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * GPS hızı, yolculuk ve hız sınırı. Sınır, telefona indirilen harita karesinden (yaklaşık 2 x 2 km)
 * gidiş yönüne göre bulunur: sunucuya tam konum gönderilmez.
 */
class DriveTracker(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settings: Settings,
    /** GPS yokken yaklaşık yer: yalnız haritayı açmak için, hız ve yolculuk bundan hesaplanmaz. */
    private val onPlace: (Location) -> Unit = {},
    private val onFix: (Location) -> Unit
) {
    companion object {
        private val PERMISSIONS = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        fun hasPermission(c: Context) = PERMISSIONS.any { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }

    private var lm: LocationManager? = null
    private var lastFixAt = 0L
    private var savedAt = 0L
    private var limitFoundAt = 0L
    private var roadId: Long? = null
    private var loading: Job? = null
    private val store = RoadTileStore(File(context.cacheDir, "harita"))
    private val tiles = LinkedHashMap<RoadTile, TileData>()
    /** İnmiş harita kareleri. */
    val loaded: Map<RoadTile, TileData> get() = tiles
    /** Harita görünüyorsa çevredeki kareler de indirilir. */
    var wide = false
    /** Üzerinde gidilen yolun adı. */
    var street = ""
        private set
    /** İndirilemeyen kare: (deneme sayısı, bir sonraki deneme zamanı). */
    private val failed = HashMap<RoadTile, Pair<Int, Long>>()
    private val trip = TripMeter(settings.trip) { settings.trips = listOf(it) + settings.trips }

    var last: Location? = null
        private set
    /** Son bilinen gidiş yönü. Dururken GPS yönü güvenilmez, değişmez. */
    var heading: Float? = null
        private set
    var speed = 0
        private set
    var limit: Int? = null
        private set
    /** Tünelde ya da sinyal yokken eski hız ekranda kalmasın. */
    val hasFix get() = lastFixAt > 0 && SystemClock.elapsedRealtime() - lastFixAt <= 5_000
    val tripMeters get() = trip.metersAt(System.currentTimeMillis())
    val tripMinutes get() = trip.minutes(System.currentTimeMillis())

    private val listener = LocationListener { onLocation(it) }

    @SuppressLint("MissingPermission")
    fun start() {
        if (lm != null || !hasPermission(context)) return
        val m = context.getSystemService(LocationManager::class.java) ?: return
        val fine = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        // GPS sonradan açılırsa da çalışsın diye açık olup olmadığına bakılmaz
        val provider = when {
            fine && LocationManager.GPS_PROVIDER in m.allProviders -> LocationManager.GPS_PROVIDER
            Build.VERSION.SDK_INT >= 31 -> LocationManager.FUSED_PROVIDER
            else -> LocationManager.NETWORK_PROVIDER
        }
        runCatching { m.requestLocationUpdates(provider, 1_000L, 0f, listener, Looper.getMainLooper()) }
            .onSuccess { lm = m; findPlace(m, provider) }
            .onFailure { Log.w("NovayHiz", "Konum başlatılamadı", it) }
    }

    /** En son bilinen yer: GPS yoksa telefonun hatırladığı ya da baz istasyonu ve Wi-Fi'dan gelen. */
    var place: Location? = null
        private set
    private val placeListener = LocationListener { onPlaceFound(it) }

    @SuppressLint("MissingPermission")
    private fun findPlace(m: LocationManager, main: String) {
        m.allProviders.mapNotNull { runCatching { m.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }?.let { onPlaceFound(it) }
        if (main != LocationManager.NETWORK_PROVIDER && LocationManager.NETWORK_PROVIDER in m.allProviders)
            runCatching { m.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 10_000L, 0f, placeListener, Looper.getMainLooper()) }
    }

    private fun onPlaceFound(l: Location) {
        // Tünelde harita baz istasyonuna zıplamasın: GPS bir dakikadır yoksa kullanılır
        if (lastFixAt > 0 && SystemClock.elapsedRealtime() - lastFixAt < 60_000) return
        // Yalnız yer alınır, eski yön ve hız haritayı döndürmesin
        val p = Location("yer").apply { latitude = l.latitude; longitude = l.longitude; time = l.time }
        place = p
        onPlace(p)
    }

    /** Konum gelmiyorsa nedeni. */
    fun waiting(): String = when {
        !hasPermission(context) -> "Konum izni gerekli"
        runCatching { context.getSystemService(LocationManager::class.java)?.isLocationEnabledCompat() }.getOrNull() == false -> "Telefonda konum kapalı"
        else -> "Konum bekleniyor"
    }
    private fun LocationManager.isLocationEnabledCompat() = if (Build.VERSION.SDK_INT >= 28) isLocationEnabled else true

    fun stop() {
        runCatching { lm?.removeUpdates(listener); lm?.removeUpdates(placeListener) }
        lm = null
        loading?.cancel()
        settings.trip = trip.save()
    }

    fun onLocation(loc: Location) {
        val now = SystemClock.elapsedRealtime()
        lastFixAt = now
        last = loc; place = loc
        if (loc.hasBearing() && loc.speed > 2.2f) heading = loc.bearing
        val kmh = if (loc.hasSpeed()) loc.speed * 3.6f else 0f
        // Dururken GPS titremesi: 3 km/h altı 0
        speed = if (kmh < 3f) 0 else kmh.roundToInt()
        trip.onFix(loc.latitude, loc.longitude, kmh, System.currentTimeMillis())
        if (now - savedAt > 15_000) { savedAt = now; settings.trip = trip.save() }
        updateLimit(loc, kmh, now)
        place = loc; road = onRoad(loc); findNext(loc)
        onFix(loc)
    }

    /** GPS birkaç metre şaşar: haritada ok evin değil yolun üstünde dursun. Hız ve yolculuk ham konumdan hesaplanır. */
    var road: Location? = null
        private set

    /** Haritada gösterilecek levhalar. Yeni kare inince yeni liste olur. */
    var signs: List<RoadSign> = emptyList()
        private set
    /** Az ileride başlayacak hız sınırı. */
    var nextLimit: Int? = null
        private set

    private fun findNext(loc: Location) {
        val id = roadId; val now = limit
        nextLimit = if (id == null || now == null || !loc.hasBearing() || loc.speed < 2.8f) null
        // Yaklaşık 12 saniye, en az 150 metre önceden
        else RoadMatcher.ahead(tiles.values.flatMap { it.roads }.distinctBy { it.id }, id, loc.latitude, loc.longitude, loc.bearing, now, max(150.0, loc.speed * 12.0))?.first
    }

    private fun onRoad(loc: Location): Location {
        val roads = tiles[RoadTile.of(loc.latitude, loc.longitude)]?.roads ?: return loc
        val bearing = if (loc.hasBearing() && loc.speed > 2.8f) loc.bearing else null
        // Kavşakta beklerken ok yan yola kaymasın
        val m = (if (bearing == null) RoadMatcher.match(roads.filter { it.id == roadId }, loc.latitude, loc.longitude, null) else null)
            ?: RoadMatcher.match(roads, loc.latitude, loc.longitude, bearing, roadId) ?: return loc
        return Location(loc).apply { latitude = m.lat; longitude = m.lon }
    }

    private fun updateLimit(loc: Location, kmh: Float, now: Long) {
        val here = RoadTile.of(loc.latitude, loc.longitude)
        val moving = kmh >= 10f
        val bearing = if (moving && loc.hasBearing()) loc.bearing else null
        // Kareden çıkmadan sıradakini hazırla: 40 sn (en az 500 m) ilerisi
        val ahead = bearing?.let {
            val d = max(500.0, loc.speed * 40.0) / 111_320.0
            val r = Math.toRadians(it.toDouble())
            RoadTile.of(loc.latitude + d * cos(r), loc.longitude + d * sin(r) / cos(Math.toRadians(loc.latitude)))
        }
        val around = if (!wide) emptyList() else listOf(1 to 0, 0 to 1, -1 to 0, 0 to -1, 1 to 1, 1 to -1, -1 to 1, -1 to -1).map { (y, x) ->
            RoadTile.of(loc.latitude + y * 700 / 111_320.0, loc.longitude + x * 700 / (111_320.0 * cos(Math.toRadians(loc.latitude))))
        }
        load(here, listOf(here, ahead) + around)

        if (!moving && limit != null) return
        val m = tiles[here]?.let { RoadMatcher.match(it.roads, loc.latitude, loc.longitude, bearing, roadId) }
        if (m != null) street = m.name else if (now - limitFoundAt > 20_000) street = ""
        when {
            m?.limit != null -> { limit = m.limit; limitFoundAt = now; roadId = m.roadId }
            // Yol belli ama sınırı haritada yok: eski yolun sınırını gösterme
            m != null -> { roadId = m.roadId; if (now - limitFoundAt > 5_000) limit = null }
            now - limitFoundAt > 20_000 -> { limit = null; roadId = null }
        }
    }

    private fun load(here: RoadTile, wanted: List<RoadTile?>) {
        if (loading?.isActive == true) return
        val now = SystemClock.elapsedRealtime()
        val t = wanted.firstOrNull { it != null && it !in tiles && (failed[it]?.second ?: 0L) <= now } ?: return
        loading = scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { store.load(t) } }
            r.onSuccess {
                failed.remove(t)
                tiles[t] = it; signs = tiles.values.flatMap { d -> d.signs }
                while (tiles.size > 12) tiles.remove(tiles.keys.maxBy { k -> maxOf(kotlin.math.abs(k.y - here.y), kotlin.math.abs(k.x - here.x)) })
            }.onFailure {
                // Sunucular yoğun olabilir: 30 sn, 1 dk, 2 dk, en fazla 5 dk arayla dene
                val n = (failed[t]?.first ?: 0) + 1
                failed[t] = n to SystemClock.elapsedRealtime() + minOf(300_000L, 30_000L shl (n - 1).coerceAtMost(4))
            }
        }
    }
}
