package com.novay.speed

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.model.Toggle

/** Arabadaki ayarlar. */
class CarSettingsScreen(carContext: CarContext) : Screen(carContext) {
    private val settings = Settings(carContext)

    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        list.addItem(
            Row.Builder().setTitle("Tasarım").addText(settings.design.title).setBrowsable(true)
                .setOnClickListener { screenManager.pushForResult(CarDesignScreen(carContext)) { invalidate() } }.build()
        )
        list.addItem(toggle("Arkada harita", settings.map) { settings.map = it })
        list.addItem(toggle("Hız uyarı sesi", settings.warn) { settings.warn = it })
        list.addItem(
            Row.Builder().setTitle("Uyarı payı").addText("Sınırın ${settings.tolerance} km/h üstü. Değiştirmek için dokun")
                .setOnClickListener { settings.nextTolerance(); invalidate() }.build()
        )
        list.addItem(toggle("Gündüz açık renge geç", settings.autoDay) { settings.autoDay = it })
        list.addItem(toggle("Hareketli çizgiler", settings.animate) { settings.animate = it })
        return ListTemplate.Builder().setTitle("Ayarlar").setHeaderAction(Action.BACK).setSingleList(list.build()).build()
    }

    private fun toggle(title: String, on: Boolean, set: (Boolean) -> Unit) =
        Row.Builder().setTitle(title).setToggle(Toggle.Builder { set(it) }.setChecked(on).build()).build()
}

class CarDesignScreen(carContext: CarContext, private val from: Int = 0) : Screen(carContext) {
    private val settings = Settings(carContext)

    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        // Auto sürüşte listeyi kısa tutar (en az 6 satır): gerisi ikinci sayfada
        val limit = runCatching {
            carContext.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        }.getOrDefault(6)
        val rest = Design.entries.drop(from)
        val shown = if (rest.size <= limit) rest else rest.take(limit - 1)
        shown.forEach { d ->
            list.addItem(
                Row.Builder().setTitle(d.title).addText(if (d == settings.design) "Seçili" else d.about)
                    .setOnClickListener { settings.design = d; setResult(d.key); screenManager.popToRoot() }.build()
            )
        }
        if (shown.size < rest.size) list.addItem(
            Row.Builder().setTitle("Diğer tasarımlar").setBrowsable(true)
                .setOnClickListener { screenManager.push(CarDesignScreen(carContext, from + shown.size)) }.build()
        )
        return ListTemplate.Builder().setTitle("Tasarım").setHeaderAction(Action.BACK).setSingleList(list.build()).build()
    }
}
