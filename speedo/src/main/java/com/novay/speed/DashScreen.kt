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
    private val host = DashHost(carContext, lifecycleScope) { m ->
        if (m.playing != shownPlaying) { shownPlaying = m.playing; invalidate() }
    }
    private var display: VirtualDisplay? = null
    private var presentation: Presentation? = null

    init { lifecycle.addObserver(this) }

    override fun onCreate(owner: LifecycleOwner) {
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(surface)
        host.start()
    }

    override fun onDestroy(owner: LifecycleOwner) {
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
        if (carContext.carAppApiLevel >= 2) b.setMapActionStrip(ActionStrip.Builder().addAction(button(R.drawable.ic_go) { screenManager.push(CarPlacesScreen(carContext)) }).addAction(button(R.drawable.ic_mic) { host.listen() }).addAction(Action.PAN).build())
        return b.build()
    }
}
