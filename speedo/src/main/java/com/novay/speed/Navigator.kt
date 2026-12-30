package com.novay.speed

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.roundToInt

/** Ekrandaki yol tarifi şeridi. [note] doluysa dönüş yerine o yazar. */
data class NavState(
    val note: String = "", val turn: Turn = Turn.STRAIGHT, val exit: Int = 0, val distance: String = "", val street: String = "",
    val then: Turn? = null, val time: String = "", val rest: String = "", val muted: Boolean = false
)

/**
 * Yol tarifi. Telefon ekranı ve araba ekranı aynı rotayı gösterir. Yalnız ana iş parçacığından kullanılır.
 * Rota açılan göstergenin verdiği konumla ilerler.
 */
@SuppressLint("StaticFieldLeak") // yalnız uygulama context'i tutulur
object Navigator {
    private const val WAIT_GPS_MS = 6_000L
    private const val REROUTE_MS = 12_000L

    private val scope = MainScope()
    private val listeners = CopyOnWriteArraySet<() -> Unit>()
    private var app: Context? = null
    private var target: Hit? = null
    private var follower: RouteFollower? = null
    private var job: Job? = null
    private var note = ""
    private var startedAt = 0L
    private var nextTryAt = 0L
    private var tries = 0
    private var strayed = 0
    private var arrivedAt = 0L
    private var fix: Location? = null
    private var fixAt = 0L
    private var said = HashSet<Pair<Int, Int>>()
    private var voice: Speaker? = null

    val lastPlace: Location? get() = fix
    val active get() = target != null
    val route: Route? get() = follower?.route
    val goal: Hit? get() = target
    val metersLeft get() = follower?.left ?: 0.0
    val secondsLeft get() = follower?.let { it.route.secondsLeft(it.at) } ?: 0.0
    val nextStep: Pair<Step, Double>? get() = follower?.let { f -> f.next().first?.let { it to it.at - f.at } }

    /** Yol tarifi başlayınca, rota değişince ve bitince çağrılır. */
    fun listen(l: () -> Unit) { listeners += l }
    fun unlisten(l: () -> Unit) { listeners -= l }
    private fun changed() = listeners.forEach { it() }

    fun start(context: Context, to: Hit) {
        stop()
        app = context.applicationContext; target = to
        startedAt = SystemClock.elapsedRealtime()
        note = "Rota hesaplanıyor"
        if (!Settings(context).mute) voice = Speaker(context.applicationContext)
        changed()
    }

    fun stop() {
        job?.cancel(); job = null
        voice?.close(); voice = null
        val was = active
        target = null; follower = null; note = ""; nextTryAt = 0; tries = 0; strayed = 0; arrivedAt = 0; said.clear(); askedFrom = null
        if (was) changed()
    }

    fun toggleMute() {
        val c = app ?: return; val s = Settings(c)
        s.mute = !s.mute
        if (s.mute) { voice?.close(); voice = null } else voice = Speaker(c)
        changed()
    }

    /** Saniyede bir. [place]: GPS yoksa bilinen yaklaşık yer. */
    fun tick(place: Location?) {
        if (target == null) return
        val now = SystemClock.elapsedRealtime()
        if (arrivedAt > 0) { if (now - arrivedAt > 15_000) stop(); return }
        // Gösterge uzun süre kapalı kaldıysa eski yol tarifi geri gelmesin
        if (fixAt > startedAt && now - fixAt > 2 * 3_600_000L) { stop(); return }
        if (follower != null || job?.isActive == true || now < nextTryAt) return
        val gps = fix?.takeIf { now - fixAt < 5_000 }
        val from = gps ?: place?.takeIf { now - startedAt > WAIT_GPS_MS } ?: run { note = "Konum bekleniyor"; return }
        load(from, gps != null)
    }

    private fun load(from: Location, gps: Boolean) {
        val to = target ?: return
        askedFrom = from
        if (tries == 0) note = "Rota hesaplanıyor"
        nextTryAt = SystemClock.elapsedRealtime() + REROUTE_MS
        val heading = if (gps && from.hasBearing() && from.speed > 3f) from.bearing else null
        job = scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { RouteService.route(from.latitude, from.longitude, heading, to) } }
            if (target !== to) return@launch
            r.onSuccess {
                val first = follower == null
                use(it); tries = 0
                Log.i("NovayHiz", "Rota: ${it.length.roundToInt()} m, ${it.steps.size} dönüş")
                follower?.update(from.latitude, from.longitude)
                if (first) voice?.say("Rota hazır, ${Format.minutes((it.secondsLeft(0.0) / 60).roundToInt()).replace("dk", "dakika").replace("sa", "saat")}") 
                changed()
            }.onFailure {
                Log.w("NovayHiz", "Rota alınamadı", it)
                tries++
                // Sunucu yoğunsa üstüne gitme: 12 sn, 24 sn, 48 sn, en fazla 2 dk
                nextTryAt = SystemClock.elapsedRealtime() + minOf(120_000L, REROUTE_MS shl (tries - 1).coerceAtMost(4))
                // Eldeki rota varken yenisi gelmezse eskisi ekranda kalsın
                if (follower != null) note = ""
                else if (it is RouteService.Refused) { note = it.message.orEmpty(); nextTryAt = Long.MAX_VALUE }
                else note = "Rota alınamadı, yeniden deneniyor"
                changed()
            }
        }
    }

    internal fun use(r: Route) { follower = RouteFollower(r); strayed = 0; said.clear(); note = "" }

    /** Yeni GPS konumu. Rotadaysa oku rotanın üstüne oturtan konumu döndürür. */
    fun onFix(loc: Location): Location? {
        fix = loc; fixAt = SystemClock.elapsedRealtime()
        val f = follower ?: return null
        if (arrivedAt > 0) return null
        val before = f.at
        f.update(loc.latitude, loc.longitude)
        val slack = 40.0 + if (loc.hasAccuracy()) loc.accuracy.coerceAtMost(40f).toDouble() else 0.0
        val lost = f.off > slack || (loc.speed > 4f && f.at < before - 8)
        strayed = if (lost) strayed + 1 else 0
        if (f.left < 35 && f.off < 60) {
            arrivedAt = fixAt; note = "Hedefe vardın"; voice?.say("Hedefe vardın"); changed(); return null
        }
        if (strayed >= 4 && job?.isActive != true && fixAt >= nextTryAt && movedOn(loc)) { strayed = 0; load(loc, true) }
        if (f.off <= slack) speak(f, loc.speed)
        return if (f.off < 25) Location(loc).apply { latitude = f.lat; longitude = f.lon } else null
    }

    private var askedFrom: Location? = null
    /** Otoparkta dururken aynı rota tekrar tekrar sorulmasın: son sorulan yerden en az 60 m uzaklaşmış olmalı. */
    internal fun movedOn(l: Location) = askedFrom?.let { Route.meters(it.latitude, it.longitude, l.latitude, l.longitude) > 60 } ?: true

    /** Dönüş önce uzaktan, sonra hemen önce söylenir. Hız arttıkça daha erken. */
    private fun speak(f: RouteFollower, speed: Float) {
        val (s, then) = f.next(); if (s == null) return
        val d = s.at - f.at; val i = f.route.steps.indexOf(s)
        val near = (speed * 6.0).coerceIn(35.0, 220.0)
        val far = if (speed > 22) 1_000.0 else if (speed > 13) 500.0 else 250.0
        if (d <= near && said.add(i to 1)) {
            said.add(i to 0)
            val more = then?.takeIf { it.at - s.at < 120 && it.turn != Turn.ARRIVE }?.let { ", ardından ${it.words}" }.orEmpty()
            voice?.say(if (s.turn == Turn.ARRIVE) "Hedefin az ileride" else s.words.replaceFirstChar { it.titlecase(Locale("tr")) } + more)
        } else if (d <= far && d > near * 1.6 && said.add(i to 0)) {
            val name = if (s.street.isNotBlank() && s.turn != Turn.ARRIVE) ", ${s.street}" else ""
            voice?.say("${spoken(d)} sonra ${s.words}$name")
        }
    }

    internal fun spoken(d: Double): String =
        if (d >= 950) "${(d / 1000).roundToInt().coerceAtLeast(1)} kilometre" else "${((d / 50).roundToInt() * 50).coerceAtLeast(50)} metre"

    private val clock = SimpleDateFormat("HH:mm", Locale.GERMANY)

    fun state(): NavState? {
        if (target == null) return null
        val muted = app?.let { Settings(it).mute } ?: false
        val f = follower
        if (f == null || note.isNotEmpty()) return NavState(note = note, street = target!!.name, muted = muted)
        val (s, then) = f.next(); val d = (s?.at ?: f.route.length) - f.at
        val sec = f.route.secondsLeft(f.at)
        return NavState(
            turn = s?.turn ?: Turn.ARRIVE, exit = s?.exit ?: 0, distance = near(d), street = s?.street?.ifBlank { s.words.replaceFirstChar { it.titlecase(Locale("tr")) } } ?: target!!.name,
            then = then?.takeIf { s != null && it.at - s.at < 300 }?.turn, time = Format.minutes((sec / 60).roundToInt().coerceAtLeast(1)),
            rest = "${near(f.left)} · ${clock.format(Date(System.currentTimeMillis() + (sec * 1000).toLong()))}", muted = muted
        )
    }

    /** Ekrandaki mesafe: yakında 10, uzakta 50 metreye yuvarlanır. */
    internal fun near(d: Double): String = when {
        d < 200 -> "${((d / 10).roundToInt() * 10).coerceAtLeast(10)} m"
        d < 950 -> "${(d / 50).roundToInt() * 50} m"
        d < 9_950 -> String.format(Locale.GERMANY, "%.1f km", d / 1000)
        else -> "${(d / 1000).roundToInt()} km"
    }

    /** Türkçe yönlendirme sesi. Konuşurken müzik kısılır. */
    private class Speaker(context: Context) {
        private val audio = context.getSystemService(AudioManager::class.java)
        private val main = Handler(Looper.getMainLooper())
        private val kind = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(kind).build()
        private var ready = false
        private var closed = false
        private var waiting: String? = null
        private var count = 0
        private lateinit var tts: TextToSpeech

        init {
            tts = TextToSpeech(context) { status -> main.post { opened(status) } }
        }

        private fun opened(status: Int) {
            if (closed || status != TextToSpeech.SUCCESS) return
            val ok = runCatching { tts.setLanguage(Locale("tr", "TR")) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false)
            if (!ok) { Log.w("NovayHiz", "Telefonda Türkçe ses yok"); return }
            tts.setAudioAttributes(kind)
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { main.post { if (id == count.toString()) audio?.abandonAudioFocusRequest(focus) } }
                @Deprecated("Deprecated in Java") override fun onError(id: String?) = onDone(id)
            })
            ready = true
            waiting?.let { say(it) }; waiting = null
        }

        fun say(s: String) {
            if (closed) return
            if (!ready) { waiting = s; return }
            count++
            audio?.requestAudioFocus(focus)
            if (tts.speak(s, TextToSpeech.QUEUE_FLUSH, Bundle(), count.toString()) != TextToSpeech.SUCCESS) audio?.abandonAudioFocusRequest(focus)
        }

        fun close() { closed = true; runCatching { tts.stop(); tts.shutdown() }; audio?.abandonAudioFocusRequest(focus) }
    }
}
