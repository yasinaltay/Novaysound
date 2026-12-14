package com.novay.sound.car

import android.Manifest
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Rect
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Looper
import android.os.SystemClock
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.novay.sound.R
import com.novay.sound.playback.PlaybackService
import com.novay.sound.util.CrashLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android Auto "Novay Hız" ekranı: GPS hızı, OpenStreetMap hız sınırı ve Novay Sound'da çalan.
 * Düğmeler (önceki / çal-durdur / sonraki / uyarı sesi) üstteki eylem şeridinde.
 */
class SpeedScreen(carContext: CarContext) : Screen(carContext), DefaultLifecycleObserver {
    private val renderer = SpeedRenderer()
    private val prefs = carContext.getSharedPreferences("speedo", Context.MODE_PRIVATE)
    private var warnSound = prefs.getBoolean("warn", true)

    private var location: LocationManager? = null
    private var lastFixAt = 0L
    private var lastLimitQuery: Location? = null
    private var lastLimitQueryAt = 0L
    private var limitInFlight = false
    private var limitFoundAt = 0L
    private var lastBeepAt = 0L
    private var beepedThisEpisode = false
    private var tone: ToneGenerator? = null

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var isPlaying = false

    private val surfaceCallback = object : SurfaceCallback {
        override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) = renderer.onSurfaceAvailable(surfaceContainer)
        override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) = renderer.onSurfaceDestroyed()
        override fun onVisibleAreaChanged(visibleArea: Rect) = renderer.onVisibleAreaChanged(visibleArea)
        override fun onStableAreaChanged(stableArea: Rect) {}
    }

    private val locationListener = LocationListener { onLocation(it) }

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refreshMedia()
    }

    init { lifecycle.addObserver(this) }

    /** Hassas ya da yaklaşık konum izni (yaklaşık izinde de GPS hızı gelir). */
    private fun hasPermission() = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        .any { ContextCompat.checkSelfPermission(carContext, it) == PackageManager.PERMISSION_GRANTED }

    override fun onCreate(owner: LifecycleOwner) {
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(surfaceCallback)
        renderer.model = renderer.model.copy(needsPermission = !hasPermission())
        startLocation()
        connectPlayer()
        // GPS 5 sn sinyal vermezse (tünel) eski hızı ekranda bırakma
        lifecycleScope.launch {
            while (true) {
                kotlinx.coroutines.delay(1_000)
                if (renderer.model.hasFix && SystemClock.elapsedRealtime() - lastFixAt > 5_000) {
                    renderer.model = renderer.model.copy(hasFix = false, speedKmh = 0)
                    beepedThisEpisode = false
                }
            }
        }
    }

    override fun onDestroy(owner: LifecycleOwner) {
        runCatching { location?.removeUpdates(locationListener) }
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        runCatching { tone?.release() }
        tone = null
    }

    // ---------------- Konum ----------------

    @SuppressLint("MissingPermission")
    private fun startLocation() {
        if (!hasPermission()) return
        val lm = carContext.getSystemService(LocationManager::class.java) ?: return
        location = lm
        runCatching {
            val provider = if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER) &&
                ContextCompat.checkSelfPermission(carContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            ) LocationManager.GPS_PROVIDER else LocationManager.FUSED_PROVIDER.takeIf { android.os.Build.VERSION.SDK_INT >= 31 } ?: LocationManager.NETWORK_PROVIDER
            lm.requestLocationUpdates(provider, 1_000L, 0f, locationListener, Looper.getMainLooper())
        }.onFailure { CrashLogger.log("Hız göstergesi: GPS başlatılamadı", it) }
        // Son bilinen konumla sınırı hemen sorgula
        runCatching { lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull()?.let { queryLimit(it) }
    }

    private fun onLocation(loc: Location) {
        lastFixAt = SystemClock.elapsedRealtime()
        val kmh = if (loc.hasSpeed()) (loc.speed * 3.6f) else 0f
        // Dururken GPS titremesi: 3 km/h altını 0 göster
        val shown = if (kmh < 3f) 0 else Math.round(kmh)
        var limit = renderer.model.limit
        // Sınır uzun süredir güncellenmediyse (yeni yolda bulunamadı) eskiyi gösterme
        if (limit != null && SystemClock.elapsedRealtime() - limitFoundAt > 90_000) limit = null
        renderer.model = renderer.model.copy(speedKmh = shown, hasFix = true, limit = limit, needsPermission = false)
        checkOverspeed()
        queryLimit(loc)
    }

    /** En fazla 10 sn'de bir ya da 150 m gidince hız sınırını sor. */
    private fun queryLimit(loc: Location) {
        if (limitInFlight) return
        val now = SystemClock.elapsedRealtime()
        val prev = lastLimitQuery
        val moved = prev == null || prev.distanceTo(loc) > 150f
        if (!moved && now - lastLimitQueryAt < 20_000) return
        if (prev != null && now - lastLimitQueryAt < 8_000) return
        limitInFlight = true
        lastLimitQuery = loc
        lastLimitQueryAt = now
        lifecycleScope.launch {
            val limit = withContext(Dispatchers.IO) {
                runCatching { SpeedLimits.fetch(loc.latitude, loc.longitude) }.getOrNull()
            }
            limitInFlight = false
            if (limit != null) {
                limitFoundAt = SystemClock.elapsedRealtime()
                renderer.model = renderer.model.copy(limit = limit)
                checkOverspeed()
            }
        }
    }

    private fun checkOverspeed() {
        val m = renderer.model
        if (!renderer.isOver(m)) { beepedThisEpisode = false; return }
        if (!warnSound || beepedThisEpisode) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastBeepAt < 30_000) return
        beepedThisEpisode = true
        lastBeepAt = now
        runCatching {
            val t = tone ?: ToneGenerator(AudioManager.STREAM_MUSIC, 90).also { tone = it }
            t.startTone(ToneGenerator.TONE_PROP_BEEP2, 400)
        }
    }

    // ---------------- Novay Sound ----------------

    private fun connectPlayer() {
        val token = SessionToken(carContext, ComponentName(carContext, PlaybackService::class.java))
        val f = MediaController.Builder(carContext, token).buildAsync()
        controllerFuture = f
        f.addListener({
            val c = runCatching { f.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(playerListener)
            refreshMedia()
        }, ContextCompat.getMainExecutor(carContext))
    }

    private fun refreshMedia() {
        val c = controller ?: return
        val item = c.currentMediaItem
        val isRadio = item?.mediaId?.contains("radio:") == true
        val meta = c.mediaMetadata
        val station = item?.mediaMetadata?.title?.toString().orEmpty()
        val title = meta.title?.toString()?.takeIf { it.isNotBlank() } ?: station
        val subtitle = if (isRadio) station.takeIf { it != title }.orEmpty()
            else (meta.artist ?: item?.mediaMetadata?.artist)?.toString().orEmpty()
        renderer.model = renderer.model.copy(
            mediaHeader = if (isRadio) "Novay · Radyo" else "Novay · Müzik",
            mediaTitle = if (item == null) "Çalan bir şey yok" else title,
            mediaSubtitle = subtitle
        )
        if (c.isPlaying != isPlaying) { isPlaying = c.isPlaying; invalidate() }
    }

    // ---------------- Şablon ----------------

    private fun icon(res: Int) = CarIcon.Builder(IconCompat.createWithResource(carContext, res)).build()

    override fun onGetTemplate(): Template {
        val strip = ActionStrip.Builder()
        if (!hasPermission()) {
            strip.addAction(
                Action.Builder().setTitle("İzin ver").setOnClickListener {
                    // Android 12+: hassas ve yaklaşık konum birlikte istenmeli, yoksa pencere hiç açılmaz
                    carContext.requestPermissions(
                        listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                    ) { _, _ ->
                        if (hasPermission()) {
                            renderer.model = renderer.model.copy(needsPermission = false)
                            startLocation()
                            invalidate()
                        }
                    }
                }.build()
            )
        } else {
            strip.addAction(Action.Builder().setIcon(icon(R.drawable.ic_w_prev)).setOnClickListener { controller?.seekToPrevious() }.build())
            strip.addAction(
                Action.Builder().setIcon(icon(if (isPlaying) R.drawable.ic_w_pause else R.drawable.ic_w_play))
                    .setOnClickListener { controller?.let { if (it.isPlaying) it.pause() else { it.prepare(); it.play() } } }.build()
            )
            strip.addAction(Action.Builder().setIcon(icon(R.drawable.ic_w_next)).setOnClickListener { controller?.seekToNext() }.build())
            strip.addAction(
                Action.Builder().setIcon(icon(if (warnSound) R.drawable.ic_bell_on else R.drawable.ic_bell_off))
                    .setOnClickListener {
                        warnSound = !warnSound
                        prefs.edit().putBoolean("warn", warnSound).apply()
                        invalidate()
                    }.build()
            )
        }
        return NavigationTemplate.Builder().setActionStrip(strip.build()).build()
    }
}
