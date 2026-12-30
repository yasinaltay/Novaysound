package com.novay.speed

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.provider.Settings as SystemSettings
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.annotation.SuppressLint
import android.location.LocationManager
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Telefon uygulaması: Ana sayfa, Tasarımlar, Yolculuklar, Ayarlar. */
class MainActivity : Activity() {
    enum class Tab(val title: String, val icon: Int) {
        HOME("Ana sayfa", R.drawable.ic_tab_home),
        DESIGNS("Tasarımlar", R.drawable.ic_tab_design),
        TRIPS("Yolculuklar", R.drawable.ic_tab_trip),
        SETTINGS("Ayarlar", R.drawable.ic_settings)
    }

    private lateinit var settings: Settings
    private lateinit var scroll: ScrollView
    private lateinit var page: LinearLayout
    private val tabs = LinkedHashMap<Tab, LinearLayout>()
    var tab = Tab.HOME
        private set
    private var asked = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        mapped = savedInstanceState?.getBoolean("mapped") ?: settings.design.group.map
        asked = savedInstanceState?.getBoolean("asked") ?: false
        typed = savedInstanceState?.getString("typed").orEmpty()
        page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(24)) }
        scroll = ScrollView(this).apply { isFillViewport = true; addView(page) }
        val bar = LinearLayout(this).apply { setBackgroundColor(CARD) }
        Tab.entries.forEach { t ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(0, dp(9), 0, dp(9))
                isClickable = true; isFocusable = true; background = ripple(null)
                setOnClickListener { open(t) }
                addView(ImageView(context).apply { setImageResource(t.icon) }, dp(24), dp(24))
                addView(text(t.title, 12f, SOFT).apply { gravity = Gravity.CENTER; setSingleLine() }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            }
            tabs[t] = item
            bar.addView(item, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(BACK)
            addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(bar, MATCH_PARENT, WRAP_CONTENT)
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(b.left, b.top, b.right, 0)
            bar.setPadding(0, 0, 0, b.bottom)
            WindowInsetsCompat.CONSUMED
        }
        setContentView(root)
        tab = Tab.entries.getOrElse(savedInstanceState?.getInt("tab") ?: 0) { Tab.HOME }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("typed", typed); out.putInt("tab", tab.ordinal); out.putBoolean("asked", asked); out.putBoolean("mapped", mapped)
    }

    override fun onResume() { super.onResume(); render() }

    fun open(t: Tab) { tab = t; render(); scroll.scrollTo(0, 0) }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        @Suppress("DEPRECATION")
        if (tab != Tab.HOME) open(Tab.HOME) else super.onBackPressed()
    }

    private fun render() {
        tabs.forEach { (t, v) ->
            val color = if (t == tab) ACCENT else SOFT
            (v.getChildAt(0) as ImageView).setColorFilter(color)
            (v.getChildAt(1) as TextView).setTextColor(color)
            v.isSelected = t == tab
        }
        page.removeAllViews()
        when (tab) { Tab.HOME -> home(); Tab.DESIGNS -> designs(); Tab.TRIPS -> trips(); Tab.SETTINGS -> options() }
    }

    // ---------------- Ana sayfa ----------------

    private fun home() {
        page.addView(text("Novay Hız", 28f, Color.WHITE, true))
        if (!DriveTracker.hasPermission(this)) page.addView(card {
            addView(text("Konum izni gerekli", 17f, Color.WHITE, true))
            addView(text("Hız GPS'ten gelir. İzin vermeden gösterge çalışmaz.", 14f, SOFT))
            addView(button("Konum izni ver", true) { askPermission() }, margins(12))
        }, margins(16))

        val d = settings.design
        page.addView(preview(d), margins(16))
        page.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(text(d.title, 17f, Color.WHITE, true), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(link("Değiştir") { open(Tab.DESIGNS) })
        }, margins(8))
        page.addView(button("Göstergeyi telefonda aç", true) { startActivity(Intent(this, DriveActivity::class.java)) }, margins(12))

        page.addView(directions(), margins(16))

        val last = allTrips().firstOrNull()
        page.addView(card {
            addView(text("Son yolculuk", 14f, SOFT))
            if (last == null) addView(text("Henüz yolculuk yok", 17f, Color.WHITE, true))
            else {
                addView(text("${Format.km(last.meters)} · ${Format.minutes(last.minutes)}", 22f, Color.WHITE, true))
                addView(text("${date(last)} · Ortalama ${last.average} km/h", 14f, SOFT))
            }
            isClickable = true; setOnClickListener { open(Tab.TRIPS) }
        }, margins(12))

        page.addView(card {
            addView(text("Arabada açmak", 17f, Color.WHITE, true))
            addView(text("Telefonu arabaya bağla, Android Auto'nun uygulama listesinden Novay Hız'ı seç.", 14f, SOFT))
        }, margins(12))
    }

    /** Döndürünce ya da sayfa yenilenince yazılan kaybolmasın. */
    private var typed = ""

    private fun directions() = card {
        addView(text("Adrese git", 17f, Color.WHITE, true))
        addView(text("Yol tarifi seçtiğin tasarımın içinde açılır.", 14f, SOFT))
        val field = input("Adres ya da yer adı", typed) { typed = it }
        field.imeOptions = EditorInfo.IME_ACTION_GO
        field.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_GO) { go(field.text.toString()); true } else false }
        addView(field, margins(10))
        addView(LinearLayout(context).apply {
            addView(button("Git", true) { go(field.text.toString()) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(button("Kaydet") { if (field.text.isNotBlank()) name(null, field.text.toString()) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dp(8) })
        }, margins(8))
        Navigator.goal?.let { g -> addView(button("Yol tarifini bitir: ${g.name}") { Navigator.stop(); render() }, margins(8)) }
        val places = settings.places
        places.forEach { p ->
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(56)
                    isClickable = true; isFocusable = true; background = ripple(null)
                    contentDescription = "${p.name} adresine git"
                    addView(text(p.name, 16f, Color.WHITE, true).apply { setSingleLine(); ellipsize = TextUtils.TruncateAt.END })
                    if (p.address != p.name) addView(text(p.address, 13f, SOFT).apply { setSingleLine(); ellipsize = TextUtils.TruncateAt.END })
                    setOnClickListener { go(p.address) }
                }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                addView(link("Düzenle") { name(p, p.address) })
            }, margins(4))
        }
        addView(text(if (places.isEmpty()) "Ev ve iş gibi adresleri kaydet, arabada tek dokunuşla açılsın." else "Kayıtlı adresler arabada da görünür: ekrandaki yön tabelası düğmesine bas.", 13f, SOFT), margins(8))
    }

    private fun go(address: String) {
        if (address.isBlank() || searching) return
        searching = true
        Toast.makeText(this, "Adres aranıyor", Toast.LENGTH_SHORT).show()
        val l = Navigator.lastPlace ?: lastKnown()
        scope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { RouteService.search(address, l?.latitude, l?.longitude) } }
            searching = false
            r.onFailure { Log.w("NovayHiz", "Adres aranamadı", it) }
            if (!isFinishing) choose(address, r.getOrNull())
        }
    }

    private val scope = MainScope()
    private var searching = false
    override fun onDestroy() { super.onDestroy(); scope.cancel() }

    @SuppressLint("MissingPermission")
    private fun lastKnown() = if (!DriveTracker.hasPermission(this)) null else getSystemService(LocationManager::class.java)
        ?.let { m -> m.allProviders.mapNotNull { runCatching { m.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time } }

    /** [found] null: sunucuya ulaşılamadı. */
    private fun choose(address: String, found: List<Hit>?) {
        if (found?.size == 1) { guide(found[0]); return }
        val b = AlertDialog.Builder(this).setNegativeButton("Vazgeç", null).setNeutralButton("Google Haritalar") { _, _ -> openMaps(address) }
        if (found.isNullOrEmpty()) b.setTitle(if (found == null) "Adres aranamadı" else "Adres bulunamadı")
            .setMessage(if (found == null) "İnternetini kontrol et ya da adresi Google Haritalar'da aç." else "Şehri de yazarak tekrar dene ya da Google Haritalar'da aç.")
        else b.setTitle("Hangisi?").setItems(found.map { if (it.detail.isBlank()) it.name else "${it.name}\n${it.detail}" }.toTypedArray()) { _, i -> guide(found[i]) }
        b.show()
    }

    private fun guide(h: Hit) { Navigator.start(this, h); startActivity(Intent(this, DriveActivity::class.java)) }

    private fun openMaps(address: String) {
        if (!Directions.openOnPhone(this, address)) Toast.makeText(this, "Bu telefonda harita uygulaması yok", Toast.LENGTH_LONG).show()
    }

    /** Yeni adres ([old] null) ya da düzenleme. */
    private fun name(old: Place?, address: String) {
        if (old == null && settings.places.size >= Place.MAX) {
            Toast.makeText(this, "En fazla ${Place.MAX} adres kaydedilir. Önce birini sil.", Toast.LENGTH_LONG).show(); return
        }
        val title = input("Ad (Ev, İş…)", old?.name?.takeIf { it != old.address }.orEmpty()) {}
        val where = input("Adres", address) {}
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), 0); addView(title, margins(0)); addView(where, margins(8)) }
        val b = AlertDialog.Builder(this).setTitle(if (old == null) "Adresi kaydet" else "Adresi düzenle").setView(box).setNegativeButton("Vazgeç", null)
            .setPositiveButton("Kaydet") { _, _ ->
                val p = Place.of(title.text.toString(), where.text.toString()) ?: return@setPositiveButton
                settings.places = if (old == null) settings.places + p else settings.places.map { if (it == old) p else it }
                if (old == null) typed = ""
                render()
            }
        if (old != null) b.setNeutralButton("Sil") { _, _ -> settings.places = settings.places - old; render() }
        b.show()
    }

    private fun input(hint: String, value: String, onChange: (String) -> Unit) = EditText(this).apply {
        setText(value); this.hint = hint; textSize = 16f; setTextColor(Color.WHITE); setHintTextColor(SOFT); setSingleLine()
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        minHeight = dp(50); setPadding(dp(14), dp(8), dp(14), dp(8)); background = shape(LINE, 12)
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable) = onChange(s.toString())
        })
    }

    // ---------------- Tasarımlar ----------------

    /** Tasarımlar sayfasında açık olan bölüm. */
    private var mapped = true

    private fun designs() {
        page.addView(text("Tasarımlar", 28f, Color.WHITE, true))
        page.addView(text("Dokunduğun tasarım telefonda ve arabada hemen değişir.", 14f, SOFT))
        page.addView(LinearLayout(this).apply {
            for (m in listOf(true, false)) addView(chip(if (m) "Haritalı" else "Haritasız", mapped == m) { mapped = m; render() }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { if (!m) leftMargin = dp(8) })
        }, margins(16))
        for (g in Design.Group.entries.filter { it.map == mapped }) {
            page.addView(text(g.title, 20f, Color.WHITE, true), margins(24))
            Design.entries.filter { it.group == g }.chunked(2).forEach { pair ->
            page.addView(LinearLayout(this).apply {
                isBaselineAligned = false
                pair.forEachIndexed { i, d -> addView(designCard(d), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (i == 1) leftMargin = dp(12) }) }
                if (pair.size == 1) addView(View(context), LinearLayout.LayoutParams(0, 1, 1f).apply { leftMargin = dp(12) })
            }, margins(14))
            }
        }
    }

    private fun designCard(d: Design): View {
        val on = d == settings.design
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true; isFocusable = true; isSelected = on
            tag = d
            setOnClickListener {
                if (settings.choose(d)) Toast.makeText(context, Settings.AUTO_DAY_OFF, Toast.LENGTH_LONG).show()
                render()
            }
            addView(preview(d, if (on) ACCENT else LINE), MATCH_PARENT, WRAP_CONTENT)
            addView(text(d.title, 15f, if (on) ACCENT else Color.WHITE, true), margins(6))
            addView(text(if (on) "Seçili" else d.about, 13f, SOFT))
        }
    }

    /** Tasarımın araba ekranı oranında küçük görünümü. */
    private fun preview(d: Design, border: Int = LINE): View {
        val image = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_XY; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        Previews.show(d, image)
        return object : FrameLayout(this) {
            override fun onMeasure(w: Int, h: Int) =
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w) * 210 / 380, MeasureSpec.EXACTLY))
        }.apply {
            setPadding(dp(2), dp(2), dp(2), dp(2))
            background = GradientDrawable().apply { setColor(Color.BLACK); setStroke(dp(2), border) }
            addView(image, MATCH_PARENT, MATCH_PARENT)
        }
    }

    // ---------------- Yolculuklar ----------------

    private fun allTrips() = listOfNotNull(TripMeter.peek(settings.trip)) + settings.trips
    private fun date(t: Trip) = SimpleDateFormat("d MMMM, HH:mm", Locale("tr")).format(Date(t.start))

    private fun trips() {
        page.addView(text("Yolculuklar", 28f, Color.WHITE, true))
        val all = allTrips()
        if (all.isEmpty()) {
            page.addView(card {
                addView(text("Henüz yolculuk yok", 17f, Color.WHITE, true))
                addView(text("Novay Hız açıkken yaptığın 500 metreden uzun yolculuklar burada görünür.", 14f, SOFT))
            }, margins(16))
        } else {
            val days = Week.of(all, System.currentTimeMillis())
            val since = Week.start(System.currentTimeMillis())
            val week = all.filter { it.start >= since }
            page.addView(card {
                addView(text("Son 7 gün", 14f, SOFT))
                addView(text(Format.km(days.sumOf { it.second }), 30f, Color.WHITE, true))
                addView(WeekChart(context, days), LinearLayout.LayoutParams(MATCH_PARENT, dp(150)).apply { topMargin = dp(8) })
            }, margins(16))
            page.addView(LinearLayout(this).apply {
                addView(stat("Yolda", Format.minutes(week.sumOf { it.minutes })), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                addView(stat("En yüksek", "${week.maxOfOrNull { it.max } ?: 0} km/h"), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dp(12) })
            }, margins(12))
            page.addView(text("Hepsi", 20f, Color.WHITE, true), margins(24))
            all.forEach { t ->
                page.addView(card {
                    addView(text(date(t), 14f, SOFT))
                    addView(text("${Format.km(t.meters)} · ${Format.minutes(t.minutes)}", 19f, Color.WHITE, true))
                    addView(text("Ortalama ${t.average} km/h · En yüksek ${t.max} km/h", 14f, SOFT))
                }, margins(12))
            }
            page.addView(button("Geçmişi sil") {
                AlertDialog.Builder(this).setTitle("Geçmiş silinsin mi?").setMessage("Bütün yolculuklar silinir, geri alınamaz.")
                    .setPositiveButton("Sil") { _, _ -> settings.trips = emptyList(); settings.trip = null; render() }
                    .setNegativeButton("Vazgeç", null).show()
            }, margins(16))
        }
        page.addView(text("Sadece mesafe, süre ve hız saklanır. Gittiğin yerler kendiliğinden kaydedilmez, yolculukların telefondan çıkmaz.", 13f, SOFT), margins(16))
    }

    private fun stat(name: String, value: String) = card {
        addView(text(name, 14f, SOFT)); addView(text(value, 20f, Color.WHITE, true))
    }

    // ---------------- Ayarlar ----------------

    private fun options() {
        page.addView(text("Ayarlar", 28f, Color.WHITE, true))

        page.addView(card {
            addView(text("Harita", 17f, Color.WHITE, true))
            addView(switch("Arkada harita", settings.map) {
                settings.map = it
                settings.mapHint()?.let { s -> Toast.makeText(context, s, Toast.LENGTH_LONG).show() }
            })
            addView(text("Yalnızca Neon ve Sade büyük rakam için. Öbür haritalı tasarımlarda harita hep açıktır. Yol tarifi sürerken ikisinde de açılır.", 13f, SOFT))
            val dir = File(cacheDir, "harita")
            val bytes = dir.listFiles()?.sumOf { it.length() } ?: 0L
            if (bytes > 0) {
                addView(text("Telefonda saklanan harita: ${String.format(Locale.GERMANY, "%.1f MB", bytes / 1_048_576.0)}", 14f, SOFT), margins(12))
                addView(button("Haritayı sil") { dir.deleteRecursively(); render() }, margins(8))
            }
        }, margins(16))

        page.addView(card {
            addView(text("Hız uyarısı", 17f, Color.WHITE, true))
            addView(switch("Sınır aşılınca ses çıkar", settings.warn) { settings.warn = it })
            addView(text("Uyarı payı (km/h)", 14f, SOFT), margins(4))
            addView(LinearLayout(context).apply {
                Settings.TOLERANCES.forEachIndexed { i, n ->
                    val on = settings.tolerance == n
                    addView(chip("+$n", on) { settings.tolerance = n; render() }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { if (i > 0) leftMargin = dp(8) })
                }
            }, margins(8))
            addView(text("Hız sınırın bu kadar üstüne çıkınca rakam kızarır ve ses çıkar.", 13f, SOFT), margins(8))
        }, margins(12))

        page.addView(card {
            addView(text("Görünüm", 17f, Color.WHITE, true))
            addView(switch("Gündüz açık renge geç", settings.autoDay) { settings.autoDay = it })
            addView(text("Güneş varken Gündüz tasarımı, batınca seçtiğin tasarım. Listeden başka tasarım seçince kapanır.", 13f, SOFT))
            addView(switch("Hareketli çizgiler", settings.animate) { settings.animate = it })
        }, margins(12))

        page.addView(card {
            addView(text("Yol tarifi", 17f, Color.WHITE, true))
            addView(switch("Dönüşleri sesli söyle", !settings.mute) { settings.mute = !it })
            addView(text("Telefonun Türkçe sesini kullanır, konuşurken müzik kısılır. Canlı trafik bilgisi yoktur.", 13f, SOFT))
        }, margins(12))

        page.addView(voice(), margins(12))

        page.addView(
            text(
                "Hız GPS'ten gelir, arabanın kendi göstergesi esastır. Hız sınırları ve harita OpenStreetMap verisidir " +
                    "(© OpenStreetMap katkıcıları, harita kareleri OpenFreeMap ve OpenMapTiles), eksik ya da eski olabilir; yoldaki levha geçerlidir. Bunlar indirilirken sunucuya tam konumun değil, bulunduğun yaklaşık 2 km'lik kare gider.\n\n" +
                    "Yol tarifi istediğinde aradığın adres Photon (komoot) sunucusuna, konumun ve hedefin rota için Valhalla (FOSSGIS) sunucusuna gönderilir.\n\n" +
                    "Altayweb · Sürüm ${BuildConfig.VERSION_NAME}", 13f, SOFT
            ), margins(24)
        )
    }

    private fun voice() = card {
        addView(text("Sesli komut", 17f, Color.WHITE, true))
        val version = runCatching { packageManager.getPackageInfo(MusicLink.PACKAGE, 0).versionName }.getOrNull()
        when {
            version == null -> addView(text("Novay Sound bu telefonda kurulu değil. Müzik ve sesli komut için gerekli.", 14f, WARN))
            !MusicLink.hearsUs(version) -> addView(text("Novay Sound $version kurulu. Mikrofon düğmesi için 0.27.0 ya da yenisi gerekli.", 14f, WARN))
            else -> {
                listOf(
                    "Novay Sound'da Ayarlar > Sesli komut bölümünü aç.",
                    "\"Ne zaman dinlesin\" için \"Android Auto'ya bağlıyken\"i seç.",
                    "Yola çıkmadan Novay Sound'u telefonda bir kez aç.",
                    "Arabada \"Hey Müzik\" de ya da mikrofon düğmesine bas."
                ).forEachIndexed { i, s ->
                    addView(LinearLayout(context).apply {
                        addView(text("${i + 1}", 15f, ACCENT, true), dp(24), WRAP_CONTENT)
                        addView(text(s, 14f, SOFT), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                    }, margins(8))
                }
                addView(text("Örnek: \"Tarkan'dan Kuzu Kuzu çal\", \"sonraki şarkı\", \"sesi kıs\"", 14f, Color.WHITE), margins(12))
            }
        }
        packageManager.getLaunchIntentForPackage(MusicLink.PACKAGE)?.let { i -> addView(button("Novay Sound'u aç") { startActivity(i) }, margins(12)) }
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
        render()
    }

    // ---------------- Yardımcılar ----------------

    private fun margins(top: Int) = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(top) }

    private fun shape(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun ripple(content: GradientDrawable?) =
        RippleDrawable(ColorStateList.valueOf(Color.parseColor("#33FFFFFF")), content, content ?: shape(Color.WHITE, 0))

    private fun card(fill: LinearLayout.() -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = shape(CARD, 16)
        fill()
    }

    private fun text(s: String, size: Float, color: Int, strong: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); setLineSpacing(0f, 1.15f)
        if (strong) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun button(s: String, main: Boolean = false, onClick: () -> Unit) = text(s, 16f, if (main) Color.parseColor("#26100A") else Color.WHITE, true).apply {
        gravity = Gravity.CENTER; minHeight = dp(50); setPadding(dp(12), dp(8), dp(12), dp(8))
        background = ripple(shape(if (main) ACCENT else LINE, 14))
        isClickable = true; isFocusable = true
        setOnClickListener { onClick() }
    }

    private fun link(s: String, onClick: () -> Unit) = text(s, 16f, ACCENT, true).apply {
        gravity = Gravity.CENTER; minHeight = dp(48); setPadding(dp(12), 0, dp(4), 0)
        isClickable = true; isFocusable = true
        setOnClickListener { onClick() }
    }

    private fun chip(s: String, on: Boolean, onClick: () -> Unit) = text(s, 15f, if (on) Color.parseColor("#26100A") else Color.WHITE, true).apply {
        gravity = Gravity.CENTER; background = ripple(shape(if (on) ACCENT else LINE, 12))
        isClickable = true; isFocusable = true; isSelected = on
        setOnClickListener { onClick() }
    }

    @Suppress("UseSwitchCompatOrMaterialCode")
    private fun switch(title: String, on: Boolean, set: (Boolean) -> Unit) = Switch(this).apply {
        text = title; textSize = 16f; isChecked = on; setTextColor(Color.WHITE)
        gravity = Gravity.CENTER_VERTICAL; minHeight = dp(52)
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        thumbTintList = ColorStateList(states, intArrayOf(ACCENT, Color.parseColor("#B8B2C2")))
        trackTintList = ColorStateList(states, intArrayOf(ACCENT, Color.parseColor("#6B6478")))
        setOnCheckedChangeListener { _, v -> set(v) }
    }

    companion object {
        private val BACK = Color.parseColor("#0D0A12")
        private val CARD = Color.parseColor("#1A1522")
        private val LINE = Color.parseColor("#332B3F")
        val SOFT = Color.parseColor("#B8B2C2")
        val ACCENT = Color.parseColor("#FF7A45")
        private val WARN = Color.parseColor("#FFB37A")
        val SAMPLE = DashModel(
            speed = 86, hasFix = true, limit = 100, title = "Şarkı adı", subtitle = "Sanatçı", playing = true,
            positionMs = 64_000, durationMs = 265_000, tripMeters = 9_800.0, tripMinutes = 12, clock = "21:10", heading = 40f,
            history = List(120) { i -> 62f + 24f * kotlin.math.sin(i / 17f) + 9f * kotlin.math.sin(i / 5f) + i * 0.12f }
        )
    }
}

/** Son 7 günün mesafeleri, bugün en sonda. */
object Week {
    private fun midnight(now: Long) = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    fun start(now: Long) = midnight(now).apply { add(Calendar.DAY_OF_YEAR, -6) }.timeInMillis

    /** Gün adı ve metre. */
    fun of(trips: List<Trip>, now: Long): List<Pair<String, Double>> {
        val name = SimpleDateFormat("EEE", Locale("tr"))
        return (6 downTo 0).map { back ->
            // Takvimle: yaz saati geçişinde gün 23 ya da 25 saat olabilir
            val from = midnight(now).apply { add(Calendar.DAY_OF_YEAR, -back) }.timeInMillis
            val to = midnight(now).apply { add(Calendar.DAY_OF_YEAR, -back + 1) }.timeInMillis
            name.format(Date(from)) to trips.filter { it.start in from until to }.sumOf { it.meters }
        }
    }
}
