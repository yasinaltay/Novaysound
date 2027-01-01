package com.novay.speed

import android.Manifest
import android.app.Presentation
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.util.Log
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
import androidx.car.app.model.DateTimeWithZone
import androidx.car.app.model.Distance
import androidx.car.app.navigation.NavigationManager
import androidx.car.app.navigation.NavigationManagerCallback
import androidx.car.app.navigation.model.Destination
import androidx.car.app.navigation.model.Maneuver
import androidx.car.app.navigation.model.TravelEstimate
import androidx.car.app.navigation.model.Trip
import java.util.TimeZone
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope

/**
 * Araba ekranı. Tasarım, Auto'nun verdiği yüzeye sanal ekran (VirtualDisplay) ile çizilir;
 * üstteki şeritte müzik düğmeleri ve ayarlar durur, şerit dokunulmayınca kaybolur.
 */
class DashScreen(carContext: CarContext) : Screen(carContext), DefaultLifecycleObserver {
    private var shownPlaying = false
    private val host = DashHost(carContext, lifecycleScope, { screenManager.push(CarPlacesScreen(carContext)) }) { m ->
        if (m.playing != shownPlaying) { shownPlaying = m.playing; invalidate() }
        report()
    }
    private var guiding = false
    private var reported: NavState? = null

    /** Auto'ya yol tarifinin başladığını ve bittiğini bildirir: arabanın kendi göstergesi de dönüşü gösterebilir. */
    private val guide: () -> Unit = {
        if (Navigator.active != guiding) runCatching {
            val n = carContext.getCarService(NavigationManager::class.java)
            guiding = Navigator.active; reported = null
            if (guiding) n.navigationStarted() else n.navigationEnded()
        }.onFailure { Log.w("NovayHiz", "Auto'ya bildirilemedi", it) }
    }

    private fun report() {
        if (!guiding) return
        val s = Navigator.state()?.takeIf { it.note.isEmpty() && it != reported } ?: return
        val (step, meters) = Navigator.nextStep ?: return
        reported = s
        runCatching {
            fun distance(d: Double) = if (d < 1_000) Distance.create(d, Distance.UNIT_METERS) else Distance.create(d / 1_000, Distance.UNIT_KILOMETERS)
            fun estimate(d: Double, sec: Double) = TravelEstimate.Builder(distance(d), DateTimeWithZone.create(System.currentTimeMillis() + (sec * 1_000).toLong(), TimeZone.getDefault())).setRemainingTimeSeconds(sec.toLong()).build()
            val total = Navigator.secondsLeft; val left = Navigator.metersLeft
            carContext.getCarService(NavigationManager::class.java).updateTrip(
                Trip.Builder().addStep(androidx.car.app.navigation.model.Step.Builder(step.words).setManeuver(Maneuver.Builder(maneuver(step.turn)).build()).setRoad(step.street.ifBlank { step.words }).build(), estimate(meters, if (left > 0) total * meters / left else 0.0))
                    .addDestination(Destination.Builder().setName(Navigator.goal?.name ?: "Hedef").build(), estimate(left, total)).build()
            )
        }.onFailure { Log.w("NovayHiz", "Dönüş Auto'ya bildirilemedi", it) }
    }

    private fun maneuver(t: Turn) = when (t) {
        Turn.STRAIGHT -> Maneuver.TYPE_STRAIGHT; Turn.LEFT -> Maneuver.TYPE_TURN_NORMAL_LEFT; Turn.RIGHT -> Maneuver.TYPE_TURN_NORMAL_RIGHT
        Turn.SLIGHT_LEFT -> Maneuver.TYPE_TURN_SLIGHT_LEFT; Turn.SLIGHT_RIGHT -> Maneuver.TYPE_TURN_SLIGHT_RIGHT
        Turn.SHARP_LEFT -> Maneuver.TYPE_TURN_SHARP_LEFT; Turn.SHARP_RIGHT -> Maneuver.TYPE_TURN_SHARP_RIGHT; Turn.UTURN -> Maneuver.TYPE_U_TURN_LEFT
        Turn.KEEP_LEFT -> Maneuver.TYPE_KEEP_LEFT; Turn.KEEP_RIGHT -> Maneuver.TYPE_KEEP_RIGHT; Turn.EXIT_LEFT -> Maneuver.TYPE_OFF_RAMP_NORMAL_LEFT; Turn.EXIT_RIGHT -> Maneuver.TYPE_OFF_RAMP_NORMAL_RIGHT
        Turn.MERGE -> Maneuver.TYPE_MERGE_SIDE_UNSPECIFIED; Turn.ROUNDABOUT -> Maneuver.TYPE_ROUNDABOUT_ENTER_CCW; Turn.FERRY -> Maneuver.TYPE_FERRY_BOAT; Turn.ARRIVE -> Maneuver.TYPE_DESTINATION
    }
    private var display: VirtualDisplay? = null
    private var presentation: Presentation? = null

    init { lifecycle.addObserver(this) }

    override fun onCreate(owner: LifecycleOwner) {
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(surface)
        host.start()
        carContext.getCarService(NavigationManager::class.java).setNavigationManagerCallback(object : NavigationManagerCallback {
            override fun onStopNavigation() = Navigator.stop()
        })
        Navigator.listen(guide); guide()
    }

    override fun onDestroy(owner: LifecycleOwner) {
        Navigator.unlisten(guide)
        if (guiding) { guiding = false; runCatching { carContext.getCarService(NavigationManager::class.java).navigationEnded() } }
        host.park()
        host.stop()
        closeDisplay()
    }

    private val surface = object : SurfaceCallback {
        override fun onSurfaceAvailable(container: SurfaceContainer) {
            closeDisplay()
            val s = container.surface ?: return
            if (container.width <= 0 || container.height <= 0) return
            runCatching {
                val d = carContext.getSystemService(DisplayManager::class.java)
                    .createVirtualDisplay("NovayHiz", container.width, container.height, container.dpi, s, 0)
                display = d
                presentation = Presentation(carContext, d.display).apply { setContentView(host.attach(context)); show() }
            }.onFailure { Log.e("NovayHiz", "Araba ekranı açılamadı", it); closeDisplay() }
        }

        override fun onVisibleAreaChanged(visibleArea: Rect) = host.setVisibleArea(visibleArea)
        override fun onSurfaceDestroyed(container: SurfaceContainer) = closeDisplay()
        override fun onClick(x: Float, y: Float) { host.tapAt(x, y) }
        override fun onScroll(distanceX: Float, distanceY: Float) = host.pan(distanceX, distanceY)
        override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) = host.zoom(scaleFactor, focusX, focusY)
    }

    private fun closeDisplay() {
        host.detach()
        runCatching { presentation?.dismiss() }
        presentation = null
        runCatching { display?.release() }
        display = null
    }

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
                ) { _, _ -> host.onPermission(); invalidate() }
            }.build())
        } else {
            strip.addAction(button(R.drawable.ic_w_prev) { host.tap(Tap.PREV) })
            strip.addAction(button(if (shownPlaying) R.drawable.ic_w_pause else R.drawable.ic_w_play) { host.tap(Tap.PLAY) })
            strip.addAction(button(R.drawable.ic_w_next) { host.tap(Tap.NEXT) })
            strip.addAction(button(R.drawable.ic_settings) { screenManager.push(CarSettingsScreen(carContext)) })
        }
        val b = NavigationTemplate.Builder().setActionStrip(strip.build())
        // Adrese git ve mikrofon düğmeleri. Auto, PAN düğmesi olmadan ekrandaki dokunuşları uygulamaya iletmiyor
        if (carContext.carAppApiLevel >= 2) b.setMapActionStrip(ActionStrip.Builder().addAction(button(R.drawable.ic_s_search) { screenManager.push(CarPlacesScreen(carContext)) }).addAction(button(R.drawable.ic_mic) { host.listen() }).addAction(Action.PAN).build())
        return b.build()
    }
}
