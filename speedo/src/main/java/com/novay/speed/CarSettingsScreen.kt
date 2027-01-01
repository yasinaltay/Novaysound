package com.novay.speed

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.SectionedItemList
import androidx.car.app.model.Template
import androidx.car.app.model.Toggle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Arabadaki ayarlar. */
class CarSettingsScreen(carContext: CarContext) : Screen(carContext) {
    private val settings = Settings(carContext)

    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        list.addItem(
            Row.Builder().setTitle("Tasarım").addText(settings.design.title).setBrowsable(true)
                .setOnClickListener { screenManager.push(CarDesignScreen(carContext)) }.build()
        )
        list.addItem(
            Row.Builder().setTitle("Harita görünümü").addText("${settings.look.title}. Değiştirmek için dokun")
                .setOnClickListener { settings.look = MapLook.entries[(settings.look.ordinal + 1) % MapLook.entries.size]; invalidate() }.build()
        )
        list.addItem(toggle("Hız uyarı sesi", settings.warn) { settings.warn = it })
        list.addItem(
            Row.Builder().setTitle("Uyarı payı").addText("Sınırın ${settings.tolerance} km/h üstü. Değiştirmek için dokun")
                .setOnClickListener { settings.nextTolerance(); invalidate() }.build()
        )
        list.addItem(toggle("Gündüz açık renge geç", settings.autoDay) { settings.autoDay = it })
        list.addItem(
            Row.Builder().setTitle("Yolculuklar").addText("Bu yolculuk ve öncekiler").setBrowsable(true)
                .setOnClickListener { screenManager.push(CarTripsScreen(carContext)) }.build()
        )
        return ListTemplate.Builder().setTitle("Ayarlar").setHeaderAction(Action.BACK).setSingleList(list.build()).build()
    }

    private fun toggle(title: String, on: Boolean, set: (Boolean) -> Unit) =
        Row.Builder().setTitle(title).setToggle(Toggle.Builder { set(it) }.setChecked(on).build()).build()
}

/** Tasarım grupları: Auto sürüşte kısa liste ve az adım istediği için sayfa sayfa değil gruplu. */
class CarDesignScreen(carContext: CarContext) : Screen(carContext) {
    private val settings = Settings(carContext)

    override fun onGetTemplate(): Template {
        // Haritalı ve haritasız aynı sayfada iki başlık: Auto en fazla 5 sayfa derine inmeye izin verir
        val b = ListTemplate.Builder().setTitle("Tasarım").setHeaderAction(Action.BACK)
        for (map in listOf(true, false)) {
            val list = ItemList.Builder()
            Design.Group.entries.filter { it.map == map }.forEach { g ->
                list.addItem(
                    Row.Builder().setTitle(g.title)
                        .addText(if (settings.design.group == g) "Seçili: ${settings.design.title}" else "${Design.entries.count { it.group == g }} tasarım").setBrowsable(true)
                        .setOnClickListener { screenManager.push(CarDesignGroupScreen(carContext, g)) }.build()
                )
            }
            b.addSectionedList(SectionedItemList.create(list.build(), if (map) "Haritalı" else "Haritasız"))
        }
        return b.build()
    }
}

class CarDesignGroupScreen(carContext: CarContext, private val group: Design.Group) : Screen(carContext) {
    private val settings = Settings(carContext)

    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        Design.entries.filter { it.group == group }.forEach { d ->
            list.addItem(
                Row.Builder().setTitle(d.title).addText(if (d == settings.design) "Seçili" else d.about)
                    .setOnClickListener {
                        if (settings.choose(d)) CarToast.makeText(carContext, Settings.AUTO_DAY_OFF, CarToast.LENGTH_LONG).show()
                        screenManager.popToRoot()
                    }.build()
            )
        }
        return ListTemplate.Builder().setTitle(group.title).setHeaderAction(Action.BACK).setSingleList(list.build()).build()
    }
}

/** Bu yolculuk ve son yolculuklar. */
class CarTripsScreen(carContext: CarContext) : Screen(carContext) {
    private val settings = Settings(carContext)

    override fun onGetTemplate(): Template {
        val now = TripMeter.peek(settings.trip)
        val b = ListTemplate.Builder().setTitle("Yolculuklar").setHeaderAction(Action.BACK)
        val all = (listOfNotNull(now) + settings.trips).take(6)
        val list = ItemList.Builder().setNoItemsMessage("500 metreden uzun yolculuklar burada görünür")
        val date = SimpleDateFormat("d MMMM, HH:mm", Locale("tr"))
        all.forEach { t ->
            list.addItem(
                Row.Builder().setTitle("${Format.km(t.meters)} · ${Format.minutes(t.minutes)}")
                    .addText(if (t === now && System.currentTimeMillis() - t.end < TripMeter.BREAK_MS) "Bu yolculuk" else date.format(Date(t.start)))
                    .addText("Ortalama ${t.average} km/h · En yüksek ${t.max} km/h").build()
            )
        }
        return b.setSingleList(list.build()).build()
    }
}
