package com.novay.speed

import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.ScreenManager
import androidx.car.app.Session
import androidx.car.app.SessionInfo
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Android Auto'da "Novay Hız" olarak görünen gösterge. */
class SpeedCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator =
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        else HostValidator.Builder(applicationContext).addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample).build()

    override fun onCreateSession(sessionInfo: SessionInfo): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen = DashScreen(carContext).also { open(intent, it) }

        /** Asistan ya da başka uygulama "şuraya git" deyince Auto adresi buraya verir. */
        override fun onNewIntent(intent: Intent) = open(intent, carContext.getCarService(ScreenManager::class.java).top)

        private fun open(intent: Intent, from: Screen) {
            if (intent.action != CarContext.ACTION_NAVIGATE) return
            when (val g = Geo.parse(intent.data?.toString())) {
                is Geo.Point -> Navigator.start(carContext, g.hit)
                // Sıraya konur: açılışta önce gösterge, üstüne sonuçlar gelsin
                is Geo.Query -> from.lifecycleScope.launch(Dispatchers.Main) { from.screenManager.push(CarResultsScreen(carContext, g.text)) }
                null -> {}
            }
        }
    }
}
