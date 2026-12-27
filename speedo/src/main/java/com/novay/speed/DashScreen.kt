package com.novay.speed

import android.Manifest
import android.app.Presentation
import android.content.SharedPreferences
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import android.util.Log
import android.view.ViewGroup
import android.widget.FrameLayout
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
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Araba ekranı. Tasarım, Auto'nun verdiği yüzeye sanal ekran (VirtualDisplay) ile çizilir;
 * üstteki şeritte müzik düğmeleri ve ayarlar durur, şerit dokunulmayınca kaybolur.
 */
class DashScreen(carContext: CarContext) : Screen(carContext), DefaultLifecycleObserver {
    private val settings = Settings(carContext)
    private val music = MusicLink(carContext) { publish() }
    private val drive = DriveTracker(carContext, lifecycleScope, settings) { loc ->
        publish()
        checkOverspeed()
        mapLayer?.onLocation(loc)
    }

    private var display: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var root: FrameLayout? = null
    private var dash: DashView? = null
    private var mapLayer: MapLayer? = null
    private var visible: Rect? = null

    private var shownPlaying = false
    private var warned = false
    private var lastBeepAt = 0L
    private var tone: ToneGenerator? = null
    private val clock = SimpleDateFormat("HH:mm", Locale.GERMANY)

    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key != "trip") applySettings()
    }

    init { lifecycle.addObserver(this) }

    override fun onCreate(owner: LifecycleOwner) {
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(surface)
        settings.register(settingsListener)
        drive.start()
        lifecycleScope.launch {
            while (true) {
                drive.start()     // izin sonradan verilmiş olabilir
                music.connect()
                publish()
                delay(1_000)
            }
        }
    }

    override fun onDestroy(owner: LifecycleOwner) {
        settings.unregister(settingsListener)
        drive.stop()
        music.close()
        closeDisplay()
        runCatching { tone?.release() }
        tone = null
    }

    // ---------------- Yüzey ----------------

    private val surface = object : SurfaceCallback {
        override fun onSurfaceAvailable(container: SurfaceContainer) {
            closeDisplay()
            val s = container.surface ?: return
            if (container.width <= 0 || container.height <= 0) return
            runCatching {
                val d = carContext.getSystemService(DisplayManager::class.java)
                    .createVirtualDisplay("NovayHiz", container.width, container.height, container.dpi, s, 0)
                display = d
                val view = DashView(carContext, settings.design, live = true).also { dash = it }
                val box = FrameLayout(carContext).also { root = it }
                box.addView(view, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                presentation = Presentation(carContext, d.display).apply { setContentView(box); show() }
                view.setVisibleArea(visible)
                applySettings()
                publish()
            }.onFailure { Log.e("NovayHiz", "Araba ekranı açılamadı", it); closeDisplay() }
        }

        override fun onVisibleAreaChanged(visibleArea: Rect) {
            visible = Rect(visibleArea)
            dash?.setVisibleArea(visible)
            mapLayer?.setVisibleArea(visible)
        }

        override fun onSurfaceDestroyed(container: SurfaceContainer) = closeDisplay()

        override fun onClick(x: Float, y: Float) { dash?.hit(x, y)?.let(music::tap) }
    }

    private fun closeDisplay() {
        mapLayer?.close(); mapLayer = null
        runCatching { presentation?.dismiss() }
        presentation = null; root = null; dash = null
        runCatching { display?.release() }
        display = null
    }

    private fun applySettings() {
        val v = dash ?: return
        val box = root ?: return
        v.design = settings.design
        v.animate = settings.animate
        if (settings.map && mapLayer == null) {
            mapLayer = runCatching { MapLayer(presentation?.context ?: carContext, settings.design) }
                .onFailure { Log.e("NovayHiz", "Harita açılamadı", it) }.getOrNull()
                ?.also { box.addView(it.view, 0, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)) }
            mapLayer?.setVisibleArea(visible)
        } else if (!settings.map) mapLayer?.let { box.removeView(it.view); it.close(); mapLayer = null }
        mapLayer?.setDesign(settings.design)
        v.map = mapLayer != null
    }

    // ---------------- Bilgiler ----------------

    private fun publish() {
        val m = music.fill(
            DashModel(
                speed = if (drive.hasFix) drive.speed else 0, hasFix = drive.hasFix, limit = drive.limit.takeIf { drive.hasFix },
                tripMeters = drive.tripMeters, tripMinutes = drive.tripMinutes,
                clock = clock.format(Date()), needsPermission = !DriveTracker.hasPermission(carContext)
            )
        )
        dash?.model = m
        if (m.playing != shownPlaying) { shownPlaying = m.playing; invalidate() }
    }

    /** Sınır aşılınca bir kez bip. Hız düşmeden tekrar etmez, iki uyarı arası en az 30 sn. */
    private fun checkOverspeed() {
        val over = DashModel(speed = drive.speed, hasFix = true, limit = drive.limit).over
        if (!over) { warned = false; return }
        val now = SystemClock.elapsedRealtime()
        if (!settings.warn || warned || (lastBeepAt > 0 && now - lastBeepAt < 30_000)) return
        warned = true
        lastBeepAt = now
        runCatching {
            val t = tone ?: ToneGenerator(AudioManager.STREAM_MUSIC, 90).also { tone = it }
            t.startTone(ToneGenerator.TONE_PROP_BEEP2, 400)
        }
    }

    // ---------------- Şablon ----------------

    private fun button(icon: Int, onClick: () -> Unit) = Action.Builder()
        .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, icon)).build())
        .setOnClickListener(onClick).build()

    override fun onGetTemplate(): Template {
        val strip = ActionStrip.Builder()
        if (!DriveTracker.hasPermission(carContext)) {
            strip.addAction(Action.Builder().setTitle("İzin ver").setOnClickListener {
                // Android 12+: hassas ve yaklaşık konum birlikte istenmeli, yoksa pencere açılmaz
                carContext.requestPermissions(
                    listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                ) { _, _ -> drive.start(); publish(); invalidate() }
            }.build())
        } else {
            strip.addAction(button(R.drawable.ic_w_prev) { music.tap(Tap.PREV) })
            strip.addAction(button(if (shownPlaying) R.drawable.ic_w_pause else R.drawable.ic_w_play) { music.tap(Tap.PLAY) })
            strip.addAction(button(R.drawable.ic_w_next) { music.tap(Tap.NEXT) })
            strip.addAction(button(R.drawable.ic_settings) { screenManager.push(CarSettingsScreen(carContext)) })
        }
        val b = NavigationTemplate.Builder().setActionStrip(strip.build())
        // Auto, PAN düğmesi olmadan ekrandaki dokunuşları uygulamaya iletmiyor
        if (carContext.carAppApiLevel >= 2) b.setMapActionStrip(ActionStrip.Builder().addAction(Action.PAN).build())
        return b.build()
    }
}
