package com.novay.speed

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/** Telefonda açılınca: konum iznini ister ve Auto'da nasıl kullanılacağını yazar. */
class MainActivity : Activity() {
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (24 * resources.displayMetrics.density).toInt()
        status = TextView(this).apply { textSize = 16f; setTextColor(Color.parseColor("#FFB000")) }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(Color.BLACK)
            addView(TextView(context).apply {
                text = "Novay Hız"; textSize = 28f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            })
            addView(TextView(context).apply {
                text = "\nHız göstergesi Android Auto'da çalışır.\nArabaya bağlanınca uygulama listesinde \"Novay Hız\"ı aç.\n\nMüzik kontrolleri Novay Sound'a bağlıdır.\n"
                textSize = 16f; setTextColor(Color.LTGRAY); gravity = Gravity.CENTER
            })
            addView(status.apply { gravity = Gravity.CENTER })
        })
        if (!granted()) requestPermissions(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 1
        )
        update()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        update()
    }

    private fun granted() = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun update() {
        status.text = if (granted()) "✓ Konum izni verildi. Hazır." else "Konum izni gerekli: hız gösterilemez."
    }
}
