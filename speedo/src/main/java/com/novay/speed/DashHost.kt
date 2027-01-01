package com.novay.speed

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Rect
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import android.util.Log
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Göstergenin beyni: GPS, müzik, ayarlar ve harita. Araba ekranı ([DashScreen]) ve telefondaki
 * tam ekran ([DriveActivity]) aynı sınıfı kullanır, ikisi de aynı görünür.
 */
class DashHost(private val context: Context, private val scope: CoroutineScope, private val onSearch: () -> Unit = {}, private val onModel: (DashModel) -> Unit = {}) {
    companion object {
        /** Testte gündüz ve gece görüntüsünü saate bakmadan almak için. */
        internal var forceDay: Boolean? = null
    }
    private val settings = Settings(context)
    private val music = MusicLink(context) { publish() }
    private val drive: DriveTracker = DriveTracker(context, scope, settings, { mapLayer?.onLocation(it) }) { loc ->
        val onRoute = Navigator.onFix(loc)
        publish()
        checkOverspeed()
        mapLayer?.onLocation(onRoute ?: drive.road ?: loc)
    }

    private var notice = ""
    private var noticeUntil = 0L
    /** Üst ortada 12 saniye duran uyarı. */
    private fun tell(s: String) { notice = s; noticeUntil = SystemClock.elapsedRealtime() + 12_000; beep() }

    private val weather = WeatherLink(scope) { w ->
        val now = SystemClock.elapsedRealtime()
        if (now >= coldAt && w.icy) { coldAt = now + 3 * 3_600_000L; tell("${w.temp}°, yolda buz olabilir") }
        else if (now >= rainAt && w.rainSoon) { rainAt = now + 3 * 3_600_000L; tell("Az sonra yağmur bekleniyor") }
    }
    private var coldAt = 0L
    private var rainAt = 0L

    /** Araba ekranı kapanınca arabanın yeri kaydedilir, telefonda ana sayfada görünür. */
    fun park() {
        val l = drive.last?.takeIf { System.currentTimeMillis() - it.time < 10 * 60_000L } ?: return
        settings.parked = Parked(l.latitude, l.longitude, System.currentTimeMillis(), drive.street)
    }

    private var box: FrameLayout? = null
    private var dash: DashView? = null
    private var mapLayer: MapBackground? = null
    private var visible: Rect? = null

    private var ticker: Job? = null
    private var warned = false
    private var lastBeepAt = 0L
    private var tone: ToneGenerator? = null
    private val clock = SimpleDateFormat("HH:mm", Locale.GERMANY)

    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key != "trip" && key != "trips" && key != "places" && key != "recents" && key != "parked") applySettings()
    }

    private val navListener: () -> Unit = { applySettings(); publish() }

    fun start() {
        if (ticker != null) return
        Navigator.listen(navListener)
        settings.register(settingsListener)
        ticker = scope.launch {
            while (true) {
                drive.start()     // izin sonradan verilmiş olabilir
                music.connect()
                Navigator.tick(drive.place)
                val now = SystemClock.elapsedRealtime()
                drive.place?.let { weather.tick(it.latitude, it.longitude, now) }
                if (drive.hasFix) BreakTimer.shared.tick(drive.speed, now)?.let { if (settings.breaks) tell("${Format.minutes(it)} oldu, mola ver") }
                mapLayer?.setSigns(drive.signs)
                publish()
                delay(1_000)
            }
        }
    }

    fun stop() {
        Navigator.unlisten(navListener)
        settings.unregister(settingsListener)
        ticker?.cancel(); ticker = null
        drive.stop()
        music.close()
        detach()
        runCatching { tone?.release() }
        tone = null
    }

    /** Göstergeyi içeren görünümü kurar. [screen]: çizileceği ekranın context'i. */
    fun attach(screen: Context): FrameLayout {
        detach()
        val view = DashView(screen, settings.design, live = true).also { dash = it }
        daytime = isDaytime()
        val b = FrameLayout(screen).also { box = it }
        b.addView(view, MATCH_PARENT, MATCH_PARENT)
        view.setVisibleArea(visible)
        applySettings()
        publish()
        return b
    }

    fun detach() {
        mapLayer?.close(); mapLayer = null
        dash = null; box = null
    }

    fun setVisibleArea(r: Rect) {
        visible = Rect(r)
        dash?.setVisibleArea(visible)
        mapLayer?.setVisibleArea(visible)
    }

    private fun roaming() { dash?.free = mapLayer?.free == true }
    /** Haritayı parmakla kaydırma ve yakınlaştırma. */
    fun pan(dx: Float, dy: Float) { mapLayer?.pan(dx, dy); roaming() }
    fun zoom(factor: Float, x: Float, y: Float) { mapLayer?.zoom(factor, x, y); roaming() }

    fun tapAt(x: Float, y: Float): Boolean = dash?.hit(x, y)?.let { tap(it); true } ?: false
    fun tap(t: Tap) = when (t) { Tap.STOP -> Navigator.stop(); Tap.MUTE -> Navigator.toggleMute(); Tap.SEARCH -> onSearch(); Tap.CENTER -> { mapLayer?.recenter(); roaming() }; else -> music.tap(t) }
    /** Mikrofon düğmesi: "Hey Müzik" demeden komut dinle. */
    fun listen() = music.listen()

    fun onPermission() { drive.start(); publish() }

    private var daytime = false
    private fun isDaytime(): Boolean {
        forceDay?.let { return it }
        val l = drive.last
        if (l != null) return Sun.isUp(l.latitude, l.longitude, System.currentTimeMillis())
        return java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) in 8..17
    }
    private fun design() = if (settings.autoDay && daytime) Design.DAY else settings.design

    /** Haritanın rengi: gündüz açık. */
    private fun bright(d: Design) = d.light || (daytime && (d == Design.NAV || settings.dayMap))

    private fun applySettings() {
        val v = dash ?: return
        val b = box ?: return
        val design = design()
        val wantsMap = settings.mapFor(design, Navigator.active)
        v.design = design
        v.animate = settings.animate
        if (wantsMap && mapLayer == null) {
            // Telefon 3 boyutlu haritayı kaldırmazsa sade çizim
            mapLayer = runCatching<MapBackground> { MapLayer(b.context, design, { drive.waiting() }) { drive.street } }
                .recoverCatching { Log.e("NovayHiz", "3B harita açılamadı", it); RoadMapLayer(b.context, design, { drive.loaded }, { drive.street }) }
                .onFailure { Log.e("NovayHiz", "Harita açılamadı", it) }.getOrNull()
                ?.also { b.addView(it.view, 0, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)) }
            mapLayer?.setVisibleArea(visible)
            mapLayer?.setSigns(drive.signs)
            drive.place?.let { mapLayer?.onLocation(it) }
        } else if (!wantsMap) mapLayer?.let { b.removeView(it.view); it.close(); mapLayer = null }
        mapLayer?.setDesign(design, bright(design))
        mapLayer?.setRoute(Navigator.route, Navigator.active)
        val key = Traffic.clean(settings.trafficKey).takeIf { settings.traffic && mapLayer is MapLayer }
        mapLayer?.setLook(settings.look, key)
        v.traffic = key != null
        v.map = mapLayer != null
        drive.wide = mapLayer is RoadMapLayer
    }

    private val history = ArrayDeque<Float>()
    private var historyAt = 0L
    /** Saniyede bir hız kaydı: Siber ekranın grafiği. */
    private fun record() {
        val now = SystemClock.elapsedRealtime()
        if (!drive.hasFix || now - historyAt < 950) return
        historyAt = now; history += drive.speed.toFloat(); while (history.size > 120) history.removeFirst()
    }

    private fun publish() {
        record()
        isDaytime().let { if (it != daytime) { daytime = it; applySettings() } }
        val m = music.fill(
            DashModel(
                speed = if (drive.hasFix) drive.speed else 0, hasFix = drive.hasFix, limit = drive.limit.takeIf { drive.hasFix },
                tripMeters = drive.tripMeters, tripMinutes = drive.tripMinutes,
                clock = clock.format(Date()), needsPermission = !DriveTracker.hasPermission(context), tolerance = settings.tolerance, heading = drive.heading,
                history = history.toList(), day = daytime, nav = Navigator.state(),
                nextLimit = drive.nextLimit.takeIf { drive.hasFix }, bright = mapLayer != null && bright(design()), weather = weather.now
            )
        ).let { if (it.voice.isEmpty() && SystemClock.elapsedRealtime() < noticeUntil) it.copy(voice = notice) else it }
        dash?.model = m
        mapLayer?.refresh()
        roaming()
        onModel(m)
    }

    /** Sınır aşılınca bir kez bip. Hız düşmeden tekrar etmez, iki uyarı arası en az 30 sn. */
    private fun checkOverspeed() {
        val over = DashModel(speed = drive.speed, hasFix = true, limit = drive.limit, tolerance = settings.tolerance).over
        if (!over) { warned = false; return }
        val now = SystemClock.elapsedRealtime()
        if (!settings.warn || warned || (lastBeepAt > 0 && now - lastBeepAt < 30_000)) return
        warned = true
        lastBeepAt = now
        beep()
    }

    private fun beep() {
        runCatching {
            val t = tone ?: ToneGenerator(AudioManager.STREAM_MUSIC, 90).also { tone = it }
            t.startTone(ToneGenerator.TONE_PROP_BEEP2, 400)
        }
    }
}
