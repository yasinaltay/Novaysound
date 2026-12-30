package com.novay.speed

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings as SystemSettings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Telefon ekranı: konum izni, tasarım seçimi ve ayarlar. */
class MainActivity : Activity() {
    private lateinit var settings: Settings
    private lateinit var status: TextView
    private lateinit var allow: Button
    private val cards = LinkedHashMap<Design, Pair<View, TextView>>()
    private lateinit var trips: LinearLayout
    private var asked = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#0D0A12")); setPadding(dp(16), dp(16), dp(16), dp(24)); addView(page) }
        ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(b.left + dp(16), b.top + dp(16), b.right + dp(16), b.bottom + dp(24))
            insets
        }

        page.addView(text("Novay Hız", 28f, Color.WHITE, true))
        page.addView(text("Arabaya bağlanınca Android Auto'nun uygulama listesinden Novay Hız'ı aç.", 15f, SOFT))
        status = text("", 15f, SOFT)
        page.addView(status, margins(top = 12))
        allow = Button(this).apply {
            isAllCaps = false; text = "Konum izni ver"; setOnClickListener { askPermission() } }
        page.addView(allow, margins(top = 4))

        page.addView(Button(this).apply {
            isAllCaps = false
            text = "Göstergeyi telefonda aç"
            setOnClickListener { startActivity(Intent(this@MainActivity, DriveActivity::class.java)) }
        }, margins(top = 8))

        page.addView(text("Tasarım", 20f, Color.WHITE, true), margins(top = 20))
        Design.entries.forEach { page.addView(card(it), margins(top = 12)) }

        page.addView(text("Ayarlar", 20f, Color.WHITE, true), margins(top = 28))
        page.addView(switch("Arkada harita", settings.map) { settings.map = it })
        page.addView(text("En iyi Gündüz, Gece yolu ve Sade büyük rakam tasarımlarında görünür. Tam harita tasarımında hep açıktır. Yollar internetten iner, telefonda saklanır.", 13f, SOFT))
        page.addView(switch("Hız uyarı sesi", settings.warn) { settings.warn = it })
        page.addView(Button(this).apply {
            isAllCaps = false
            fun show() { text = "Uyarı payı: sınırın ${settings.tolerance} km/h üstü" }
            show()
            setOnClickListener { settings.nextTolerance(); show() }
        })
        page.addView(switch("Gündüz açık renge geç", settings.autoDay) { settings.autoDay = it })
        page.addView(text("Güneş batınca seçtiğin tasarıma döner.", 13f, SOFT))
        page.addView(switch("Hareketli çizgiler", settings.animate) { settings.animate = it })

        page.addView(text("Son yolculuklar", 20f, Color.WHITE, true), margins(top = 28))
        trips = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(trips)

        page.addView(text("Sesli komut", 20f, Color.WHITE, true), margins(top = 28))
        page.addView(
            text(
                "\"Hey Müzik\" Novay Hız açıkken de çalışır. Novay Sound'da Ayarlar > Sesli komut bölümünden aç, " +
                    "\"Ne zaman dinlesin\" için \"Android Auto'ya bağlıyken\" ya da \"Her zaman\" seç ve Novay Sound'u telefonda bir kez aç. " +
                    "Arabada mikrofon düğmesine basıp doğrudan komut da söyleyebilirsin.", 14f, SOFT
            )
        )

        page.addView(
            text(
                "Hız GPS'ten gelir, arabanın kendi göstergesi esastır. Hız sınırları ve harita OpenStreetMap verisidir " +
                    "(© OpenStreetMap katkıcıları), eksik ya da eski olabilir; yoldaki levha geçerlidir.\n\n" +
                    "Altayweb · Sürüm ${BuildConfig.VERSION_NAME}", 13f, SOFT
            ), margins(top = 28)
        )
        setContentView(scroll)
        mark()
    }

    override fun onResume() { super.onResume(); updateStatus(); showTrips() }

    // ---------------- Yolculuklar ----------------

    private fun showTrips() {
        trips.removeAllViews()
        val all = (listOfNotNull(TripMeter.peek(settings.trip)) + settings.trips).take(10)
        if (all.isEmpty()) { trips.addView(text("Henüz yolculuk yok. 500 metreden uzun yolculuklar burada listelenir, gittiğin yerler kaydedilmez.", 14f, SOFT)); return }
        val day = SimpleDateFormat("d MMM HH:mm", Locale("tr"))
        all.forEach { t ->
            trips.addView(text("${day.format(Date(t.start))} · ${Format.km(t.meters)} · ${Format.minutes(t.minutes)}", 15f, Color.WHITE, true), margins(top = 10))
            trips.addView(text("Ortalama ${t.average} km/h · En yüksek ${t.max} km/h", 14f, SOFT))
        }
        trips.addView(Button(this).apply {
            isAllCaps = false
            text = "Geçmişi sil"
            setOnClickListener { settings.trips = emptyList(); settings.trip = null; showTrips() }
        }, margins(top = 8))
    }

    // ---------------- Tasarım kartları ----------------

    private fun card(d: Design): View {
        val preview = DashView(this, d, live = false).apply { model = SAMPLE }
        // Araba ekranı oranında (yaklaşık 16:9)
        val frame = object : FrameLayout(this) {
            override fun onMeasure(w: Int, h: Int) {
                val width = MeasureSpec.getSize(w)
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(width * 210 / 380, MeasureSpec.EXACTLY))
            }
        }.apply { setPadding(dp(3), dp(3), dp(3), dp(3)); addView(preview, MATCH_PARENT, MATCH_PARENT) }
        val name = text(d.title, 15f, Color.WHITE, true)
        cards[d] = frame to name
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true; isFocusable = true
            setOnClickListener { settings.design = d; mark() }
            addView(frame, MATCH_PARENT, WRAP_CONTENT)
            addView(name, margins(top = 6))
        }
    }

    private fun mark() = cards.forEach { (d, v) ->
        val on = d == settings.design
        v.first.background = GradientDrawable().apply {
            setColor(Color.BLACK)
            setStroke(dp(3), if (on) Color.parseColor("#FF7A45") else Color.parseColor("#2A2233"))
        }
        v.second.text = if (on) "${d.title} · Seçili" else d.title
        (v.first.parent as? View)?.isSelected = on
    }

    // ---------------- İzin ----------------

    private fun askPermission() {
        // İki kez reddedilince Android pencereyi bir daha açmıyor: uygulama ayarlarına götür
        if (asked && !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)) {
            startActivity(Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            return
        }
        requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        asked = true
        updateStatus()
    }

    private fun updateStatus() {
        val ok = DriveTracker.hasPermission(this)
        status.text = if (ok) "Konum izni verildi, hazır." else "Hızı gösterebilmek için konum izni gerekli."
        status.setTextColor(Color.parseColor(if (ok) "#7DD3A0" else "#FFB37A"))
        allow.visibility = if (ok) View.GONE else View.VISIBLE
    }

    // ---------------- Yardımcılar ----------------

    private fun margins(top: Int) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(top) }

    private fun text(s: String, size: Float, color: Int, strong: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); setLineSpacing(0f, 1.15f)
        if (strong) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    @Suppress("UseSwitchCompatOrMaterialCode")
    private fun switch(title: String, on: Boolean, enabled: Boolean = true, set: (Boolean) -> Unit) = Switch(this).apply {
        text = title; textSize = 16f; isChecked = on; isEnabled = enabled
        setTextColor(if (enabled) Color.WHITE else SOFT)
        gravity = Gravity.CENTER_VERTICAL
        minHeight = dp(52)
        setOnCheckedChangeListener { _, v -> set(v) }
    }

    companion object {
        private val SOFT = Color.parseColor("#B8B2C2")
        val SAMPLE = DashModel(
            speed = 86, hasFix = true, limit = 100, title = "Şarkı adı", subtitle = "Sanatçı", playing = true,
            positionMs = 64_000, durationMs = 265_000, tripMeters = 9_800.0, tripMinutes = 52, clock = "21:10"
        )
    }
}
