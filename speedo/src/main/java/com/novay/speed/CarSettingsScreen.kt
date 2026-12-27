package com.novay.speed

import androidx.car.app.CarContext
import androidx.car.app.Screen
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
        if (BuildConfig.HAS_MAPS) list.addItem(toggle("Arkada Google haritası", settings.map) { settings.map = it })
        list.addItem(toggle("Hız uyarı sesi", settings.warn) { settings.warn = it })
        list.addItem(toggle("Hareketli çizgiler", settings.animate) { settings.animate = it })
        return ListTemplate.Builder().setTitle("Ayarlar").setHeaderAction(Action.BACK).setSingleList(list.build()).build()
    }

    private fun toggle(title: String, on: Boolean, set: (Boolean) -> Unit) =
        Row.Builder().setTitle(title).setToggle(Toggle.Builder { set(it) }.setChecked(on).build()).build()
}

class CarDesignScreen(carContext: CarContext) : Screen(carContext) {
    private val settings = Settings(carContext)

    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        Design.entries.forEach { d ->
            list.addItem(
                Row.Builder().setTitle(d.title).addText(if (d == settings.design) "Seçili" else d.about)
                    .setOnClickListener { settings.design = d; setResult(d.key); screenManager.popToRoot() }.build()
            )
        }
        return ListTemplate.Builder().setTitle("Tasarım").setHeaderAction(Action.BACK).setSingleList(list.build()).build()
    }
}
