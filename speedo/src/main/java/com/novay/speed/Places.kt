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

/** Kayıtlı adres. Yalnızca telefonda durur. */
data class Place(val name: String, val address: String) {
    fun save() = "${clean(name)}\t${clean(address)}"

    companion object {
        /** Arabada sürerken en az 6 satır görünür. */
        const val MAX = 6
        private fun clean(s: String) = s.replace(Regex("\\s+"), " ").trim()
        fun of(name: String, address: String): Place? {
            val a = clean(address)
            return if (a.isEmpty()) null else Place(clean(name).ifEmpty { a }, a)
        }
        fun parse(line: String): Place? = line.split('\t').takeIf { it.size == 2 }?.let { of(it[0], it[1]) }
    }
}

/** Yol tarifi Google Haritalar'da açılır: anahtar ve ücret gerekmez. */
object Directions {
    fun geo(address: String): Uri = Uri.parse("geo:0,0?q=" + Uri.encode(address.trim()))

    /** Telefonda. Google Haritalar yoksa başka harita uygulaması. false: hiçbiri yok. */
    fun openOnPhone(context: Context, address: String): Boolean {
        val maps = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(address.trim()))).setPackage("com.google.android.apps.maps")
        for (i in listOf(maps, Intent(Intent.ACTION_VIEW, geo(address)))) try { context.startActivity(i); return true } catch (_: ActivityNotFoundException) {}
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

/** Arabada kayıtlı adresler: birine dokununca yol tarifi başlar. */
class CarPlacesScreen(carContext: CarContext) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val list = ItemList.Builder().setNoItemsMessage("Kayıtlı adres yok. Telefonda Novay Hız'ın ana sayfasından ekle.")
        Settings(carContext).places.take(Place.MAX).forEach { p ->
            val row = Row.Builder().setTitle(p.name).setOnClickListener { go(p.address) }
            if (p.address != p.name) row.addText(p.address)
            list.addItem(row.build())
        }
        return ListTemplate.Builder().setTitle("Adrese git").setHeaderAction(Action.BACK).setSingleList(list.build())
            .setActionStrip(ActionStrip.Builder().addAction(Action.Builder().setTitle("Adres yaz").setOnClickListener { screenManager.push(CarAddressScreen(carContext)) }.build()).build())
            .build()
    }

    private fun go(address: String) { screenManager.popToRoot(); Directions.openInCar(carContext, address) }
}

/** Arabada adres yazma. Android Auto klavyeyi sürerken kendisi kapatır. */
class CarAddressScreen(carContext: CarContext) : Screen(carContext) {
    private var typed = ""

    override fun onGetTemplate(): Template {
        val list = ItemList.Builder().setNoItemsMessage("Adresi ya da yer adını yaz, sonra ara")
        if (typed.isNotBlank()) list.addItem(Row.Builder().setTitle(typed.trim()).addText("Yol tarifini başlat").setOnClickListener { go(typed) }.build())
        return SearchTemplate.Builder(object : SearchTemplate.SearchCallback {
            override fun onSearchTextChanged(searchText: String) { typed = searchText; invalidate() }
            override fun onSearchSubmitted(searchText: String) = go(searchText)
        }).setHeaderAction(Action.BACK).setSearchHint("Adres ya da yer adı").setShowKeyboardByDefault(true).setItemList(list.build()).build()
    }

    private fun go(address: String) {
        if (address.isBlank()) return
        screenManager.popToRoot()
        Directions.openInCar(carContext, address)
    }
}
