package com.novay.speed

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.location.Location
import android.location.LocationManager
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.content.ActivityNotFoundException
import android.speech.RecognizerIntent
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Telefonda hedef arama: yazarken sonuçlar, boşken kayıtlı adresler ve son gidilenler. */
class SearchActivity : Activity() {
    companion object {
        const val QUERY = "q"
        private const val SPEAK = 7
        private const val PAUSE_MS = 600L
        private val BACK = Color.parseColor("#0D0B12")
        private val CARD = Color.parseColor("#1A1720")
        private val FIELD = Color.parseColor("#2B2735")
        private val SOFT = Color.parseColor("#B4AFC0")
        private val ACCENT = Color.parseColor("#FF7A45")

        internal var find: (String, Location?) -> List<Hit> = { q, l -> RouteService.search(q, l?.latitude, l?.longitude) }

        @SuppressLint("MissingPermission")
        fun here(c: Context): Location? = Navigator.lastPlace ?: if (!DriveTracker.hasPermission(c)) null else c.getSystemService(LocationManager::class.java)
            ?.let { m -> m.allProviders.mapNotNull { runCatching { m.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time } }

        /** Yol tarifini başlatır, göstergeyi açar ve hedefi son gidilenlere yazar. */
        fun go(a: Activity, h: Hit) {
            val s = Settings(a)
            s.recents = listOf(h) + s.recents.filterNot { it.same(h) }
            Navigator.start(a, h)
            a.startActivity(Intent(a, DriveActivity::class.java))
        }
    }

    private lateinit var settings: Settings
    private lateinit var field: EditText
    private lateinit var clear: ImageView
    private lateinit var mic: ImageView
    private lateinit var list: LinearLayout
    private val scope = MainScope()
    private var job: Job? = null
    /** Listede sonuçları duran arama. */
    private var asked = ""
    private var found: List<Hit>? = null
    private var from: Location? = null

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        from = here(this)
        field = EditText(this).apply {
            hint = "Nereye?"; textSize = 18f; setTextColor(Color.WHITE); setHintTextColor(SOFT); setSingleLine(); background = null
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_SEARCH) { ask(text.toString(), 0); hideKeyboard(); true } else false }
        }
        clear = icon(R.drawable.ic_s_clear, "Yazıyı sil") { field.setText("") }
        mic = icon(R.drawable.ic_mic, "Adresi söyle") { speak() }
        val bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; background = shape(FIELD, 28)
            addView(icon(R.drawable.ic_s_back, "Geri") { finish() }, dp(52), dp(56))
            addView(field, LinearLayout.LayoutParams(0, dp(56), 1f))
            addView(mic, dp(52), dp(56)); addView(clear, dp(52), dp(56))
        }
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, dp(24)) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(BACK)
            addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(16), dp(12), dp(16), dp(8)) })
            addView(ScrollView(context).apply { addView(list) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, i ->
            val b = i.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            v.setPadding(b.left, b.top, b.right, b.bottom); WindowInsetsCompat.CONSUMED
        }
        setContentView(root)
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable) = changed(s.toString())
        })
        val q = savedInstanceState?.getString(QUERY) ?: intent.getStringExtra(QUERY).orEmpty()
        if (q.isNotEmpty()) { field.setText(q); field.setSelection(q.length) } else changed("")
        field.requestFocus()
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putString(QUERY, field.text.toString()) }
    override fun onDestroy() { super.onDestroy(); scope.cancel() }

    /** Yer adları Almanca olduğu için Almanca dinlenir. */
    @Suppress("DEPRECATION")
    private fun speak() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
        try { startActivityForResult(i, SPEAK) } catch (_: ActivityNotFoundException) { Toast.makeText(this, "Bu telefonda ses tanıma yok", Toast.LENGTH_LONG).show() }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, result: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(code, result, data)
        val s = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { Spoken.address(it) }
        if (code == SPEAK && result == RESULT_OK && !s.isNullOrEmpty()) { field.setText(s); field.setSelection(s.length) }
    }

    /** Yakındaki benzinlik, otopark ve benzerleri. */
    private fun near(n: Nearby) {
        val l = from ?: here(this)?.also { from = it } ?: run { Toast.makeText(this, "Konum bekleniyor", Toast.LENGTH_LONG).show(); return }
        hideKeyboard(); job?.cancel()
        job = scope.launch {
            list.removeAllViews(); list.addView(note("${n.title} aranıyor"))
            val r = withContext(Dispatchers.IO) { runCatching { RouteService.nearby(n, l.latitude, l.longitude) } }
            if (r.isFailure) Log.w("NovayHiz", "Yakında aranamadı", r.exceptionOrNull())
            asked = if (r.isFailure) "" else n.maps; found = r.getOrNull()
            results(n.maps, found)
        }
    }

    private fun hideKeyboard() = getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(field.windowToken, 0)

    private fun changed(s: String) {
        clear.visibility = if (s.isEmpty()) View.GONE else View.VISIBLE
        mic.visibility = if (s.isEmpty()) View.VISIBLE else View.GONE
        if (s.trim().length < 3) { job?.cancel(); asked = ""; start() } else ask(s, PAUSE_MS)
    }

    /** Ortak sunucu her harfte rahatsız edilmesin: yazmaya ara verince sorulur. */
    private fun ask(s: String, wait: Long) {
        val q = s.trim()
        job?.cancel()
        if (q.length < 2 || q == asked) return
        job = scope.launch {
            delay(wait)
            if (list.findViewWithTag<View>("hit") == null) { list.removeAllViews(); list.addView(note("Aranıyor")) }
            val r = withContext(Dispatchers.IO) { runCatching { find(q, from) } }
            if (r.isFailure) Log.w("NovayHiz", "Adres aranamadı", r.exceptionOrNull())
            asked = if (r.isFailure) "" else q; found = r.getOrNull()
            results(q, found)
        }
    }

    // ---------------- Liste ----------------

    private fun start() {
        list.removeAllViews()
        list.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(LinearLayout(context).apply {
                setPadding(dp(12), 0, dp(12), 0)
                Nearby.entries.forEach { n ->
                    addView(text(n.title, 15f, Color.WHITE).apply {
                        gravity = Gravity.CENTER; minHeight = dp(44); setPadding(dp(16), 0, dp(16), 0); background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), shape(FIELD, 22), null)
                        isClickable = true; isFocusable = true; setOnClickListener { near(n) }
                    }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(44)).apply { leftMargin = dp(4); rightMargin = dp(4) })
                }
            })
        })
        val places = settings.places; val recents = settings.recents
        if (places.isNotEmpty()) {
            list.addView(title("Kayıtlı adresler"))
            places.forEach { p -> list.addView(row(R.drawable.ic_s_star, p.name, p.address.takeIf { it != p.name }.orEmpty(), p.hit?.let { away(it) }.orEmpty()) { p.hit?.let { open(it) } ?: field.setText(p.address) }) }
        }
        if (recents.isNotEmpty()) {
            list.addView(title("Son gidilenler"))
            recents.forEach { h -> list.addView(row(R.drawable.ic_s_history, h.name, h.about, away(h), h) { open(h) }) }
            list.addView(link("Son gidilenleri sil") { settings.recents = emptyList(); start() })
        }
        if (places.isEmpty() && recents.isEmpty()) list.addView(note("Şehir, sokak ya da yer adı yaz.\nÖrnek: Seesen Bahnhof"))
    }

    /** [found] null: sunucuya ulaşılamadı. */
    private fun results(q: String, found: List<Hit>?) {
        list.removeAllViews()
        if (found.isNullOrEmpty()) list.addView(note(if (found == null) "Adres sunucusuna ulaşılamadı. İnternetini kontrol et." else "Bulunamadı. Şehri de yazarak tekrar dene."))
        found.orEmpty().forEach { h -> list.addView(row(h.kind.icon, h.name, h.about, away(h), h) { open(h) }.apply { tag = "hit" }) }
        if (!found.isNullOrEmpty() && from != null) list.addView(note("Uzaklıklar kuş uçuşudur, yol daha uzundur."))
        list.addView(link("Google Haritalar'da aç") {
            if (!Directions.openOnPhone(this, q)) Toast.makeText(this, "Bu telefonda harita uygulaması yok", Toast.LENGTH_LONG).show()
        })
    }

    private fun away(h: Hit) = from?.let { Navigator.near(Route.meters(it.latitude, it.longitude, h.lat, h.lon)) }.orEmpty()
    private fun open(h: Hit) { hideKeyboard(); go(this, h); finish() }

    private fun row(image: Int, name: String, about: String, far: String, save: Hit? = null, onClick: () -> Unit) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(72); setPadding(dp(16), dp(8), dp(if (save != null) 4 else 16), dp(8))
        isClickable = true; isFocusable = true; background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, shape(Color.WHITE, 0))
        setOnClickListener { onClick() }
        addView(ImageView(context).apply { setImageResource(image); setColorFilter(ACCENT); background = shape(CARD, 22); setPadding(dp(10), dp(10), dp(10), dp(10)) }, dp(44), dp(44))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, dp(8), 0)
            addView(text(name, 17f, Color.WHITE).apply { setSingleLine(); ellipsize = TextUtils.TruncateAt.END; typeface = android.graphics.Typeface.create("sans-serif-medium", 0) })
            if (about.isNotEmpty()) addView(text(about, 14f, SOFT).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (far.isNotEmpty()) addView(text(far, 14f, SOFT))
        if (save != null) {
            val kept = settings.places.any { it.hit?.same(save) == true }
            addView(icon(R.drawable.ic_s_star, if (kept) "$name kayıtlı" else "$name adresini kaydet") { if (!kept) keep(save) }.apply { setColorFilter(if (kept) ACCENT else 0xFF5B5568.toInt()) }, dp(48), dp(48))
        }
    }

    private fun keep(h: Hit) {
        if (settings.places.size >= Place.MAX) { Toast.makeText(this, "En fazla ${Place.MAX} adres kaydedilir. Ana sayfadan birini sil.", Toast.LENGTH_LONG).show(); return }
        val name = EditText(this).apply { hint = "Ad (Ev, İş…)"; setSingleLine(); setText(h.name); selectAll() }
        val box = LinearLayout(this).apply { setPadding(dp(20), dp(12), dp(20), 0); addView(name, MATCH_PARENT, WRAP_CONTENT) }
        AlertDialog.Builder(this).setTitle("Adresi kaydet").setView(box).setNegativeButton("Vazgeç", null).setPositiveButton("Kaydet") { _, _ ->
            Place.of(name.text.toString(), listOf(h.name, h.detail).filter { it.isNotBlank() }.joinToString(", "), h.lat, h.lon)?.let { settings.places += it }
            if (asked.isEmpty()) start() else results(asked, found)
        }.show()
    }

    // ---------------- Parçalar ----------------

    private fun text(s: String, size: Float, color: Int) = TextView(this).apply { text = s; textSize = size; setTextColor(color) }
    private fun title(s: String) = text(s, 14f, SOFT).apply { setPadding(dp(16), dp(16), dp(16), dp(4)) }
    private fun note(s: String) = text(s, 15f, SOFT).apply { setPadding(dp(16), dp(16), dp(16), dp(12)) }
    private fun link(s: String, onClick: () -> Unit) = text(s, 15f, ACCENT).apply {
        setPadding(dp(16), 0, dp(16), 0); gravity = Gravity.CENTER_VERTICAL; minHeight = dp(48); isClickable = true; isFocusable = true; setOnClickListener { onClick() }
    }
    private fun icon(image: Int, says: String, onClick: () -> Unit) = ImageView(this).apply {
        setImageResource(image); setColorFilter(Color.WHITE); scaleType = ImageView.ScaleType.CENTER; contentDescription = says
        isClickable = true; isFocusable = true; setOnClickListener { onClick() }
    }
    private fun shape(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
}
