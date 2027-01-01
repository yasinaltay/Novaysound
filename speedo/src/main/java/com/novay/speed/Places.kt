package com.novay.speed

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.SearchTemplate
import androidx.car.app.model.Template
import android.location.Location
import androidx.car.app.model.CarIcon
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Kayıtlı adres. Yalnızca telefonda durur. */
data class Place(val name: String, val address: String, val lat: Double? = null, val lon: Double? = null) {
    fun save() = "${clean(name)}\t${clean(address)}" + if (lat != null && lon != null) "\t$lat\t$lon" else ""
    /** Aramadan kaydedildiyse yeri bellidir, yeniden aranmaz. */
    val hit get() = if (lat != null && lon != null) Hit(name, address.takeIf { it != name }.orEmpty(), lat, lon) else null

    companion object {
        /** Arabada sürerken en az 6 satır görünür. */
        const val MAX = 6
        private fun clean(s: String) = s.replace(Regex("\\s+"), " ").trim()
        fun of(name: String, address: String, lat: Double? = null, lon: Double? = null): Place? {
            val a = clean(address)
            return if (a.isEmpty()) null else Place(clean(name).ifEmpty { a }, a, lat, lon)
        }
        fun parse(line: String): Place? = line.split('\t').takeIf { it.size == 2 || it.size == 4 }?.let { of(it[0], it[1], it.getOrNull(2)?.toDoubleOrNull(), it.getOrNull(3)?.toDoubleOrNull()) }
    }
}

/** "geo:" bağlantısı: nokta ya da aranacak yazı. */
sealed interface Geo {
    data class Point(val hit: Hit) : Geo
    data class Query(val text: String) : Geo
    companion object {
        fun parse(uri: String?): Geo? {
            val s = uri?.removePrefix("geo:")?.takeIf { it != uri } ?: return null
            val q = s.substringAfter("?", "").split('&').firstOrNull { it.startsWith("q=") }?.drop(2)?.let { java.net.URLDecoder.decode(it, "UTF-8") }?.trim().orEmpty()
            fun point(t: String, name: String): Geo? {
                val p = t.split(',').map { it.trim().toDoubleOrNull() }
                val la = p.getOrNull(0) ?: return null; val lo = p.getOrNull(1) ?: return null
                return if (la == 0.0 && lo == 0.0) null else Point(Hit(name.ifBlank { "Seçilen yer" }, "", la, lo))
            }
            // q=51.7,10.2(Ad) biçimi de var
            return point(q.substringBefore('('), q.substringAfter('(', "").substringBefore(')')) ?: point(s.substringBefore('?'), q) ?: q.takeIf { it.isNotEmpty() }?.let { Query(it) }
        }
    }
}

/** Yol tarifini uygulama içinde değil Google Haritalar'da açmak isteyene. */
object Directions {
    fun geo(address: String): Uri = Uri.parse("geo:0,0?q=" + Uri.encode(address.trim()))

    /** Telefonda. Google Haritalar yoksa başka harita uygulaması. false: hiçbiri yok. */
    fun openOnPhone(context: Context, address: String): Boolean {
        val maps = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(address.trim()))).setPackage("com.google.android.apps.maps")
        for (i in listOf(maps, Intent(Intent.ACTION_VIEW, geo(address)))) try { context.startActivity(i); return true } catch (_: ActivityNotFoundException) {}
        return false
    }

    /** Park yerine yürüyüş tarifi. */
    fun walk(context: Context, p: Parked): Boolean {
        val maps = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${p.lat},${p.lon}&mode=w")).setPackage("com.google.android.apps.maps")
        for (i in listOf(maps, Intent(Intent.ACTION_VIEW, Uri.parse("geo:${p.lat},${p.lon}?q=${p.lat},${p.lon}")))) try { context.startActivity(i); return true } catch (_: ActivityNotFoundException) {}
        return false
    }

    /** Arabada: Android Auto adresi navigasyon uygulamasına verir. */
    fun openInCar(car: CarContext, address: String) {
        runCatching { car.startCarApp(Intent(CarContext.ACTION_NAVIGATE, geo(address))) }.onFailure {
            Log.e("NovayHiz", "Yol tarifi açılamadı", it)
            CarToast.makeText(car, "Navigasyon açılamadı", CarToast.LENGTH_LONG).show()
        }
    }
}

/** Arabada yol tarifi: kayıtlı adresler ve yeni adres. */
class CarPlacesScreen(carContext: CarContext) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        val goal = Navigator.goal
        if (goal != null) list.addItem(Row.Builder().setTitle("Yol tarifini bitir").addText(goal.name).setOnClickListener { Navigator.stop(); screenManager.popToRoot() }.build())
        list.addItem(Row.Builder().setTitle("Yakınımda ara").addText("Benzinlik, otopark, market, yemek").setBrowsable(true).setOnClickListener { screenManager.push(CarNearbyScreen(carContext)) }.build())
        // Auto sürerken en fazla 6 satır gösterir
        Settings(carContext).places.take(if (goal != null) 4 else 5).forEach { p ->
            val row = Row.Builder().setTitle(p.name).setOnClickListener {
                val h = p.hit
                if (h != null) { Navigator.start(carContext, h); screenManager.popToRoot() } else screenManager.push(CarResultsScreen(carContext, p.address))
            }
            if (p.address != p.name) row.addText(p.address)
            list.addItem(row.build())
        }
        return ListTemplate.Builder().setTitle("Adrese git").setHeaderAction(Action.BACK).setSingleList(list.build())
            .setActionStrip(ActionStrip.Builder()
                .addAction(Action.Builder().setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_mic)).build()).setOnClickListener { screenManager.push(CarVoiceScreen(carContext)) }.build())
                .addAction(Action.Builder().setTitle("Adres yaz").setOnClickListener { screenManager.push(CarAddressScreen(carContext)) }.build()).build())
            .build()
    }
}

/** Yakındaki benzinlik, otopark ve benzerleri. */
class CarNearbyScreen(carContext: CarContext) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        Nearby.entries.forEach { n -> list.addItem(Row.Builder().setTitle(n.title).setBrowsable(true).setOnClickListener { open(n) }.build()) }
        return ListTemplate.Builder().setTitle("Yakınımda ara").setHeaderAction(Action.BACK).setSingleList(list.build()).build()
    }

    private fun open(n: Nearby) {
        val l = Navigator.lastPlace ?: run { CarToast.makeText(carContext, "Konum bekleniyor", CarToast.LENGTH_LONG).show(); return }
        screenManager.push(CarResultsScreen(carContext, n.title, n.maps, l) { RouteService.nearby(n, l.latitude, l.longitude) })
    }
}

/** Arabada adres yazma. Android Auto klavyeyi sürerken kendisi kapatır. */
class CarAddressScreen(carContext: CarContext) : Screen(carContext) {
    private var typed = ""

    override fun onGetTemplate(): Template {
        val list = ItemList.Builder().setNoItemsMessage("Adresi ya da yer adını yaz, sonra ara")
        if (typed.isNotBlank()) list.addItem(Row.Builder().setTitle(typed.trim()).addText("Ara").setOnClickListener { go(typed) }.build())
        return SearchTemplate.Builder(object : SearchTemplate.SearchCallback {
            override fun onSearchTextChanged(searchText: String) { typed = searchText; invalidate() }
            override fun onSearchSubmitted(searchText: String) = go(searchText)
        }).setHeaderAction(Action.BACK).setSearchHint("Adres ya da yer adı").setShowKeyboardByDefault(true).setItemList(list.build()).build()
    }

    private fun go(address: String) { if (address.isNotBlank()) screenManager.push(CarResultsScreen(carContext, address)) }
}

/** Arama sonuçları: birine dokununca yol tarifi başlar. Adres aramasında tek sonuç varsa beklemeden başlar. [from]: yakın aramada uzaklık buradan ölçülür. */
class CarResultsScreen(carContext: CarContext, private val address: String, private val maps: String = address, private val from: Location? = null, private val find: (String) -> List<Hit> = { near(it) }) : Screen(carContext) {
    companion object {
        private fun near(q: String): List<Hit> { val l = Navigator.lastPlace; return RouteService.search(q, l?.latitude, l?.longitude) }
    }
    private var hits: List<Hit>? = null
    private var failed = false

    init {
        lifecycleScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { find(address) } }
            r.onFailure { Log.w("NovayHiz", "Adres aranamadı", it) }
            failed = r.isFailure
            val found = r.getOrNull().orEmpty().take(5)
            if (found.size == 1 && from == null) go(found[0]) else { hits = found; invalidate() }
        }
    }

    override fun onGetTemplate(): Template {
        val b = ListTemplate.Builder().setTitle(address.take(60)).setHeaderAction(Action.BACK)
        val found = hits ?: return b.setLoading(true).build()
        val list = ItemList.Builder()
        found.forEach { h -> list.addItem(Row.Builder().setTitle(h.name).apply { (listOfNotNull(from?.let { Navigator.near(Route.meters(it.latitude, it.longitude, h.lat, h.lon)) }) + h.about).filter { it.isNotBlank() }.joinToString(" · ").let { if (it.isNotEmpty()) addText(it) } }.setOnClickListener { go(h) }.build()) }
        list.addItem(Row.Builder().setTitle("Google Haritalar'da aç").apply { if (found.isEmpty()) addText(if (failed) "Adres sunucusuna ulaşılamadı" else "Burada bulunamadı") }
            .setOnClickListener { screenManager.popToRoot(); Directions.openInCar(carContext, maps) }.build())
        return b.setSingleList(list.build()).build()
    }

    private fun go(h: Hit) { Navigator.start(carContext, h); screenManager.popToRoot() }
}
