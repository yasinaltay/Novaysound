package com.novay.speed

import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.SessionInfo
import androidx.car.app.validation.HostValidator

/** Android Auto'da "Novay Hız" olarak görünen gösterge. */
class SpeedCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator =
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        else HostValidator.Builder(applicationContext).addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample).build()

    override fun onCreateSession(sessionInfo: SessionInfo): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen = DashScreen(carContext)

        /** Auto son kullanılan navigasyon olarak bizi seçerse adres buraya döner; yol tarifini biz veremeyiz. */
        override fun onNewIntent(intent: Intent) {
            if (intent.action == CarContext.ACTION_NAVIGATE)
                CarToast.makeText(carContext, "Önce Google Haritalar'ı bir kez aç, sonra tekrar dene", CarToast.LENGTH_LONG).show()
        }
    }
}
