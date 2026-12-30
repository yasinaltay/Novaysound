package com.novay.sound.voice

import android.content.Context
import androidx.car.app.connection.CarConnection
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import com.novay.sound.util.CrashLogger
import kotlinx.coroutines.flow.MutableStateFlow

/** Telefon şu an Android Auto'ya bağlı mı (kablolu ya da kablosuz)? [watch] ana iş parçacığından çağrılır. */
object CarLink {
    val connected = MutableStateFlow(false)

    private var type: LiveData<Int>? = null
    private val observer = Observer<Int> { connected.value = it == CarConnection.CONNECTION_TYPE_PROJECTION }

    fun watch(context: Context) {
        if (type != null) return
        runCatching { type = CarConnection(context.applicationContext).type.also { it.observeForever(observer) } }
            .onFailure { CrashLogger.log("Android Auto bağlantısı izlenemiyor", it) }
    }

    fun stop() {
        type?.removeObserver(observer)
        type = null
        connected.value = false
    }
}
