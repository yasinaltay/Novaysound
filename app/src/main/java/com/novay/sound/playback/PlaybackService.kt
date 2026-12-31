package com.novay.sound.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.novay.sound.R
import com.novay.sound.data.model.Song
import com.novay.sound.data.repository.LibraryRepository
import com.novay.sound.data.settings.SettingsRepository
import com.novay.sound.data.youtube.SponsorBlockRepository
import com.novay.sound.data.youtube.YouTubeRepository
import com.novay.sound.util.CrashLogger
import com.novay.sound.util.FeatureFlags
import com.novay.sound.data.settings.Toggle
import com.novay.sound.data.lyrics.LyricsRepository
import com.novay.sound.data.smart.SmartList
import com.novay.sound.data.smart.SmartPlaylists
import com.novay.sound.widget.WidgetUpdater
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(UnstableApi::class)
@AndroidEntryPoint
class PlaybackService : MediaLibraryService() {

    companion object {
        const val CMD_LIKE = "novay.LIKE"
        const val CMD_CLOSE = "novay.CLOSE"
        const val CMD_SHUFFLE = "novay.SHUFFLE"
        const val CMD_REPEAT = "novay.REPEAT"
        /** Novay Hız: "Hey Müzik" demeden dinle. Durum [EXTRA_VOICE] ve [EXTRA_VOICE_NOTE] ile bildirilir. */
        const val CMD_LISTEN = "novay.LISTEN"
        const val EXTRA_VOICE = "novay.voice"
        const val EXTRA_VOICE_NOTE = "novay.voiceNote"
        private const val SPEEDO_PACKAGE = "com.novay.speed"
        const val CMD_RADIO = "novay.RADIO"
        const val CMD_LYRIC_LATER = "novay.LYRIC_LATER"
        const val CMD_LYRIC_EARLIER = "novay.LYRIC_EARLIER"
        const val LYRIC_STEP_MS = 500L
        const val AUTO_PACKAGE = "com.google.android.projection.gearhead"
        @Volatile var instance: java.lang.ref.WeakReference<PlaybackService>? = null
        const val ACTION_ALARM = "com.novay.sound.ALARM"
        const val ACTION_AUTOPLAY = "com.novay.sound.AUTOPLAY"
        private const val ALARM_NOTIFICATION = 77
    }

    @Inject lateinit var dataSourceFactory: AudioDataSourceFactory
    @Inject lateinit var library: LibraryRepository
    @Inject lateinit var youtube: YouTubeRepository
    @Inject lateinit var tree: LibraryTree
    @Inject lateinit var sleepTimer: SleepTimer
    @Inject lateinit var effects: AudioEffects
    @Inject lateinit var sponsorBlock: SponsorBlockRepository
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var widget: WidgetUpdater
    @Inject lateinit var queueStore: QueueStore
    @Inject lateinit var flags: FeatureFlags
    @Inject lateinit var lyricsRepo: LyricsRepository
    @Inject lateinit var smart: SmartPlaylists
    @Inject lateinit var radio: com.novay.sound.data.radio.RadioRepository
    @Inject lateinit var recents: AutoRecents
    @Inject lateinit var generator: com.novay.sound.data.smart.PlaylistGenerator
    @Inject lateinit var prefetcher: Prefetcher
    @Inject lateinit var offline: OfflineFallback
    @Inject lateinit var hidden: com.novay.sound.data.hidden.HiddenRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var player: ExoPlayer
    private var session: MediaLibrarySession? = null

    private var radioJob: Job? = null
    private var lyricJob: Job? = null
    private var replacingForLyrics = false
    private var autoSleepNight: String? = null
    private var alarmPending = false
    private var restoring = false
    private var skipJob: Job? = null
    private var fadeJob: Job? = null
    private val retryCount = mutableMapOf<String, Int>()
    private val currentId = MutableStateFlow<String?>(null)

    // Sonsuz radyo + SponsorBlock ayarı (DataStore'dan)
    private var autoRadio = true
    private var sponsorEnabled = true
    private var segments: List<LongRange> = emptyList()

    // Dinleme istatistiği
    private var trackedSong: Song? = null
    private var listenedMs = 0L
    private var playingSince: Long? = null

    private val likeCommand = SessionCommand(CMD_LIKE, Bundle.EMPTY)
    private val closeCommand = SessionCommand(CMD_CLOSE, Bundle.EMPTY)
    private val shuffleCommand = SessionCommand(CMD_SHUFFLE, Bundle.EMPTY)
    private val repeatCommand = SessionCommand(CMD_REPEAT, Bundle.EMPTY)
    private val radioCommand = SessionCommand(CMD_RADIO, Bundle.EMPTY)
    private val lyricLaterCommand = SessionCommand(CMD_LYRIC_LATER, Bundle.EMPTY)
    private val lyricEarlierCommand = SessionCommand(CMD_LYRIC_EARLIER, Bundle.EMPTY)
    private val autoControllers = mutableSetOf<MediaSession.ControllerInfo>()
    private var lastCarAutoPlay = 0L
    /** Otomatik başlatma (Bluetooth / araba) veya Android Auto bağlantısı zamanı. */
    private var autoWindowAt = 0L
    private var autoResumes = 0
    private fun openAutoWindow() { autoWindowAt = System.currentTimeMillis(); autoResumes = 0 }
    private var closing = false
    private var currentLiked = false
    private val dismissedCommand = SessionCommand(androidx.media3.session.MediaNotification.NOTIFICATION_DISMISSED_EVENT_KEY, Bundle.EMPTY)

    /** Kart kaydırılıp silindiyse (müzik sürerken) bildirimi yeniden göster. */
    private var lastRepost = 0L

    private fun repostNotification() {
        if (closing) return
        // Bildirim gösterilemiyorsa (ör. arka plan kısıtı) sürekli denemesin
        if (SystemClock.elapsedRealtime() - lastRepost < 3_000) return
        lastRepost = SystemClock.elapsedRealtime()
        scope.launch {
            delay(100)
            if (closing || player.mediaItemCount == 0) return@launch
            // YouTube Music gibi: kaydırılıp silinen kartı hemen yeniden göster
            // Duraklatılmışken ön plana zorlama: Android arka planda buna izin vermeyip uygulamayı çökertiyor
            session?.let { runCatching { onUpdateNotification(it, player.playWhenReady) }.onFailure { e -> CrashLogger.log("Bildirim yeniden gösterilemedi", e) } }
        }
    }

    /** Bazı telefonlar silme olayını bildirmez: çalarken bildirim yoksa geri getir. */
    private fun watchNotification() = scope.launch {
        val nm = getSystemService(android.app.NotificationManager::class.java)
        while (true) {
            delay(2_000)
            if (closing || !player.isPlaying) continue
            val shown = runCatching {
                nm.activeNotifications.any {
                    it.id == androidx.media3.session.DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID ||
                        it.notification.channelId == androidx.media3.session.DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID
                }
            }.getOrDefault(true)
            if (!shown) repostNotification()
        }
    }
    private lateinit var crossfader: Crossfader
    private var cast: CastController? = null

    override fun onCreate() {
        super.onCreate()

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory.create()))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true   // arama/navigasyon gelince duraklat/kıs
            )
            .setHandleAudioBecomingNoisy(true)  // Bluetooth kopunca / kulaklık çıkınca duraklat
            .setWakeMode(C.WAKE_MODE_NETWORK)   // ekran kilitliyken CPU + Wi-Fi uyanık
            // Canlı radyoda takılma olmasın: başlamadan ve takıldıktan sonra biraz daha fazla tampon doldur
            .setLoadControl(
                androidx.media3.exoplayer.DefaultLoadControl.Builder()
                    .setBufferDurationsMs(30_000, 60_000, 2_500, 6_000)
                    .build()
            )
            .build()
            .apply { addListener(PlayerListener()) }

        crossfader = Crossfader(this, dataSourceFactory, scope, player).also { it.start() }
        // Arabadayken ses odağını kendimiz yönet (navigasyonda kıs, durdurma)
        scope.launch { effects.carMode.collect { setCarFocusMode(it) } }
        effects.attach(player.audioSessionId)

        val openApp = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(
                this, 0, it.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }

        speedOverlay = SpeedOverlayPlayer(player)
        // Arabadayken çalıyor ekranında hız (ayarlardan açılır)
        speedTracker = SpeedTracker(this, scope) { info -> speedOverlay.setInfo(info) }
        scope.launch { settings.settings.collect { speedOverlay.style = it.autoSpeedStyle; speedOverlay.lyricsInTitle = it.autoLyricsStyle == 1 } }
        // Araba bağlanınca / ayar değişince sözleri başlat ya da kaldır
        scope.launch {
            kotlinx.coroutines.flow.combine(effects.carMode, settings.settings) { car, st -> car && st.on(Toggle.AUTO_LYRICS) }
                .distinctUntilChanged()
                .collect {
                    startCarLyrics()
                    // Söz iki yerde birden görünmesin: arabadayken kilit ekranı sözü durur, çıkınca döner
                    player.currentMediaItem?.toSongOrNull()?.takeIf { !it.isRadio }?.let { startLockLyrics(it) }
                }
        }
        scope.launch {
            kotlinx.coroutines.flow.combine(effects.carMode, settings.settings) { car, s -> car && s.on(Toggle.AUTO_SPEED) }
                .distinctUntilChanged()
                .collect { on -> if (on) speedTracker.start() else speedTracker.stop() }
        }
        session = MediaLibrarySession.Builder(this, speedOverlay, LibraryCallback())
            .apply { openApp?.let { setSessionActivity(it) } }
            .setCustomLayout(layout())
            .build()

        observeLikeState()
        instance = java.lang.ref.WeakReference(this)
        tree.resumeTitle = {
            if (player.mediaItemCount > 0) player.currentMediaItem?.mediaMetadata?.let { "${it.title} · ${it.artist}" }
            else queueStore.load()?.let { q -> q.songs.getOrNull(q.index)?.let { "${it.title} · ${it.artist}" } }
        }
        watchNotification()
        scope.launch {
            settings.settings.collect {
                sponsorEnabled = it.sponsorBlock
                crossfader.seconds = it.crossfadeSec
                autoRadio = it.on(Toggle.AUTO_RADIO)
                skipSilenceSetting = it.on(Toggle.SKIP_SILENCE)
                applySkipSilence()
            }
        }
        // Konumu çalarken 15 sn'de bir kaydet
        scope.launch {
            while (true) {
                delay(15_000)
                if (player.isPlaying) saveQueue()
            }
        }
        // Chromecast: oturum açılınca MediaSession'ın oynatıcısı CastPlayer olur
        cast = CastController(this, scope, youtube, player) { p -> session?.player = if (p === player) speedOverlay else p }.also { it.init() }

        // Kaldığın yerden devam: her şey hazır olduktan sonra (aksi halde açılışta çökme)
        restoreQueue()
        scope.launch { sleepTimer.fire.collect { fadeOutAndPause() } }
        scope.launch {
            kotlinx.coroutines.flow.combine(com.novay.sound.voice.WakeService.state, com.novay.sound.voice.WakeVoice.speaking) { _, _ -> com.novay.sound.voice.WakeService.wantsQuiet }
                .distinctUntilChanged().drop(1).collect { applyMaster() }
        }
        // Novay Hız ekranında "Seni dinliyorum…" ve sonuç görünsün
        scope.launch {
            kotlinx.coroutines.flow.combine(com.novay.sound.voice.WakeService.state, com.novay.sound.voice.WakeService.note) { s, n -> s to n }
                .distinctUntilChanged().collect { (s, n) ->
                    session?.setSessionExtras(Bundle().apply {
                        putString(EXTRA_VOICE, if (s == com.novay.sound.voice.WakeService.State.AWAKE) "AWAKE" else "")
                        if (n != null) putString(EXTRA_VOICE_NOTE, n)
                    })
                }
        }
        scope.launch {
            sleepTimer.state.collect { player.pauseAtEndOfMediaItems = it.endOfSong }
        }
    }

    /** Müzikli alarm: AlarmReceiver servisi bu eylemle başlatır. */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_ALARM) {
            startAlarm()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_AUTOPLAY) {
            openAutoWindow()
            startTempForeground("Novay Sound", "Bluetooth bağlandı, müzik başlıyor…")
            if (player.mediaItemCount == 0) restoreQueue()
            scope.launch {
                if (player.mediaItemCount == 0) {
                    val songs = library.getRecent().take(50)
                    if (songs.isEmpty()) { stopForeground(STOP_FOREGROUND_REMOVE); return@launch }
                    player.setMediaItems(songs.map { it.toMediaItem() })
                }
                player.prepare()
                player.play()
            }
            return START_NOT_STICKY
        }
        return super.onStartCommand(intent, flags, startId)
    }

    /** Arka plandan başlatılınca (alarm, Bluetooth) 5 sn içinde ön plana geçmek zorunlu. */
    private fun startTempForeground(title: String, text: String) {
        val nm = getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(
            android.app.NotificationChannel("alarm", "Alarm ve otomatik çalma", android.app.NotificationManager.IMPORTANCE_HIGH)
        )
        val n = androidx.core.app.NotificationCompat.Builder(this, "alarm")
            .setSmallIcon(R.drawable.ic_stat_music)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .build()
        runCatching {
            androidx.core.app.ServiceCompat.startForeground(
                this, ALARM_NOTIFICATION, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        }.onFailure { CrashLogger.log("Ön plana geçilemedi (otomatik çalma)", it) }
        alarmPending = true // çalma başlayınca bu bildirim kaldırılır
    }

    private var alarmJob: Job? = null

    private fun startAlarm() {
        startTempForeground("Günaydın ☀️", "Novay Sound alarmı başlıyor…")
        // Medya sesi kapalı/çok kısık kaldıysa alarm duyulmazdı: en az %40 yap
        runCatching {
            val am = getSystemService(android.media.AudioManager::class.java)
            val min = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) * 2 / 5
            if (am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) < min)
                am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, min, 0)
        }
        alarmJob?.cancel()
        alarmJob = scope.launch {
            // Müzik 25 sn içinde başlamazsa (internet yok, şarkı açılmıyor) uygulamadaki alarm sesi çalar
            var started = false
            launch {
                delay(25_000)
                // started ve playWhenReady=false ise kullanıcı alarmı durdurmuştur
                if (!closing && !player.isPlaying && (player.playWhenReady || !started)) playChime()
            }
            val s = flags.current
            val ready = if (offline.isOnline()) emptyList() else tree.songsOf(LibraryTree.OFFLINE).shuffled()
            val songs = ready.ifEmpty { if (s.alarmSource == "DISCOVER") runCatching { smart.songs(SmartList.DISCOVER) }.getOrDefault(emptyList())
            else library.getFavorites().shuffled() }
                .ifEmpty { library.getRecent() }
                .ifEmpty { runCatching { youtube.trending() }.getOrDefault(emptyList()) }
            if (songs.isEmpty()) { playChime(); return@launch }
            player.volume = 0.1f
            player.setMediaItems(songs.take(60).map { it.toMediaItem() })
            player.prepare()
            player.play()
            started = true
            // Sesi 60 sn'de yavaşça aç
            for (i in 1..30) {
                delay(2000)
                if (!player.playWhenReady) break
                player.volume = 0.1f + 0.9f * i / 30f
            }
            player.volume = 1f
        }
    }

    /** İnternetsiz de çalan alarm sesi (uygulamanın içinde), yaklaşık 10 dakika. */
    private fun playChime() {
        val item = MediaItem.Builder()
            .setMediaId("local:alarm")
            .setUri("android.resource://$packageName/${R.raw.alarm_chime}")
            // Başlık bilerek yok: geçmişe ve kayıtlı sıraya yazılmasın
            .setMediaMetadata(MediaMetadata.Builder().setDisplayTitle("Alarm").setArtist("Novay Sound alarmı").build())
            .build()
        player.repeatMode = Player.REPEAT_MODE_OFF
        player.setMediaItems(List(240) { item })
        player.prepare()
        player.play()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    /**
     * Bildirim/medya kartı duraklatılınca da sabit kalsın: kaydırarak kapanmaz, sadece ✕ ile kapanır.
     * (Servis ön planda kaldıkça Android kartı kaydırmaya izin vermez.)
     */
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        // Sadece çalarken ön planda kal. Duraklatılmışken arka plandan ön plana zorlamak
        // Android'in "startForeground zamanında çağrılmadı" çökmesine yol açıyordu.
        val active = !closing && session.player.playWhenReady && session.player.mediaItemCount > 0 &&
            session.player.playbackState != Player.STATE_IDLE
        super.onUpdateNotification(session, startInForegroundRequired || active)
    }

    /**
     * Uygulama son kullanılanlardan kaydırılınca: varsayılan olarak müzik durur ve servis kapanır.
     * "Uygulama kapatılınca çalmaya devam et" açıksa ve çalıyorsa devam eder.
     */
    override fun onTaskRemoved(rootIntent: Intent?) = onAppTaskRemoved("service")

    fun onAppTaskRemoved(from: String) {
        val keepSetting = flags.on(Toggle.KEEP_PLAYING)
        val keep = keepSetting && player.playWhenReady && player.mediaItemCount > 0 &&
            player.playbackState != Player.STATE_ENDED
        if (keep || closing) return
        closePlayback()
    }

    override fun onDestroy() {
        instance = null
        saveQueue(sync = true)
        flushListen()
        crossfader.release()
        cast?.release()
        effects.release()
        if (::speedTracker.isInitialized) runCatching { speedTracker.stop() }
        scope.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    // ======================= Kaldığın yerden devam =======================

    private fun restoreQueue() {
        if (player.mediaItemCount > 0) return
        val saved = queueStore.load() ?: return
        restoring = true
        runCatching {
            player.setMediaItems(
                saved.songs.map { it.toMediaItem() },
                saved.index.coerceIn(0, saved.songs.lastIndex),
                saved.positionMs.coerceAtLeast(0)
            )
            player.prepare()
        }.onFailure {
            CrashLogger.log("Sıra geri yüklenemedi", it)
            queueStore.clear()
        }
        restoring = false
    }

    private fun saveQueue(sync: Boolean = false) {
        if (player.mediaItemCount == 0) return
        val q = SavedQueue(
            songs = (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).toSongOrNull() },
            index = player.currentMediaItemIndex,
            positionMs = player.currentPosition
        )
        if (q.songs.isEmpty()) return
        if (sync) queueStore.save(q) else scope.launch(Dispatchers.IO) { queueStore.save(q) }
    }

    // ======================= Bildirim ❤️ butonu =======================

    private fun likeButton(liked: Boolean): CommandButton =
        CommandButton.Builder()
            .setDisplayName(if (liked) "Favorilerden çıkar" else "Favorilere ekle")
            .setIconResId(if (liked) R.drawable.ic_heart_filled else R.drawable.ic_heart_outline)
            .setSessionCommand(likeCommand)
            .build()

    /**
     * Düğme sırası: telefondaki medya kartı ilk ikisini (❤️, ✕) gösterir;
     * Android Auto ayrıca karıştır, tekrar ve radyo düğmelerini gösterir.
     */
    private fun layout(): ImmutableList<CommandButton> {
        val shuffle = runCatching { player.shuffleModeEnabled }.getOrDefault(false)
        val repeat = runCatching { player.repeatMode }.getOrDefault(Player.REPEAT_MODE_OFF)
        // Arabada senkron söz varken: sözü yarım saniye geç / erken al (♥ ve ✕'ten hemen sonra)
        val lyricButtons = if (!carLyricsReady) emptyList() else listOf(
            CommandButton.Builder().setDisplayName("Söz daha geç").setIconResId(R.drawable.ic_lyrics_later)
                .setSessionCommand(lyricLaterCommand).build(),
            CommandButton.Builder().setDisplayName("Söz daha erken").setIconResId(R.drawable.ic_lyrics_earlier)
                .setSessionCommand(lyricEarlierCommand).build()
        )
        return ImmutableList.copyOf(listOf(likeButton(currentLiked), closeButton) + lyricButtons + listOf(
            CommandButton.Builder()
                .setDisplayName(if (shuffle) "Karıştırma: açık" else "Karıştır")
                .setIconResId(if (shuffle) R.drawable.ic_shuffle_on else R.drawable.ic_shuffle_off)
                .setSessionCommand(shuffleCommand).build(),
            CommandButton.Builder()
                .setDisplayName(when (repeat) { Player.REPEAT_MODE_ONE -> "Tekrar: bu şarkı"; Player.REPEAT_MODE_ALL -> "Tekrar: liste"; else -> "Tekrar" })
                .setIconResId(when (repeat) { Player.REPEAT_MODE_ONE -> R.drawable.ic_repeat_one; Player.REPEAT_MODE_ALL -> R.drawable.ic_repeat_on; else -> R.drawable.ic_repeat_off })
                .setSessionCommand(repeatCommand).build(),
            CommandButton.Builder()
                .setDisplayName("Benzerini çal")
                .setIconResId(R.drawable.ic_similar)
                .setSessionCommand(radioCommand).build()
        ))
    }

    private fun updateLayout() { session?.setCustomLayout(layout()) }

    /** Çalan şarkıdan sonrasını bu şarkının radyosuyla değiştir. */
    private fun startRadioFromCurrent() = scope.launch {
        val current = player.currentMediaItem ?: return@launch
        if (current.mediaMetadata.mediaType == MediaMetadata.MEDIA_TYPE_RADIO_STATION) return@launch
        val songs = runCatching { youtube.radio(current.videoId) }.getOrDefault(emptyList())
        if (songs.isEmpty()) return@launch
        val idx = player.currentMediaItemIndex
        if (player.mediaItemCount > idx + 1) player.removeMediaItems(idx + 1, player.mediaItemCount)
        player.shuffleModeEnabled = false
        player.addMediaItems(songs.map { it.toMediaItem() })
    }

    /** Android Auto bağlandı: araba ses ayarı + (isteğe bağlı) kaldığın yerden çal. */
    private fun onCarConnected() {
        effects.carMode.value = true
        com.novay.sound.voice.WakeService.hintIfOff(this, flags.on(Toggle.HEY_NOVAY), flags.current.wakeWhen)
        // Auto bağlanırken ses yolu değişir; o sırada duran müzik birkaç sn içinde kendiliğinden devam etsin
        val pausedBySwitch = System.currentTimeMillis() - lastSwitchPauseAt < 30_000
        openAutoWindow()
        if (pausedBySwitch && !player.playWhenReady && player.mediaItemCount > 0) {
            scope.launch { delay(2_000); if (!closing && !player.playWhenReady) { player.prepare(); player.play() } }
            return
        }
        if (!flags.on(Toggle.AUTO_PLAY_CAR) || player.isPlaying) return
        if (System.currentTimeMillis() - lastCarAutoPlay < 10 * 60_000) return
        lastCarAutoPlay = System.currentTimeMillis()
        scope.launch {
            delay(1_500)
            if (player.isPlaying) return@launch
            if (player.mediaItemCount == 0) restoreQueue()
            if (player.mediaItemCount == 0) {
                val songs = library.getRecent().take(50)
                if (songs.isEmpty()) return@launch
                player.setMediaItems(songs.map { it.toMediaItem() })
            }
            player.prepare()
            player.play()
        }
    }

    private val closeButton: CommandButton by lazy {
        CommandButton.Builder()
            .setDisplayName("Kapat")
            .setIconResId(R.drawable.ic_close)
            .setSessionCommand(closeCommand)
            .build()
    }

    /** Müziği durdur, bildirimi ve medya kartını kaldır, servisi kapat (sıra kaydedilir, sonra kaldığın yerden açılır). */
    fun closePlayback() {
        closing = true
        resumeAfterCall = false // görüşmedeyken kapatıldıysa sonra kendiliğinden başlamasın
        offline.reset()
        if (alarmJob?.isActive == true) { alarmJob?.cancel(); player.volume = 1f }
        searchPlayJob?.cancel()
        saveQueue(sync = true)
        flushListen()
        crossfader.cancel()
        session?.player?.let { if (it !== player && it !== speedOverlay) { it.pause(); it.stop() } }
        // Media3 durdurulan oynatıcının kartını varsayılan olarak ekranda tutar; ✕ ile kapanınca kalmasın
        setShowNotificationForIdlePlayer(SHOW_NOTIFICATION_FOR_IDLE_PLAYER_NEVER)
        player.pause()
        player.stop()
        player.playWhenReady = false
        removeMediaCard()
        // Kapak resmi geç yüklenirse kart sonradan yeniden çizilebilir
        scope.launch { delay(700); if (closing) removeMediaCard() }
        stopSelf()
    }

    private fun removeMediaCard() {
        androidx.core.app.ServiceCompat.stopForeground(this, androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE)
        getSystemService(android.app.NotificationManager::class.java)
            .cancel(androidx.media3.session.DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID)
    }

    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    private fun observeLikeState() = scope.launch {
        currentId.flatMapLatest { id -> if (id == null) flowOf(false) else library.isLiked(id) }
            .collect { liked -> currentLiked = liked; updateLayout() }
    }

    private fun toggleLikeCurrent() {
        val song = (session?.player ?: player).currentMediaItem?.toSongOrNull() ?: return
        if (song.isRadio) { radio.toggleFavorite(song); return }
        scope.launch { library.toggleLike(song) }
    }

    // ======================= Uyku zamanlayıcısı =======================

    private fun fadeOutAndPause() {
        fadeJob?.cancel()
        fadeJob = scope.launch {
            val start = player.volume
            for (i in 20 downTo 0) {
                player.volume = start * i / 20f
                delay(400)
            }
            player.pause()
            player.volume = start
        }
    }

    /** Büyük widget için sıradaki şarkılar (oynatıcıdaki sıra numarasıyla). */
    /** Tünel modu: sıradaki 3 şarkıyı önceden indir (karıştırma açıksa gerçek sıraya göre). */
    private fun prefetchUpcoming() {
        val tl = player.currentTimeline
        if (tl.isEmpty) return
        // Arabada her zaman; telefonda sadece Wi-Fi'dayken (mobil veri harcamasın)
        val metered = runCatching { getSystemService(android.net.ConnectivityManager::class.java).isActiveNetworkMetered }.getOrDefault(true)
        if (!effects.carMode.value && metered) return
        val next = mutableListOf<Song>()
        var i = player.currentMediaItemIndex
        for (n in 0 until 3) {
            i = tl.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (i == C.INDEX_UNSET) break
            player.getMediaItemAt(i).toSongOrNull()?.let(next::add)
        }
        if (next.isNotEmpty()) prefetcher.prefetch(next)
    }

    private fun upcoming(): List<Pair<Int, Song>> {
        val start = player.currentMediaItemIndex + 1
        return (start until minOf(player.mediaItemCount, start + 6))
            .mapNotNull { i -> player.getMediaItemAt(i).toSongOrNull()?.let { i to it } }
    }

    // ======================= Otomatik uyku =======================

    /** Gece (ayarlanan saatten sabah 5'e kadar) çalma başlarsa, o gece bir kez zamanlayıcı kur. */
    private fun maybeAutoSleep() {
        val s = flags.current
        if (!s.on(Toggle.AUTO_SLEEP) || sleepTimer.state.value.active) return
        val cal = java.util.Calendar.getInstance()
        val h = cal.get(java.util.Calendar.HOUR_OF_DAY)
        if (!(h >= s.autoSleepHour || h < 5)) return
        if (h < 5) cal.add(java.util.Calendar.DAY_OF_YEAR, -1)
        val night = "${cal.get(java.util.Calendar.YEAR)}-${cal.get(java.util.Calendar.DAY_OF_YEAR)}"
        if (night == autoSleepNight) return
        autoSleepNight = night
        sleepTimer.start(s.autoSleepMinutes)
    }

    private var extrasFor: String? = null

    /** Şarkıya bağlı işler: atlanacak bölümler, kilit ekranı sözü, araba sözü. */
    private fun startSongExtras(song: Song?) {
        extrasFor = song?.id
        if (song != null && !song.isRadio) {
            loadSegments(song.id)
            startLockLyrics(song)
        } else {
            lyricJob?.cancel()
            skipJob?.cancel()
            segments = emptyList()
        }
        startCarLyrics() // radyoda eski sözü de temizler
    }

    // ======================= Android Auto şarkı sözü =======================
    private var carLyricJob: kotlinx.coroutines.Job? = null
    private var searchPlayJob: kotlinx.coroutines.Job? = null
    private var searchSaveJob: kotlinx.coroutines.Job? = null

    /** Arabadayken ve ayar açıkken çalan şarkının senkron sözünü çalıyor ekranına yazar. */
    private fun startCarLyrics() {
        carLyricJob?.cancel()
        speedOverlay.setLyric(null)
        val song = player.currentMediaItem?.toSongOrNull()
        if (song == null || song.isRadio || !effects.carMode.value || !flags.on(Toggle.AUTO_LYRICS)) {
            setCarLyricsReady(false)
            return
        }
        carLyricJob = scope.launch {
            val lyrics = runCatching { lyricsRepo.get(song) }.getOrNull()?.takeIf { it.isSynced }
            if (lyrics == null) { setCarLyricsReady(false); return@launch }
            setCarLyricsReady(true)
            var last = -2
            while (isActive && player.currentMediaItem?.videoId == song.id && effects.carMode.value && flags.on(Toggle.AUTO_LYRICS)) {
                // "Söz 0,5 sn erken" bilgisi kısa süre ekranda kalsın
                if (SystemClock.elapsedRealtime() < lyricNoteUntil) { last = -2; delay(200); continue }
                val idx = if (!lyricsRepo.isTimed(song.id, lyrics)) -1
                    else lyrics.lineAt(player.currentPosition, lyricsRepo.offset(song.id) + flags.current.autoLyricsShift)
                if (idx != last) {
                    last = idx
                    // Şarkı başlamadan (ilk satırdan önce) söz gösterme
                    // Sözsüz kısımda (boş satır, sadece ♪) başlıkta şarkı adı görünsün
                    val text = if (idx < 0) null else lyrics.synced[idx].text.replace("♪", "").trim().takeIf { it.isNotEmpty() }
                    speedOverlay.setLyric(text)
                }
                delay(300)
            }
            speedOverlay.setLyric(null)
        }
    }

    private var carLyricsReady = false
    private var lyricNoteUntil = 0L

    private fun setCarLyricsReady(on: Boolean) {
        if (carLyricsReady == on) return
        carLyricsReady = on
        updateLayout()
    }

    /** Auto'daki düğmeler: bu şarkının sözünü kaydırır, ayar telefonda da saklanır. */
    private fun shiftCarLyrics(ms: Long) {
        val song = player.currentMediaItem?.toSongOrNull()?.takeIf { !it.isRadio } ?: return
        val total = (lyricsRepo.offset(song.id) + ms).coerceIn(-60_000L, 60_000L)
        lyricsRepo.setOffset(song.id, total)
        lyricNoteUntil = SystemClock.elapsedRealtime() + 1_500
        val sec = "%.1f".format(java.util.Locale.forLanguageTag("tr"), kotlin.math.abs(total) / 1000.0)
        speedOverlay.setLyric(if (total == 0L) "Söz zamanı: normal" else if (total > 0) "Söz $sec sn erken" else "Söz $sec sn geç")
    }

    private fun startLockLyrics(song: Song) {
        lyricJob?.cancel()
        restoreArtists()
        // Arabada söz Auto ekranında ayrıca gösteriliyor; ikisi üst üste binmesin
        if (effects.carMode.value && flags.on(Toggle.AUTO_LYRICS)) return
        if (!flags.on(Toggle.LOCK_LYRICS)) return
        lyricJob = scope.launch {
            val lyrics = runCatching { lyricsRepo.get(song) }.getOrNull()?.takeIf { it.isSynced } ?: return@launch
            var last = -1
            while (isActive && player.currentMediaItem?.videoId == song.id && flags.on(Toggle.LOCK_LYRICS)) {
                val idx = if (!lyricsRepo.isTimed(song.id, lyrics)) -1
                    else lyrics.lineAt(player.currentPosition, lyricsRepo.offset(song.id))
                if (idx >= 0 && idx != last) {
                    last = idx
                    showLyricLine(lyrics.synced[idx].text.ifBlank { "♪" })
                }
                delay(400)
            }
        }
    }

    /** Kilit ekranı sözü sanatçı satırına yazılıyor: biten şarkılarda sanatçı adı geri gelsin. */
    private fun restoreArtists() = scope.launch(Dispatchers.Main) {
        for (i in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(i)
            if (item.mediaMetadata.artist?.startsWith("♪ ") != true) continue
            if (i == player.currentMediaItemIndex && lyricJob?.isActive == true) continue // söz hâlâ yazılıyor
            val artist = item.toSongOrNull()?.artist ?: continue
            replacingForLyrics = true
            try {
                player.replaceMediaItem(i, item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setArtist(artist).build()).build())
            } finally {
                replacingForLyrics = false
            }
        }
    }

    private fun showLyricLine(line: String) {
        val item = player.currentMediaItem ?: return
        replacingForLyrics = true
        try {
            player.replaceMediaItem(
                player.currentMediaItemIndex,
                item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setArtist("♪ $line").build()).build()
            )
        } finally {
            replacingForLyrics = false
        }
    }

    // ======================= SponsorBlock =======================

    private fun loadSegments(id: String) {
        segments = emptyList()
        if (!sponsorEnabled || id.startsWith("local:")) return
        scope.launch {
            val list = sponsorBlock.segments(id)
            if (player.currentMediaItem?.videoId == id) {
                val duration = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
                // Neredeyse tüm şarkıyı kaplayan işaretlemeleri yok say
                segments = list.filter { (it.last - it.first) < duration * 0.8 }
                startSkipLoop()
            }
        }
    }

    private fun startSkipLoop() {
        skipJob?.cancel()
        if (segments.isEmpty()) return
        skipJob = scope.launch {
            while (isActive) {
                if (player.isPlaying && sponsorEnabled) {
                    val pos = player.currentPosition
                    segments.firstOrNull { pos >= it.first && pos < it.last - 500 }?.let { player.seekTo(it.last) }
                }
                delay(400)
            }
        }
    }

    // ======================= İstatistik =======================

    private fun pauseListenClock() {
        playingSince?.let { listenedMs += SystemClock.elapsedRealtime() - it }
        playingSince = null
    }

    /** 30 sn veya şarkının yarısı dinlendiyse istatistiğe yaz. */
    private fun flushListen() {
        pauseListenClock()
        val song = trackedSong
        val ms = listenedMs
        if (song != null && !song.isRadio && flags.on(Toggle.RECORD_STATS) && (ms >= 30_000 || (song.durationSec > 0 && ms >= song.durationSec * 500))) {
            scope.launch { runCatching { library.recordPlay(song.id, ms) } }
        }
        listenedMs = 0
    }

    // ======================= Oynatıcı olayları =======================

    private var lastSwitchPauseAt = 0L
    private lateinit var speedOverlay: SpeedOverlayPlayer
    private lateinit var speedTracker: SpeedTracker

    // ======================= Arabada ses odağı =======================
    // Navigasyon konuşunca müzik durmasın, kısılsın. Telefon görüşmesinde durur, bitince devam eder.
    private val musicAttrs = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()
    private var carFocus: android.media.AudioFocusRequest? = null
    private var ducked = false
    private var resumeAfterCall = false

    private fun setCarFocusMode(car: Boolean) {
        runCatching {
            if (car) {
                player.setAudioAttributes(musicAttrs, /* handleAudioFocus = */ false)
                if (player.playWhenReady) requestCarFocus()
            } else {
                abandonCarFocus()
                player.setAudioAttributes(musicAttrs, /* handleAudioFocus = */ true)
            }
        }.onFailure { CrashLogger.log("Araba ses odağı ayarlanamadı", it) }
    }

    private fun requestCarFocus() {
        val am = getSystemService(android.media.AudioManager::class.java) ?: return
        val req = carFocus ?: android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener({ onCarFocusChange(it) }, android.os.Handler(mainLooper))
            .build().also { carFocus = it }
        // Odak bize verildiyse navigasyon susmuştur: ses kısık kalmasın
        if (am.requestAudioFocus(req) == android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED) unduck()
    }

    /** Navigasyon konuşurken ya da "Hey Novay" komut beklerken müzik kısılır. */
    private fun applyMaster() {
        crossfader.master = when {
            com.novay.sound.voice.WakeService.wantsQuiet -> 0.12f
            ducked -> 0.25f
            else -> 1f
        }
    }

    private fun unduck() {
        if (!ducked) return
        ducked = false
        applyMaster()
    }

    private fun abandonCarFocus() {
        val am = getSystemService(android.media.AudioManager::class.java) ?: return
        carFocus?.let { am.abandonAudioFocusRequest(it) }
        carFocus = null
        unduck()
    }

    private fun onCarFocusChange(change: Int) {
        val am = getSystemService(android.media.AudioManager::class.java)
        val inCall = am?.mode in setOf(
            android.media.AudioManager.MODE_IN_CALL,
            android.media.AudioManager.MODE_IN_COMMUNICATION,
            android.media.AudioManager.MODE_RINGTONE
        )
        when (change) {
            android.media.AudioManager.AUDIOFOCUS_GAIN -> {
                unduck()
                if (resumeAfterCall) { resumeAfterCall = false; player.play() }
            }
            android.media.AudioManager.AUDIOFOCUS_LOSS -> {
                // Başka bir müzik uygulaması başladı
                resumeAfterCall = false
                player.pause()
                unduck()
                carFocus = null
            }
            android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (inCall) {
                    if (player.playWhenReady) { resumeAfterCall = true; player.pause() }
                } else if (!ducked) {
                    // Navigasyon / sesli asistan: durdurma, kıs
                    ducked = true
                    applyMaster()
                }
            }
        }
    }

    private inner class PlayerListener : Player.Listener {
        /**
         * Araba Bluetooth'u / Android Auto bağlanırken ses telefondan arabaya geçer. Bu geçişte sistem
         * "ses yolu değişti" ya da "ses odağı kaybedildi" diyerek müziği durdurur. Otomatik başlatmadan
         * ya da Auto bağlantısından sonraki 30 sn içinde böyle durursa (kullanıcı basmadıysa) devam ettir.
         */
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady && effects.carMode.value) requestCarFocus()
            // Yeniden çalınıyor: kısa kopmalarda kart ekranda kalsın
            if (playWhenReady) setShowNotificationForIdlePlayer(SHOW_NOTIFICATION_FOR_IDLE_PLAYER_AFTER_STOP_OR_ERROR)
            if (playWhenReady || closing) return
            val bySwitch = reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY ||
                reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS
            if (!bySwitch) return
            lastSwitchPauseAt = System.currentTimeMillis()
            val inWindow = System.currentTimeMillis() - autoWindowAt < 30_000
            if (!inWindow || autoResumes >= 3) return
            autoResumes++
            CrashLogger.log("Araba bağlantısında müzik durdu, devam ettiriliyor (neden=$reason)", Exception("otomatik devam"))
            scope.launch {
                delay(2_500)
                if (!closing && !player.playWhenReady && player.mediaItemCount > 0) { player.prepare(); player.play() }
            }
        }


        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = updateLayout()
        override fun onRepeatModeChanged(repeatMode: Int) = updateLayout()

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            applySkipSilence()
            radioRetries = 0
            networkTries = 0
            if (mediaItem?.videoId != currentId.value) retryCount.clear()
            // Kilit ekranı sözleri için yapılan meta güncellemesi: şarkı değişmedi
            if (replacingForLyrics || (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED &&
                    mediaItem != null && mediaItem.videoId == currentId.value)) return
            // Açılışta kayıtlı sıranın geri yüklenmesi "dinleme" sayılmaz
            if (restoring) {
                trackedSong = mediaItem?.toSongOrNull()
                currentId.value = trackedSong?.id
                widget.update(trackedSong, false)
                return
            }
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) crossfader.onAutoTransition() else crossfader.cancel()
            flushListen()
            val song = mediaItem?.toSongOrNull()
            trackedSong = song
            if (player.isPlaying) playingSince = SystemClock.elapsedRealtime()
            currentId.value = song?.id
            song?.takeIf { it.isRadio }?.let { recents.addRadio(it) }
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) offline.onSongFinished(player)
            prefetchUpcoming()
            song?.takeIf { !it.isRadio }?.let { s ->
                scope.launch { library.onPlayed(s) }
            }
            startSongExtras(song)
            maybeExtendRadio()
            widget.update(song, player.isPlaying, upcoming())
            saveQueue()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            // İndirilenlerin son şarkısı bitti: internet geldiyse eski sıraya dön
            if (playbackState == Player.STATE_ENDED) offline.onSongFinished(player)
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED && !replacingForLyrics && !restoring) saveQueue()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) { closing = false; networkTries = 0; skipsInRow = 0 }
            if (isPlaying) {
                maybeAutoSleep()
                // Açılışta geri yüklenen şarkı: söz ve atlanacak bölümler henüz hazırlanmadı
                player.currentMediaItem?.toSongOrNull()?.takeIf { it.id != extrasFor }?.let { startSongExtras(it) }
                if (alarmPending) {
                    alarmPending = false
                    scope.launch { delay(3000); getSystemService(android.app.NotificationManager::class.java).cancel(ALARM_NOTIFICATION) }
                }
            }
            if (isPlaying) crossfader.onMainPlaying()
            else if (!crossfader.isHandoff && player.playbackState != Player.STATE_BUFFERING) crossfader.cancel()
            if (isPlaying) playingSince = SystemClock.elapsedRealtime() else pauseListenClock()

            // "Şarkı bitince dur" tetiklendiyse zamanlayıcıyı kapat
            if (!isPlaying && sleepTimer.state.value.endOfSong && player.playbackState == Player.STATE_READY &&
                !player.playWhenReady
            ) sleepTimer.cancel()
            widget.update(player.currentMediaItem?.toSongOrNull(), isPlaying, upcoming())
            if (!isPlaying) saveQueue()
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) = effects.attach(audioSessionId)

        override fun onPlayerError(error: PlaybackException) {
            val http = generateSequence(error.cause) { it.cause }
                .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
            // Süresi dolmuş adres kendiliğinden yenileniyor: kayda sadece düzelmeyen hatalar yazılsın
            val expired = http?.responseCode == 403 || http?.responseCode == 410
            val id = player.currentMediaItem?.videoId ?: return
            if (!(expired && !id.contains(':') && retryCount.getOrDefault(id, 0) < 2)) {
                val client = http?.dataSpec?.uri?.takeIf { it.isHierarchical }?.getQueryParameter("c")
                CrashLogger.log("Oynatma hatası" + if (http != null) " (${http.responseCode}${client?.let { ", $it" }.orEmpty()})" else "", error)
            }
            // Duraklatılmışken (ör. açılışta geri yüklenen sıra) hata olursa kendiliğinden çalmaya başlama.
            // Oynat'a basılınca şarkı yeni bağlantıyla baştan hazırlanır.
            if (!player.playWhenReady) { if (!id.contains(':')) youtube.invalidate(id); return }
            // Canlı radyo: bağlantı koptuysa birkaç kez kendiliğinden yeniden bağlan
            if (id.startsWith("radio:")) {
                if (radioRetries < 6) {
                    radioRetries++
                    val wait = 1_500L * radioRetries
                    scope.launch {
                        delay(wait)
                        if (player.currentMediaItem?.videoId != id) return@launch
                        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) player.seekToDefaultPosition()
                        player.prepare()
                        player.play()
                    }
                }
                return
            }
            // Ses çözücüsü çöktü: yeni çözücüyle aynı şarkıya devam et
            val deviceError = RetryPolicy.isDeviceError(error.errorCode)
            if (deviceError) decoderRetry.next(id, player.currentPosition)?.let { from ->
                scope.launch {
                    delay(400)
                    if (!canRetry(id)) return@launch
                    if (from != player.currentPosition) player.seekTo(from)
                    player.prepare()
                }
                return
            }
            // İnternet yok: indirilen / önbellekteki şarkılara geç (internet gelince geri döner)
            if (!deviceError && !offline.isOnline() && !offline.active) {
                scope.launch {
                    if (!offline.switchToOffline(player)) waitForNetwork(id)
                }
                return
            }
            val tries = retryCount.getOrDefault(id, 0)

            when {
                // Kısa kopma / zaman aşımı: şarkıyı atlama, kaldığı yerden yeniden dene
                networkTries < RetryPolicy.MAX_NETWORK_TRIES && RetryPolicy.isTemporary(error.cause, http?.responseCode) -> {
                    val wait = RetryPolicy.delayMs(networkTries++)
                    scope.launch {
                        delay(wait)
                        if (canRetry(id)) player.prepare()
                    }
                }
                // Süresi dolmuş/engellenmiş URL -> yeniden çöz ve kaldığı yerden devam
                tries < 2 && expired -> {
                    retryCount[id] = tries + 1
                    youtube.invalidate(id)
                    player.prepare()
                    player.play()
                }
                // YouTube bu yüklemeyi çaldırmıyor: aynı şarkının çalan kaydını bul, yoksa atla
                !id.contains(':') && com.novay.sound.data.youtube.YouTubeErrors.isUnavailable(error.cause) && replaced.add(id) -> scope.launch {
                    val song = player.currentMediaItem?.toSongOrNull()
                    val other = song?.let { kotlinx.coroutines.withTimeoutOrNull(10_000) { runCatching { youtube.replacement(it) }.getOrNull() } }
                    if (!canRetry(id)) return@launch
                    if (other == null) { skipBroken(); return@launch }
                    replaced += other.id // o da çalmazsa üçüncüsünü arama
                    val i = player.currentMediaItemIndex
                    player.replaceMediaItem(i, other.toMediaItem())
                    player.seekTo(i, 0)
                    player.prepare()
                }
                // Çözülemeyen şarkıyı atla
                else -> skipBroken()
            }
        }
    }

    /** Yerine başka kayıt aranmış şarkılar. */
    private val replaced = HashSet<String>()

    private fun skipBroken() {
        if (!player.hasNextMediaItem() || skipsInRow >= RetryPolicy.MAX_SKIPS_IN_ROW) return
        skipsInRow++
        player.seekToNextMediaItem()
        player.prepare()
        player.play()
    }

    private val decoderRetry = DecoderRetry()
    private var networkTries = 0
    private var skipsInRow = 0

    /** Şarkı hâlâ aynı, kullanıcı durdurmadı ve oynatıcı hatada bekliyor mu? */
    private fun canRetry(id: String) = !closing && player.playWhenReady &&
        player.playbackState == Player.STATE_IDLE && player.currentMediaItem?.videoId == id

    /** İnternet yok, indirilmiş şarkı da yok: bağlantı gelince kaldığı yerden devam et (en fazla 10 dk). */
    private suspend fun waitForNetwork(id: String) {
        repeat(200) {
            delay(3_000)
            if (!canRetry(id)) return
            if (offline.isOnline()) { player.prepare(); return }
        }
    }

    private var skipSilenceSetting = false
    private var radioRetries = 0

    /** "Sessizliği atla" canlı radyoda sesi kesik kesik yapar: radyoda hep kapalı. */
    private fun applySkipSilence() {
        val radio = player.currentMediaItem?.videoId?.startsWith("radio:") == true
        player.skipSilenceEnabled = skipSilenceSetting && !radio
    }

    private fun maybeExtendRadio() {
        if (!autoRadio || radioJob?.isActive == true) return
        if (player.repeatMode != Player.REPEAT_MODE_OFF || player.mediaItemCount >= 300) return
        val remaining = player.mediaItemCount - player.currentMediaItemIndex - 1
        if (remaining > 2) return
        val seed = player.currentMediaItem?.videoId?.takeIf { !it.startsWith("local:") && !it.startsWith("radio:") } ?: return

        radioJob = scope.launch {
            // Sırada olanlar ve son dinlediklerin tekrar eklenmesin
            val existing = (0 until player.mediaItemCount)
                .map { player.getMediaItemAt(it).videoId }.toSet() +
                runCatching { library.getRecent().take(25).map { it.id } }.getOrDefault(emptyList())
            val current = player.currentMediaItem?.toSongOrNull()
            val more = runCatching { youtube.radio(seed) }.getOrDefault(emptyList())
                .let { if (current != null) SongRequest.similar(current, it) else it }
                .filter { it.id !in existing }
                .take(25)
            // Liste gelirken sıra değişmiş ya da başka yerden uzatılmış olabilir
            val now = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).videoId }.toSet()
            if (seed !in now || player.mediaItemCount - player.currentMediaItemIndex - 1 > 2) return@launch
            val add = more.filter { it.id !in now }
            if (add.isNotEmpty()) player.addMediaItems(add.map { it.toMediaItem() })
        }
    }

    // ======================= Android Auto / Controller =======================

    private inner class LibraryCallback : MediaLibrarySession.Callback {

        /** ❤️ komutunu tüm denetleyicilere (bildirim, Auto, kilit ekranı) aç. */
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                .buildUpon().add(likeCommand).add(closeCommand).add(dismissedCommand)
                .add(shuffleCommand).add(repeatCommand).add(radioCommand)
                .add(lyricLaterCommand).add(lyricEarlierCommand)
                .apply { if (controller.packageName == SPEEDO_PACKAGE) add(SessionCommand(CMD_LISTEN, Bundle.EMPTY)) }.build()
            if (controller.packageName == AUTO_PACKAGE) {
                autoControllers += controller
                onCarConnected()
            }
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        override fun onDisconnected(session: MediaSession, controller: MediaSession.ControllerInfo) {
            if (autoControllers.remove(controller) && autoControllers.isEmpty()) effects.carMode.value = false
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                CMD_LIKE -> toggleLikeCurrent()
                CMD_CLOSE -> closePlayback()
                CMD_SHUFFLE -> player.shuffleModeEnabled = !player.shuffleModeEnabled
                CMD_REPEAT -> player.repeatMode = when (player.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
                CMD_RADIO -> startRadioFromCurrent()
                CMD_LISTEN -> if (!com.novay.sound.voice.WakeService.listenNow())
                    return Futures.immediateFuture(SessionResult(androidx.media3.session.SessionError.ERROR_INVALID_STATE))
                CMD_LYRIC_LATER -> shiftCarLyrics(-LYRIC_STEP_MS)
                CMD_LYRIC_EARLIER -> shiftCarLyrics(LYRIC_STEP_MS)
                androidx.media3.session.MediaNotification.NOTIFICATION_DISMISSED_EVENT_KEY -> repostNotification()
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        /** Kök + Android Auto ipuçları (arama desteği, liste/ızgara görünümü). */
        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val extras = Bundle().apply {
                putBoolean("android.media.browse.SEARCH_SUPPORTED", true)
                putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 1) // liste
                putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 1)  // liste
            }
            return Futures.immediateFuture(
                LibraryResult.ofItem(tree.root, LibraryParams.Builder().setExtras(extras).build())
            )
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            val all = tree.children(parentId)
            val paged = if (pageSize in 1 until Int.MAX_VALUE) {
                all.drop(page * pageSize).take(pageSize)
            } else all
            LibraryResult.ofItemList(paged, params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> = scope.future {
            tree.item(mediaId)?.let { LibraryResult.ofItem(it, null) }
                ?: LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
        }

        // ---- Android Auto arama çubuğu ----
        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> = scope.future {
            // Yazarken her harfte arama gelir: sadece son hali kaydedilsin
            searchSaveJob?.cancel()
            searchSaveJob = scope.launch { delay(1_500); recents.addSearch(query) }
            session.notifySearchResultChanged(browser, query, 20, params)
            // Auto'da 🔍 ile söylenen komut: listeyi göstermenin yanında en iyi sonucu hemen çal
            if (browser.packageName == AUTO_PACKAGE && flags.on(Toggle.AUTO_SEARCH_PLAY) && query.isNotBlank()) {
                // Klavyeyle yazarken her harfte arama gelir: yazma bitene kadar (1,5 sn) bekle, sadece sonuncusunu çal
                searchPlayJob?.cancel()
                searchPlayJob = scope.launch {
                    delay(1_500)
                    runCatching {
                        val r = playFromSearch(query)
                        if (r.mediaItems.isNotEmpty()) {
                            offline.reset()
                            player.setMediaItems(r.mediaItems, r.startIndex, r.startPositionMs)
                            player.prepare()
                            player.play()
                        }
                    }.onFailure { if (it !is kotlinx.coroutines.CancellationException) CrashLogger.log("Sesli arama çalınamadı: $query", it) }
                }
            }
            LibraryResult.ofVoid()
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            // Auto'da başlıklarla gruplu: Radyolar / Şarkılar / Sanatçılar
            val stations = async { runCatching { findStations(query).take(3) }.getOrDefault(emptyList()) }
            val songs = async { searchSongs(query) }
            val artists = async { runCatching { youtube.searchArtists(query).take(3) }.getOrDefault(emptyList()) }
            val items = stations.await().map { it.toMediaItem().withGroup("Radyolar") } +
                songs.await().map { it.toMediaItem().withGroup("Şarkılar") } +
                artists.await().map { a ->
                    tree.action(LibraryTree.ARTIST_PREFIX + a.name, a.name, "Sanatçının şarkıları").withGroup("Sanatçılar")
                }
            LibraryResult.ofItemList(items, params)
        }

        // ---- Kuyruğa ekleme (telefon arayüzü, Auto, sesli komut) ----
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> = scope.future {
            val items = itemsToAdd(mediaItems)
            val c = cast
            if (c != null && c.isCasting) c.resolve(items.take(CastController.MAX_ITEMS)).toMutableList() else items
        }

        private suspend fun itemsToAdd(mediaItems: List<MediaItem>): MutableList<MediaItem> {
            val query = mediaItems.singleOrNull()?.requestMetadata?.searchQuery
            return if (query != null) playFromSearch(query).mediaItems.toMutableList()
            else resolve(mediaItems).toMutableList()
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<MediaItemsWithStartPosition> = scope.future {
            forCast(itemsToSet(mediaItems, startIndex, startPositionMs))
        }

        /** Chromecast açıkken seçilen şarkıdan başlayarak gerçek ses adreslerini hazırla. */
        private suspend fun forCast(r: MediaItemsWithStartPosition): MediaItemsWithStartPosition {
            val c = cast?.takeIf { it.isCasting } ?: return r
            val start = r.startIndex.coerceIn(0, maxOf(0, r.mediaItems.lastIndex))
            val wanted = r.mediaItems.drop(start).take(CastController.MAX_ITEMS)
            val ready = c.resolve(wanted)
            if (ready.isEmpty()) VoiceFeedback.messages.tryEmit("Bu şarkı Chromecast'e gönderilemedi")
            val same = ready.firstOrNull()?.videoId == wanted.firstOrNull()?.videoId
            return MediaItemsWithStartPosition(ready, 0, if (same) r.startPositionMs else C.TIME_UNSET)
        }

        private suspend fun itemsToSet(
            mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long
        ): MediaItemsWithStartPosition {
            searchPlayJob?.cancel() // listeden seçilen şarkıyı sesli aramanın otomatik çalması ezmesin
            offline.reset() // kullanıcı yeni bir şey seçti: çevrimdışı moddan eski sıraya dönme
            val single = mediaItems.singleOrNull()
            if (single != null) {
                // Sesli komut: "Ok Google, Novay Sound'da Sezen Aksu çal"
                val query = single.requestMetadata.searchQuery
                if (query != null || single.mediaId.isEmpty()) {
                    return playOrKeep(query.orEmpty())
                }
                actionItems(single.mediaId)?.let { return it }
                // Android Auto'da listeden şarkı seçildi -> tüm listeyi kuyruğa al
                val parent = single.mediaId.substringBeforeLast('/', "")
                if (parent.isNotEmpty()) {
                    val songs = tree.songsOf(parent)
                    val index = songs.indexOfFirst { it.id == single.videoId }
                    if (index >= 0) {
                        return MediaItemsWithStartPosition(
                            songs.map { it.toMediaItem() }, index, C.TIME_UNSET
                        )
                    }
                }
            }
            return MediaItemsWithStartPosition(resolve(mediaItems), startIndex, startPositionMs)
        }

        /** Bluetooth/araçta "oynat" tuşu, uygulama kapalıyken: son çalınanlardan devam. */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean
        ): ListenableFuture<MediaItemsWithStartPosition> = scope.future {
            // Android, kapatılan uygulamanın yerine "devam et" kartı koymak için sorar: ✕ sonrası kart istenmiyor
            if (!isForPlayback) throw UnsupportedOperationException("Devam kartı kapalı")
            queueStore.load()?.let { q ->
                return@future MediaItemsWithStartPosition(
                    q.songs.map { it.toMediaItem() }, q.index.coerceIn(0, q.songs.lastIndex), q.positionMs
                )
            }
            val recent = library.getRecent().take(50)
            MediaItemsWithStartPosition(recent.map { it.toMediaItem() }, 0, C.TIME_UNSET)
        }
    }

    // ======================= Yardımcılar =======================

    /**
     * Controller'dan gelen MediaItem'lar URI'siz gelir (güvenlik gereği Media3 siler).
     * Başlık varsa ondan, yoksa DB'den, o da yoksa YouTube'dan yeniden kurulur.
     */
    private suspend fun resolve(items: List<MediaItem>): List<MediaItem> = items.mapNotNull { item ->
        val song = item.toSongOrNull()
            ?: library.getSong(item.videoId)
            ?: runCatching { youtube.getSong(item.videoId) }.getOrNull()
        song?.toMediaItem()
    }

    private suspend fun searchSongs(query: String): List<Song> =
        runCatching { youtube.search(query).songs }
            .getOrElse { library.searchLocal(query) } // internet yoksa kitaplıkta ara
            .ifEmpty { library.searchLocal(query) }

    /** Auto'daki "Devam et", "Favorileri karıştır" ve ruh hali öğeleri. */
    private suspend fun actionItems(mediaId: String): MediaItemsWithStartPosition? = when {
        mediaId == LibraryTree.RESUME -> queueStore.load()?.let { q ->
            MediaItemsWithStartPosition(q.songs.map { it.toMediaItem() }, q.index.coerceIn(0, q.songs.lastIndex), q.positionMs)
        }
        mediaId == LibraryTree.SHUFFLE_FAV -> list(hidden.filter(library.getFavorites()).shuffled().ifEmpty { library.getRecent() })
        mediaId.startsWith(LibraryTree.TRIP_PREFIX) ->
            mediaId.removePrefix(LibraryTree.TRIP_PREFIX).toIntOrNull()
                ?.let { m -> runCatching { generator.byDuration(m) }.getOrDefault(emptyList()).takeIf { it.isNotEmpty() } }
                ?.let { list(it) }
        mediaId.startsWith(LibraryTree.MIX_PREFIX) ->
            runCatching { generator.mixSongs(mediaId.removePrefix(LibraryTree.MIX_PREFIX)) }.getOrDefault(emptyList())
                .takeIf { it.isNotEmpty() }?.let { list(it) }
        mediaId.startsWith(LibraryTree.SEARCH_PREFIX) -> playFromSearch(mediaId.removePrefix(LibraryTree.SEARCH_PREFIX))
        mediaId.startsWith(LibraryTree.ARTIST_PREFIX) -> {
            val name = mediaId.removePrefix(LibraryTree.ARTIST_PREFIX)
            list(searchSongs(name).filter { it.artist.contains(name, ignoreCase = true) }.ifEmpty { searchSongs(name) })
        }
        mediaId.startsWith(LibraryTree.MOOD_PREFIX) ->
            runCatching { com.novay.sound.data.smart.Mood.valueOf(mediaId.removePrefix(LibraryTree.MOOD_PREFIX)) }.getOrNull()
                ?.let { list(tree.moodSongs(it)) }
        else -> null
    }

    private fun list(songs: List<Song>) = MediaItemsWithStartPosition(songs.map { it.toMediaItem() }, 0, C.TIME_UNSET)

    private suspend fun findStations(query: String): List<Song> {
        val key = com.novay.sound.data.radio.radioKey(query)
        if (key.length < 2) return emptyList()
        val fav = radio.favorites.value.filter { com.novay.sound.data.radio.radioKey(it.title).contains(key) }
        if (fav.isNotEmpty()) return fav
        return runCatching { radio.search(com.novay.sound.data.radio.RadioCountry.TR, query) }.getOrDefault(emptyList())
            .ifEmpty { runCatching { radio.search(com.novay.sound.data.radio.RadioCountry.DE, query) }.getOrDefault(emptyList()) }
    }

    private suspend fun playOrKeep(query: String): MediaItemsWithStartPosition {
        val found = playFromSearch(query)
        if (found.mediaItems.isNotEmpty()) return found
        VoiceFeedback.messages.tryEmit("\"$query\" bulunamadı")
        // Sonuç yoksa çalan sıra silinmesin
        return MediaItemsWithStartPosition(
            (0 until player.mediaItemCount).map { player.getMediaItemAt(it) },
            player.currentMediaItemIndex, player.currentPosition
        )
    }

    /**
     * Sesli komut: "Hey Google, Novay'da …"
     *  - boş / "favorilerimi çal" -> karışık favoriler   - "indirilenler" -> çevrimdışı
     *  - "türkü", "karadeniz", "spor"… -> ruh hali listesi
     *  - "<liste adı>" -> kendi çalma listen
     *  - "TRT FM aç", "Power radyo" -> radyo istasyonu
     *  - "Tarkan radyosu" -> o sanatçı/şarkıdan sonsuz radyo
     *  - "Tarkan çal" -> sanatçının şarkıları   - "Tarkan'dan Kuzu Kuzu" -> o şarkı, sonra benzerleri
     */
    private suspend fun playFromSearch(query: String): MediaItemsWithStartPosition {
        val tr = java.util.Locale.forLanguageTag("tr")
        val q = VoiceCommand.normalize(query)
        if (VoiceCommand.isFavorites(q)) return list(library.getFavorites().shuffled().ifEmpty { library.getRecent() })
        if (VoiceCommand.isOffline(q)) return list(tree.songsOf(LibraryTree.OFFLINE).shuffled())
        if (VoiceCommand.isResume(q)) actionItems(LibraryTree.RESUME)?.let { return it }

        VoiceCommand.mood(q)?.let { mood -> tree.moodSongs(mood).takeIf { it.isNotEmpty() }?.let { return list(it) } }

        // Sesli asistan: "bana 90'lardan hareketli türkçe pop çal", "tarkan gibi şarkılar"
        SmartQuery.parse(query)?.let { req ->
            val sim = req.similarTo
            if (sim != null) {
                val seed = searchSongs(sim).firstOrNull()
                if (seed != null) return list(listOf(seed) + SongRequest.similar(seed, runCatching { youtube.radio(seed.id) }.getOrDefault(emptyList())))
            } else {
                val songs = searchSongs(req.searchQuery())
                if (songs.isNotEmpty()) return list(hidden.filter(songs).ifEmpty { songs }.shuffled())
            }
        }

        // "Tarkan'ın şarkılarını çal": sanatçının şarkıları, karışık
        VoiceCommand.artist(q)?.let { names ->
            val found = searchSongs(names.first())
            val own = found.filter { s -> names.any { s.artist.lowercase(tr).contains(it) || s.title.lowercase(tr).startsWith(it) } }
            // "Tarkan'ın Kuzu Kuzu şarkısını çal": sanatçı değil, tek şarkı
            if (own.isEmpty() && SongRequest.query(q) != q) return songThenSimilar(q)
            (own.ifEmpty { found }).takeIf { it.isNotEmpty() }?.let { return list(it.shuffled()) }
        }

        library.getPlaylists().firstOrNull { q == it.playlist.name.lowercase(tr) || (it.playlist.name.length > 3 && q.contains(it.playlist.name.lowercase(tr))) }
            ?.let { p -> library.getPlaylistSongs(p.playlist.id).takeIf { it.isNotEmpty() }?.let { return list(it) } }

        if (VoiceCommand.isRadio(q)) {
            findStations(VoiceCommand.stationQuery(q)).firstOrNull()?.let { return list(listOf(it)) }
            // İstasyon değilse: sanatçı/şarkıdan sonsuz radyo
            val seed = VoiceCommand.seedQuery(q).takeIf { it.isNotBlank() }?.let { searchSongs(it).firstOrNull() }
            if (seed != null) {
                val rest = runCatching { youtube.radio(seed.id) }.getOrDefault(emptyList())
                return list(listOf(seed) + SongRequest.similar(seed, rest))
            }
        }
        return songThenSimilar(q.ifBlank { query })
    }

    /** Şarkı istendi: önce o, arkasından benzerleri. Sadece sanatçı söylendiyse onun şarkıları. */
    private suspend fun songThenSimilar(q: String): MediaItemsWithStartPosition {
        val found = searchSongs(SongRequest.query(q))
        val top = found.firstOrNull() ?: return list(found)
        if (VoiceQueue.isArtistOnly(q, top)) return list(VoiceQueue.build(found, emptyList()))
        val seed = SongRequest.pick(q, found) ?: top
        // Benzerler gecikirse müzik beklemesin: sıra bitince "Sonsuz radyo" zaten ekler
        // (ağ isteği yarıda kesilemediği için ayrı işte: 6 sn dolunca onu beklemeden devam edilir)
        val radio = scope.async { runCatching { youtube.radio(seed.id) }.getOrDefault(emptyList()) }
        val similar = kotlinx.coroutines.withTimeoutOrNull(6_000) { radio.await() }.orEmpty()
        return list(VoiceQueue.build(listOf(seed) + found.filter { it.id != seed.id }, similar))
    }
}
