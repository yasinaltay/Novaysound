package com.novay.speed

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Template
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/** Arabada adresi sesle söyleme. Yer adları Almanca olduğu için Almanca dinlenir; dinlerken müzik durur. */
class CarVoiceScreen(carContext: CarContext) : Screen(carContext), DefaultLifecycleObserver {
    private var message = ""
    private var listening = false
    private var recognizer: SpeechRecognizer? = null
    private val audio = carContext.getSystemService(AudioManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).build()

    init { lifecycle.addObserver(this) }
    override fun onCreate(owner: LifecycleOwner) = begin()
    override fun onDestroy(owner: LifecycleOwner) = end()

    private fun begin() {
        if (ContextCompat.checkSelfPermission(carContext, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            message = "Mikrofon izni gerekli. Telefonda onayla, sonra tekrar dene."
            carContext.requestPermissions(listOf(Manifest.permission.RECORD_AUDIO)) { ok, _ -> if (Manifest.permission.RECORD_AUDIO in ok) begin() }
            invalidate(); return
        }
        end()
        if (!SpeechRecognizer.isRecognitionAvailable(carContext)) { message = "Bu telefonda ses tanıma yok"; invalidate(); return }
        listening = true; message = "Adresi ya da yer adını söyle.\nÖrnek: Göttingen Bahnhof"; invalidate()
        audio?.requestAudioFocus(focus)
        runCatching {
            recognizer = SpeechRecognizer.createSpeechRecognizer(carContext).apply {
                setRecognitionListener(ears)
                startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH).putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE"))
            }
        }.onFailure { Log.w("NovayHiz", "Dinlenemedi", it); failed("Mikrofon açılamadı") }
    }

    private fun end() {
        listening = false
        runCatching { recognizer?.destroy() }; recognizer = null
        audio?.abandonAudioFocusRequest(focus)
    }

    private fun failed(s: String) { end(); message = s; invalidate() }

    private val ears = object : RecognitionListener {
        override fun onResults(results: Bundle?) {
            val s = Spoken.address(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())
            if (s.isEmpty()) { failed("Anlaşılmadı, tekrar dene"); return }
            end(); message = s
            screenManager.pop(); screenManager.push(CarResultsScreen(carContext, s))
        }
        override fun onError(error: Int) {
            Log.w("NovayHiz", "Ses tanıma hatası $error")
            failed(when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Anlaşılmadı, tekrar dene"
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Ses tanıma için internet gerekli"
                else -> "Mikrofon şu an kullanılamıyor, tekrar dene"
            })
        }
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    override fun onGetTemplate(): Template {
        val b = MessageTemplate.Builder(message.ifEmpty { "Hazırlanıyor" }).setTitle(if (listening) "Dinliyorum" else "Adresi söyle").setHeaderAction(Action.BACK)
        if (!listening) b.addAction(Action.Builder().setTitle("Tekrar dene").setOnClickListener { begin() }.build())
        return b.build()
    }
}
