package com.novay.sound.voice

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.BatteryManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.novay.sound.R
import com.novay.sound.data.repository.LibraryRepository
import com.novay.sound.data.settings.SettingsRepository
import com.novay.sound.data.settings.Toggle
import com.novay.sound.data.settings.WakeWhen
import com.novay.sound.playback.PlayerConnection
import com.novay.sound.playback.VoiceFeedback
import com.novay.sound.ui.MainActivity
import com.novay.sound.util.CrashLogger
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * "Hey Novay" (deneysel): dokunmadan sesli komut. Ne zaman dinleyeceği ayardan seçilir ([WakeWhen]).
 * Android, mikrofonu yalnız uygulama ekrandayken başlatmaya izin verir: [startIfAllowed] ekrandan çağrılır,
 * sonra ekran kapansa da dinleme sürer.
 */
@AndroidEntryPoint
class WakeService : Service() {
    enum class State { OFF, /** Mikrofon kapalı, Android Auto bekleniyor. */ STANDBY, STARTING, LISTENING, CHECKING, AWAKE }

    @Inject lateinit var player: PlayerConnection
    @Inject lateinit var library: LibraryRepository
    @Inject lateinit var settings: SettingsRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var voice: WakeVoice
    private var light = true
    /** Açık bir dinleme. Kapanan dinleme yenisine karışmasın diye her birinin kendi durumu var. */
    private class Session { @Volatile var on = true }
    private var session: Session? = null

    private val power = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Pil bilgisi yayından biraz sonra güncellenebilir
            scope.launch { kotlinx.coroutines.delay(1_000); stopIfNotNeeded() }
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        player.attach(this)
        voice = WakeVoice(this)
        ContextCompat.registerReceiver(this, power, IntentFilter(Intent.ACTION_POWER_DISCONNECTED), ContextCompat.RECEIVER_EXPORTED)
        scope.launch {
            settings.settings.map { it.on(Toggle.HEY_NOVAY) to it.wakeWhen }.distinctUntilChanged().collect { (on, w) ->
                whenOn = w
                if (!on) stopSelf() else { stopIfNotNeeded(); sync() }
            }
        }
        scope.launch {
            settings.settings.map { Triple(it.wakeReply, it.wakeSpeaker, it.on(Toggle.WAKE_LIGHT)) }.distinctUntilChanged()
                .collect { (r, who, l) -> voice.reply = r; voice.speaker = who; light = l }
        }
        CarLink.watch(this)
        scope.launch { CarLink.connected.drop(1).collect { sync() } }
        scope.launch { carScreen.drop(1).collect { stopIfNotNeeded() } }
        scope.launch { appVisible.drop(1).collect { stopIfNotNeeded() } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        whenOn = WakeWhen.of(intent?.getIntExtra(EXTRA_WHEN, 0) ?: 0)
        try {
            ServiceCompat.startForeground(this, NOTIFICATION, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: Exception) {
            CrashLogger.log("Hey Novay: mikrofon başlatılamadı", e)
            stopSelf()
            return START_NOT_STICKY
        }
        started = true
        getSystemService(NotificationManager::class.java).cancel(HINT)
        sync()
        return START_NOT_STICKY
    }

    /** Ön plana geçildi mi? Ondan önce mikrofon açılmaz. */
    private var started = false

    /** Mikrofonu aç ya da kapat: "Android Auto'ya bağlıyken" seçiliyse araba yokken kapalı bekler. */
    private fun sync() {
        if (!started) return
        val listen = whenOn != WakeWhen.CAR || CarLink.connected.value
        val now = session
        if (listen && now == null) {
            val s = Session().also { session = it }
            _state.value = State.STARTING
            Thread({ listen(s) }, "hey-novay").start()
        } else if (!listen) {
            now?.on = false
            session = null
            _level.value = 0
            _note.value = null
            _state.value = State.STANDBY
        }
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification())
    }

    /** Ne zaman dinleneceği; servis başlatılırken ekrandan gelir, sonra ayarlardan izlenir. */
    private var whenOn = WakeWhen.CHARGING

    private fun stopIfNotNeeded() { if (!needed(this, whenOn)) stopSelf() }

    @SuppressLint("MissingPermission")
    private fun listen(me: Session) {
        var engine: WakeEngine? = null
        var record: AudioRecord? = null
        var echo: AcousticEchoCanceler? = null
        try {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
            engine = WakeEngine(VoiceModel.dir(this))
            val min = AudioRecord.getMinBufferSize(WakeEngine.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            record = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, WakeEngine.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 32_000))
            if (record.state != AudioRecord.STATE_INITIALIZED) error("Mikrofon açılamadı")
            // Telefonun kendi çaldığı müziği mikrofondan ayıkla (telefon destekliyorsa)
            if (AcousticEchoCanceler.isAvailable()) echo = AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true }
            record.startRecording()
            scope.launch { if (me.on) _state.value = State.LISTENING }
            val am = getSystemService(AudioManager::class.java)
            val buf = ShortArray(1_600) // 0,1 sn
            while (me.on) {
                val n = record.read(buf, 0, buf.size)
                if (n < 0) error("Mikrofon okunamadı: $n")
                if (am.mode != AudioManager.MODE_NORMAL) continue // telefon görüşmesi
                if (WakeVoice.speaking.value) continue // kendi sesimiz komut sanılmasın
                if (askNow) { askNow = false; engine.wake().forEach { e -> scope.launch { if (me.on) onEvent(e) } } }
                engine.monitoring = monitoring
                engine.feed(buf, n).forEach { e -> scope.launch { if (me.on) onEvent(e) } }
                _level.value = engine.level
                _heard.value = engine.heard
            }
        } catch (e: Throwable) {
            CrashLogger.log("Hey Novay durdu", e)
            scope.launch { if (me.on) stopSelf() }
        } finally {
            runCatching { record?.stop() }
            runCatching { echo?.release() }
            runCatching { record?.release() }
            runCatching { engine?.close() }
        }
    }

    private var likeJob: Job? = null

    private fun onEvent(e: WakeEngine.Event) {
        when (e) {
            WakeEngine.Event.Woke -> { _state.value = State.AWAKE; _note.value = null; voice.listening() }
            WakeEngine.Event.Checking -> _state.value = State.CHECKING
            is WakeEngine.Event.Slept -> { _state.value = State.LISTENING; if (e.wasAwake) { voice.missed(); show("Anlayamadım") } }
            is WakeEngine.Event.Command -> {
                _state.value = State.LISTENING
                _lastCommand.value = label(e.action)
                voice.done(spoken(e.action))
                show("✓ " + label(e.action).replaceFirstChar { it.titlecase(java.util.Locale("tr")) })
                run(e.action)
            }
        }
    }

    private fun label(a: VoiceAction) = when (a) {
        VoiceAction.Next -> "Sonraki şarkı"
        VoiceAction.Previous -> "Önceki şarkı"
        VoiceAction.Pause -> "Durdur"
        VoiceAction.Resume -> "Devam et"
        VoiceAction.Louder -> "Sesi aç"
        VoiceAction.Quieter -> "Sesi kıs"
        VoiceAction.Like -> "Beğen"
        is VoiceAction.Play -> a.query
    }

    private fun likeable() = player.state.value.song?.takeIf { !it.isRadio }

    private fun spoken(a: VoiceAction) = when (a) {
        VoiceAction.Next -> "Sonraki şarkı"
        VoiceAction.Previous -> "Önceki şarkı"
        VoiceAction.Pause -> "Durdurdum"
        VoiceAction.Resume -> "Devam ediyorum"
        VoiceAction.Louder -> "Sesi açtım"
        VoiceAction.Quieter -> "Sesi kıstım"
        VoiceAction.Like -> if (likeable() == null) "Beğenilecek şarkı yok" else "Favorilere ekledim"
        is VoiceAction.Play -> VoiceAction.withoutPlay(a.query).let { if (it.isEmpty()) "Tamam, açıyorum" else "Tamam, $it açılıyor" }
    }

    private var noteJob: Job? = null
    /** Ekrandaki dalganın yerinde kısaca ne anlaşıldığını gösterir. */
    private fun show(text: String) {
        noteJob?.cancel()
        _note.value = text
        noteJob = scope.launch { kotlinx.coroutines.delay(2_500); _note.value = null }
    }

    private fun run(a: VoiceAction) {
        when (a) {
            VoiceAction.Next -> player.next()
            VoiceAction.Previous -> player.previous()
            VoiceAction.Pause -> player.pause()
            VoiceAction.Resume -> player.resume()
            VoiceAction.Louder -> volume(AudioManager.ADJUST_RAISE)
            VoiceAction.Quieter -> volume(AudioManager.ADJUST_LOWER)
            VoiceAction.Like -> likeJob = scope.launch {
                val song = likeable() ?: return@launch
                library.setLiked(song, true)
                if (!light) VoiceFeedback.messages.tryEmit("♥ ${song.title}")
            }
            is VoiceAction.Play -> { player.playQuery(a.query); if (!light) VoiceFeedback.messages.tryEmit("🎙 ${a.query}") }
        }
    }

    private fun volume(direction: Int) {
        val am = getSystemService(AudioManager::class.java)
        repeat(3) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI) }
    }

    private fun notification(): android.app.Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("wake", "Hey Novay", NotificationManager.IMPORTANCE_LOW))
        return NotificationCompat.Builder(this, "wake")
            .setSmallIcon(R.drawable.ic_stat_music)
            .setContentTitle(if (session != null) "\"Hey Müzik\" dinleniyor" else "Android Auto bekleniyor")
            .setContentText(if (session != null) "Ses telefonda işlenir, kaydedilmez" else "Mikrofon kapalı. Arabaya bağlanınca \"Hey Müzik\" dinlenir")
            .setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 71, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, "Durdur", PendingIntent.getService(this, 72, Intent(this, WakeService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE))
            .build()
    }

    override fun onDestroy() {
        session?.on = false
        session = null
        askNow = false
        CarLink.stop()
        _state.value = State.OFF
        _note.value = null
        voice.close()
        unregisterReceiver(power)
        player.detach(this, keepConnected = false)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION = 7301
        private const val HINT = 7302
        private const val EXTRA_WHEN = "when"
        private const val ACTION_STOP = "com.novay.sound.action.STOP_WAKE"

        private val _state = MutableStateFlow(State.OFF)
        val state = _state.asStateFlow()

        /** Komut anlaşılsın diye müzik kısılsın mı? */
        val wantsQuiet get() = WakeVoice.speaking.value || _state.value == State.CHECKING || _state.value == State.AWAKE

        private val _note = MutableStateFlow<String?>(null)
        /** Son komutun kısa sonucu; birkaç saniye sonra silinir. */
        val note = _note.asStateFlow()
        /** Ayarlardaki örnek gösterimi. */
        val demo = MutableStateFlow<String?>(null)
        const val LISTENING_TEXT = "Seni dinliyorum…"

        // Ayarlardaki deneme alanı için; yalnız bellekte durur
        private val _level = MutableStateFlow(0)
        val level = _level.asStateFlow()
        private val _heard = MutableStateFlow("")
        val heard = _heard.asStateFlow()
        private val _lastCommand = MutableStateFlow("")
        val lastCommand = _lastCommand.asStateFlow()
        @Volatile var monitoring = false

        @Volatile private var askNow = false

        /** Novay Hız'daki mikrofon düğmesi. false: mikrofon şu an kapalı, dinlenemez. */
        fun listenNow(): Boolean {
            if (_state.value == State.OFF || _state.value == State.STANDBY) return false
            askNow = true
            return true
        }

        /** Uygulama ekranda mı? */
        val appVisible = MutableStateFlow(false)

        /** Araç modu ekranı önde mi? */
        val carScreen = MutableStateFlow(false)

        fun hasPermission(context: Context) =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        // Fişe bakılır: BatteryManager.isCharging fiş çekilince bir süre daha doğru dönebilir
        private fun charging(context: Context) =
            (context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0

        private fun needed(context: Context, whenOn: WakeWhen) = when (whenOn) {
            WakeWhen.SCREEN -> appVisible.value
            WakeWhen.CHARGING -> carScreen.value || charging(context)
            WakeWhen.ALWAYS, WakeWhen.CAR -> true // CAR: servis bekler, mikrofonu [sync] açar
        }

        /**
         * Android Auto bağlandı ama servis kapalı (ör. telefon yeniden başladı). Android mikrofonu arka planda
         * açtırmaz: telefonda bildirim çıkar, dokununca uygulama açılır ve dinleme başlar.
         */
        fun hintIfOff(context: Context, enabled: Boolean, whenOn: WakeWhen) {
            if (!enabled || whenOn != WakeWhen.CAR || _state.value != State.OFF || !hasPermission(context) || !VoiceModel.isReady(context)) return
            runCatching {
                val nm = context.getSystemService(NotificationManager::class.java)
                nm.createNotificationChannel(NotificationChannel("wake_hint", "Hey Müzik hatırlatması", NotificationManager.IMPORTANCE_DEFAULT))
                nm.notify(HINT, NotificationCompat.Builder(context, "wake_hint")
                    .setSmallIcon(R.drawable.ic_stat_music)
                    .setContentTitle("\"Hey Müzik\" için dokun")
                    .setContentText("Uygulama bir kez açılınca arabada dinlemeye başlar")
                    .setAutoCancel(true)
                    .setContentIntent(PendingIntent.getActivity(context, 73, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
                    .build())
            }
        }

        /** Uygulama ekrandayken çağrılır. [enabled]: ayar açık mı? */
        fun startIfAllowed(context: Context, enabled: Boolean, whenOn: WakeWhen) {
            if (!enabled || _state.value != State.OFF || !hasPermission(context) || !VoiceModel.isReady(context) || !needed(context, whenOn)) return
            runCatching { ContextCompat.startForegroundService(context, Intent(context, WakeService::class.java).putExtra(EXTRA_WHEN, whenOn.id)) }
                .onFailure { CrashLogger.log("Hey Novay başlatılamadı", it) }
        }
    }
}
