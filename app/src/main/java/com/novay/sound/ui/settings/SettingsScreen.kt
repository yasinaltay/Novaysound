package com.novay.sound.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.novay.sound.ui.theme.ACCENTS
import com.novay.sound.ui.theme.BrandGradient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Slider
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.SimpleCache
import com.novay.sound.BuildConfig
import com.novay.sound.R
import com.novay.sound.backup.AutoBackupWorker
import com.novay.sound.data.settings.AppSettings
import com.novay.sound.data.settings.SettingsRepository
import com.novay.sound.data.settings.ThemeMode
import com.novay.sound.data.settings.AudioQuality
import com.novay.sound.data.settings.Toggle
import com.novay.sound.alarm.AlarmScheduler
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import com.novay.sound.di.CacheModule
import com.novay.sound.di.DownloadCache
import com.novay.sound.di.PlaybackCache
import com.novay.sound.ui.theme.BrandTitle
import com.novay.sound.util.CrashLogger
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(UnstableApi::class)
@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: SettingsRepository,
    @PlaybackCache private val cache: SimpleCache,
    @DownloadCache private val downloadCache: SimpleCache,
    private val okHttp: okhttp3.OkHttpClient,
    private val concerts: com.novay.sound.data.concerts.ConcertRepository,
    val hidden: com.novay.sound.data.hidden.HiddenRepository
) : ViewModel() {
    val concertResult = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    fun saveConcertKey(key: String) = viewModelScope.launch {
        if (key.isBlank()) { repo.setTicketmasterKey(""); concertResult.value = null; return@launch }
        concertResult.value = "Kontrol ediliyor…"
        val err = concerts.test(key)
        if (err == null) {
            repo.setTicketmasterKey(key)
            com.novay.sound.data.follow.NewReleaseWorker.schedule(context)
            concertResult.value = "Kaydedildi ✓ Takip ettiğin sanatçıların konserleri günde bir kontrol edilir"
        } else concertResult.value = err
    }
    fun setBtDevices(addrs: Set<String>) = viewModelScope.launch { repo.setBtDevices(addrs) }

    val telegramResult = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    fun saveTelegram(token: String, chat: String) = viewModelScope.launch {
        repo.setTelegram(token, chat)
        telegramResult.value = "Gönderiliyor…"
        val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.novay.sound.util.TelegramReporter.send(okHttp, token.trim(), chat.trim(), "✅ Novay Sound hata bildirimleri bu sohbete gelecek.")
        }
        telegramResult.value = if (ok) "Test mesajı gönderildi ✓" else "Gönderilemedi: token veya chat ID hatalı"
    }
    val settings = repo.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())
    val cacheBytes: Long get() = runCatching { cache.cacheSpace }.getOrDefault(0L)
    val downloadBytes: Long get() = runCatching { downloadCache.cacheSpace }.getOrDefault(0L)

    fun setTheme(mode: ThemeMode) = viewModelScope.launch { repo.setThemeMode(mode) }
    fun setPureBlack(on: Boolean) = viewModelScope.launch { repo.setPureBlack(on) }
    fun setArtworkColors(on: Boolean) = viewModelScope.launch { repo.setArtworkColors(on) }
    fun setSponsorBlock(on: Boolean) = viewModelScope.launch { repo.setSponsorBlock(on) }
    fun setQuality(q: AudioQuality) = viewModelScope.launch { repo.setAudioQuality(q) }
    fun setWifiOnly(on: Boolean) = viewModelScope.launch { repo.setWifiOnlyDownloads(on) }
    fun setCrossfade(sec: Int) = viewModelScope.launch { repo.setCrossfade(sec) }
    fun setAutoUpdate(on: Boolean) = viewModelScope.launch { repo.setAutoUpdateCheck(on) }

    fun enableAutoBackup(folder: Uri) = viewModelScope.launch {
        context.contentResolver.takePersistableUriPermission(
            folder, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
        repo.setAutoBackup(true, folder.toString())
        AutoBackupWorker.schedule(context, true)
        AutoBackupWorker.runNow(context)
    }

    fun disableAutoBackup() = viewModelScope.launch {
        repo.setAutoBackup(false, null)
        AutoBackupWorker.schedule(context, false)
    }

    fun backupNow() = AutoBackupWorker.runNow(context)

    fun setToggle(t: Toggle, on: Boolean) = viewModelScope.launch {
        repo.setToggle(t, on)
        if (t == Toggle.ALARM) AlarmScheduler.reschedule(context)
    }

    fun setInt(name: String, v: Int) = viewModelScope.launch {
        repo.setInt(name, v)
        if (name.startsWith("alarm_")) AlarmScheduler.reschedule(context)
    }

    fun setAlarmSource(src: String) = viewModelScope.launch { repo.setAlarmSource(src) }

    fun clearCache() = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        cache.keys.toList().forEach { runCatching { cache.removeResource(it) } }
    }
}

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenStats: () -> Unit,
    onCheckUpdate: () -> Unit,
    vm: SettingsViewModel = hiltViewModel()
) {
    val s by vm.settings.collectAsStateWithLifecycle()
    var showLog by rememberSaveable { mutableStateOf(false) }
    var showTime by rememberSaveable { mutableStateOf(false) }
    var cleared by rememberSaveable { mutableStateOf(false) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(vm::enableAutoBackup)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Geri") }
            Text("Ayarlar", style = MaterialTheme.typography.headlineSmall)
        }

        SettingsCard("Görünüm", Icons.Default.Palette, "Tema ve renkler") {
            Text("Tema", style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(8.dp))
            val icons = mapOf(
                ThemeMode.SYSTEM to Icons.Default.BrightnessAuto,
                ThemeMode.LIGHT to Icons.Default.LightMode,
                ThemeMode.DARK to Icons.Default.DarkMode
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { i, mode ->
                    SegmentedButton(
                        selected = s.themeMode == mode,
                        onClick = { vm.setTheme(mode) },
                        shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                        icon = { if (s.themeMode != mode) Icon(icons.getValue(mode), null, Modifier.size(18.dp)) },
                        label = { Text(mode.label, maxLines = 1, softWrap = false) }
                    )
                }
            }
            SwitchRow("Saf siyah (AMOLED)", "Karanlık temada tam siyah zemin, pil tasarrufu", s.pureBlack, vm::setPureBlack)
            AccentPicker(s, vm)
            SwitchRow(Toggle.BLUR_BG.title, Toggle.BLUR_BG.subtitle, s.on(Toggle.BLUR_BG)) { vm.setToggle(Toggle.BLUR_BG, it) }
        }

        @Composable
        fun toggles(vararg list: Toggle) = list.forEach { t -> SwitchRow(t.title, t.subtitle, s.on(t)) { vm.setToggle(t, it) } }
        SettingsCard("Çalma", Icons.Default.PlayCircle, "Sonsuz radyo, arka planda çalma") {
            toggles(Toggle.KEEP_PLAYING, Toggle.AUTO_RADIO, Toggle.SKIP_SILENCE, Toggle.AUTO_DL_LIKED)
        }
        SettingsCard("Ana sayfa", Icons.Default.Home, "Hangi bölümler görünsün") {
            toggles(Toggle.SHOW_SMART, Toggle.SHOW_MOODS, Toggle.SHOW_QUICK, Toggle.SHOW_TRENDING)
        }
        SettingsCard("Şarkı sözleri", Icons.Default.Lyrics, "Çeviri, öğrenme modu, kilit ekranı") {
            toggles(Toggle.LYRICS_TRANSLATE, Toggle.LEARN_MODE, Toggle.LOCK_LYRICS)
        }
        SettingsCard("Arama ve geçmiş", Icons.Default.Search, "Başlıklar, kopyalar, istatistik kaydı") {
            toggles(Toggle.CLEAN_TITLES, Toggle.DEDUPE, Toggle.SEARCH_HISTORY, Toggle.RECORD_STATS)
        }

        SettingsCard("Android Auto", Icons.Default.DirectionsCar, "Sözler, hız, otomatik çalma") {
            listOf(Toggle.AUTO_PLAY_CAR, Toggle.CAR_SOUND, Toggle.AUTO_SEARCH_PLAY)
                .forEach { t -> SwitchRow(t.title, t.subtitle, s.on(t)) { vm.setToggle(t, it) } }
            SwitchRow(Toggle.AUTO_LYRICS.title, Toggle.AUTO_LYRICS.subtitle, s.on(Toggle.AUTO_LYRICS)) { vm.setToggle(Toggle.AUTO_LYRICS, it) }
            if (s.on(Toggle.AUTO_LYRICS)) {
                ChipRow("Söz nerede görünsün", listOf(1, 0), s.autoLyricsStyle,
                    { if (it == 1) "Başlık satırında (büyük)" else "Alt satırda" }) { vm.setInt("auto_lyrics_style", it) }
                ChipRow("Arabada söz zamanı (hep geç ya da hep erken geliyorsa)", listOf(-2000, -1000, -500, 0, 500, 1000, 2000), s.autoLyricsShift,
                    { v -> val sn = "%.1f".format(kotlin.math.abs(v) / 1000f)
                        if (v == 0) "Normal" else if (v > 0) "$sn sn erken" else "$sn sn geç" }) { vm.setInt("auto_lyrics_shift", it) }
            }
            SpeedToggleRow(s.on(Toggle.AUTO_SPEED)) { vm.setToggle(Toggle.AUTO_SPEED, it) }
            if (s.on(Toggle.AUTO_SPEED)) {
                ChipRow("Hız nerede görünsün", listOf(2, 1, 0), s.autoSpeedStyle,
                    { when (it) { 2 -> "Kapakta (büyük)"; 1 -> "Başlık satırında"; else -> "Alt satırda" } }) { vm.setInt("auto_speed_style", it) }
            }
        }

        SettingsCard("Bluetooth", Icons.Default.Bluetooth, "Araba ya da kulaklık bağlanınca çal") { BluetoothSection(s, vm) }

        SettingsCard("Uyku ve alarm", Icons.Default.Alarm, "Zamanlayıcı ve müzikli alarm") {
            SwitchRow(Toggle.AUTO_SLEEP.title, Toggle.AUTO_SLEEP.subtitle, s.on(Toggle.AUTO_SLEEP)) { vm.setToggle(Toggle.AUTO_SLEEP, it) }
            if (s.on(Toggle.AUTO_SLEEP)) {
                ChipRow("Şu saatten sonra", listOf(21, 22, 23, 0), s.autoSleepHour, { "%02d:00".format(it) }) { vm.setInt("auto_sleep_hour", it) }
                ChipRow("Kaç dakika sonra dursun", listOf(15, 30, 45, 60, 90), s.autoSleepMinutes, { "$it dk" }) { vm.setInt("auto_sleep_minutes", it) }
            }
            SwitchRow(Toggle.ALARM.title, Toggle.ALARM.subtitle, s.on(Toggle.ALARM)) { vm.setToggle(Toggle.ALARM, it) }
            if (s.on(Toggle.ALARM)) {
                LinkRow("Alarm saati", "%02d:%02d • her gün".format(s.alarmHour, s.alarmMinute)) { showTime = true }
                ChipRow("Ne çalsın", listOf("FAVORITES", "DISCOVER"), s.alarmSource,
                    { if (it == "FAVORITES") "Favoriler (karışık)" else "Haftalık keşif" }) { vm.setAlarmSource(it) }
            }
        }

        SettingsCard("Ses", Icons.Default.GraphicEq, "Kalite, ekolayzer, şarkı geçişi") {
            LinkRow("Ekolayzer ve ses dengeleme", if (s.eqEnabled) "Açık" else "Kapalı", onOpenEqualizer)
            Text("Ses kalitesi", style = MaterialTheme.typography.bodyLarge)
            Text(
                when (s.audioQuality) {
                    AudioQuality.AUTO -> "Wi-Fi'da yüksek, mobil veride düşük (veri tasarrufu)"
                    AudioQuality.HIGH -> "Her zaman en yüksek (~130-160 kbps)"
                    AudioQuality.LOW -> "Her zaman düşük (~50-70 kbps, az veri)"
                }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                AudioQuality.entries.forEachIndexed { i, q ->
                    SegmentedButton(
                        selected = s.audioQuality == q, onClick = { vm.setQuality(q) },
                        shape = SegmentedButtonDefaults.itemShape(i, AudioQuality.entries.size),
                        label = { Text(q.label, maxLines = 1, softWrap = false) }
                    )
                }
            }
            SwitchRow("İndirmeler sadece Wi-Fi'da", "Mobil veride indirmeler bekler", s.wifiOnlyDownloads, vm::setWifiOnly)
            Text("Şarkılar arası geçiş (crossfade)", style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(top = 8.dp))
            Text(if (s.crossfadeSec == 0) "Kapalı" else "${s.crossfadeSec} saniye",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            var fade by remember(s.crossfadeSec) { mutableFloatStateOf(s.crossfadeSec.toFloat()) }
            Slider(
                value = fade, onValueChange = { fade = it }, valueRange = 0f..12f, steps = 11,
                onValueChangeFinished = { vm.setCrossfade(fade.toInt()) }
            )
            Text("Ses yükseltme", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
            Text(if (s.boostDb == 0) "Kapalı" else "+${s.boostDb} dB (sesi zayıf şarkılar/kulaklıklar için)",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            var boost by remember(s.boostDb) { mutableFloatStateOf(s.boostDb.toFloat()) }
            Slider(value = boost, onValueChange = { boost = it }, valueRange = 0f..6f, steps = 5,
                onValueChangeFinished = { vm.setInt("boost_db", boost.toInt()) })
            SwitchRow(Toggle.EQ_PER_DEVICE.title, Toggle.EQ_PER_DEVICE.subtitle, s.on(Toggle.EQ_PER_DEVICE)) {
                vm.setToggle(Toggle.EQ_PER_DEVICE, it)
            }
            SwitchRow("SponsorBlock", "Klip videolarındaki konuşma, sponsor ve müzik dışı kısımları atla",
                s.sponsorBlock, vm::setSponsorBlock)
        }

        SettingsCard("Kitaplık", Icons.Default.LibraryMusic, "İstatistik, yedek, gizlenenler") {
            LinkRow("İstatistikler", "En çok dinlediklerin, dinleme süresi", onOpenStats)
            HiddenSection(vm)
            SwitchRow(
                "Haftalık otomatik yedek",
                if (s.autoBackup) "Klasör: ${Uri.parse(s.backupFolder.orEmpty()).lastPathSegment?.substringAfterLast(':').orEmpty()}"
                else "Seçtiğin klasöre her hafta JSON yedek",
                s.autoBackup
            ) { on -> if (on) folderPicker.launch(null) else vm.disableAutoBackup() }
            if (s.autoBackup) TextButton(onClick = vm::backupNow) { Text("Şimdi yedekle") }
        }

        SettingsCard("Depolama", Icons.Default.Storage, "İndirilenler ve önbellek") {
            Text("İndirilenler: %.0f MB".format(vm.downloadBytes / 1_048_576.0), style = MaterialTheme.typography.bodyLarge)
            Text(
                "Otomatik önbellek: %.0f MB / %d MB".format(vm.cacheBytes / 1_048_576.0, s.cacheSizeMb),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ChipRow("Önbellek boyutu (yeniden başlatınca geçerli)", listOf(512, 1024, 2048, 5120, 10240), s.cacheSizeMb,
                { if (it < 1024) "$it MB" else "${it / 1024} GB" }) { vm.setInt("cache_size_mb", it) }
            TextButton(onClick = { vm.clearCache(); cleared = true }) {
                Text(if (cleared) "Önbellek temizlendi ✓" else "Otomatik önbelleği temizle (indirilenler kalır)")
            }
        }

        SettingsCard("Uygulama", Icons.Default.Info, "Güncelleme, hata kaydı, bildirimler") {
            SwitchRow("Açılışta güncelleme denetle", "GitHub'da yeni sürüm varsa haber ver", s.autoUpdateCheck, vm::setAutoUpdate)
            LinkRow("Şimdi güncelleme denetle", "Sürüm ${BuildConfig.VERSION_NAME}", onCheckUpdate)
            LinkRow("Hata kaydı", "Çökme ve hata ayrıntıları", { showLog = true })
            TelegramSection(s, vm)
            ConcertSection(s, vm)
        }

        Column(
            Modifier.fillMaxWidth().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Image(painterResource(R.drawable.logo_mark), null, Modifier.size(72.dp))
            BrandTitle()
            Text("Sürüm ${BuildConfig.VERSION_NAME}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (showLog) CrashLogDialog(onDismiss = { showLog = false })
    if (showTime) {
        val state = rememberTimePickerState(s.alarmHour, s.alarmMinute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTime = false },
            title = { Text("Alarm saati") },
            text = { TimePicker(state = state) },
            confirmButton = {
                TextButton(onClick = {
                    vm.setInt("alarm_hour", state.hour); vm.setInt("alarm_minute", state.minute); showTime = false
                }) { Text("Kaydet") }
            },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text("İptal") } }
        )
    }
}

@Composable
private fun <T> ChipRow(label: String, options: List<T>, selected: T, text: (T) -> String, onSelect: (T) -> Unit) {
    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp))
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options.size) { i ->
            val o = options[i]
            FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(text(o), maxLines = 1) })
        }
    }
}

@Composable
private fun CrashLogDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var log by rememberSaveable { mutableStateOf(CrashLogger.read()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hata kaydı") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text(log.ifBlank { "Kayıtlı hata yok 🎉" }, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            }
        },
        // Dört yazılı düğme sığmıyordu: paylaş/kopyala/temizle simge, "Kapat" ayrı
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kapat") } },
        dismissButton = {
            if (log.isNotBlank()) Row {
                IconButton(onClick = {
                    context.startActivity(Intent.createChooser(
                        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, log), "Hata kaydını paylaş"
                    ))
                }) { Icon(Icons.Default.Share, "Paylaş") }
                IconButton(onClick = { clipboard.setText(AnnotatedString(log)) }) { Icon(Icons.Default.ContentCopy, "Kopyala") }
                IconButton(onClick = { CrashLogger.clear(); log = "" }) { Icon(Icons.Default.DeleteOutline, "Temizle") }
            }
        }
    )
}

/** Dokununca açılan bölüm: ayarlar tek bakışta görünür, aranan bölüm hızlı bulunur. */
@Composable
private fun SettingsCard(
    title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, summary: String, content: @Composable () -> Unit
) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, label = "ok")
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.layout.Box(
                Modifier.size(40.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) { Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Default.ExpandMore, if (open) "Kapat" else "Aç", Modifier.rotate(turn),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        androidx.compose.animation.AnimatedVisibility(open) {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) { content() }
        }
    }
}

/** Vurgu rengi: kapaktan otomatik ya da sabit bir renk. */
@Composable
private fun AccentPicker(s: AppSettings, vm: SettingsViewModel) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Text("Vurgu rengi", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 12.dp))
    Text(if (s.artworkColors) "Çalan şarkının kapağından alınır" else (ACCENTS.getOrNull(s.accentColor) ?: ACCENTS[0]).label,
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        @Composable
        fun dot(brush: androidx.compose.ui.graphics.Brush, label: String, selected: Boolean, onClick: () -> Unit) =
            androidx.compose.foundation.layout.Box(
                Modifier.size(48.dp).clip(CircleShape)
                    .selectable(selected = selected, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick)
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.foundation.layout.Box(Modifier.size(38.dp).background(brush, CircleShape), contentAlignment = Alignment.Center) {
                    if (selected) Icon(Icons.Default.Check, null, tint = if (dark) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White)
                }
            }
        dot(BrandGradient, "Kapaktan", s.artworkColors) { vm.setArtworkColors(true) }
        ACCENTS.forEachIndexed { i, a ->
            dot(androidx.compose.ui.graphics.SolidColor(if (dark) a.dark else a.light), a.label, !s.artworkColors && s.accentColor == i) {
                vm.setInt("accent_color", i); vm.setArtworkColors(false)
            }
        }
    }
}

/** "Bir daha önerme" denilenler: buradan geri alınır. */
@Composable
private fun HiddenSection(vm: SettingsViewModel) {
    val h by vm.hidden.list.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    LinkRow("Gizlenenler", if (h.isEmpty) "Gizlenen şarkı ya da sanatçı yok" else "${h.songs.size} şarkı, ${h.artists.size} sanatçı") { open = !open }
    if (!open) return
    @Composable
    fun row(text: String, onShow: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        TextButton(onClick = onShow) { Text("Geri al") }
    }
    h.artists.forEach { a -> row(a) { vm.hidden.showArtist(a) } }
    h.songs.forEach { x -> row("${x.title} · ${x.artist}") { vm.hidden.showSong(x.id) } }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun LinkRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}


/** Araba/kulaklık bağlanınca otomatik çalma: izinler + cihaz seçimi. */
@android.annotation.SuppressLint("MissingPermission")
@Composable
private fun BluetoothSection(s: AppSettings, vm: SettingsViewModel) {
    val context = LocalContext.current
    val btPermission = if (android.os.Build.VERSION.SDK_INT >= 31) android.Manifest.permission.BLUETOOTH_CONNECT else null
    fun granted() = btPermission == null ||
        androidx.core.content.ContextCompat.checkSelfPermission(context, btPermission) == android.content.pm.PackageManager.PERMISSION_GRANTED
    var hasPerm by remember { mutableStateOf(granted()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasPerm = it }

    SwitchRow(Toggle.AUTO_PLAY_BT.title, Toggle.AUTO_PLAY_BT.subtitle, s.on(Toggle.AUTO_PLAY_BT)) { on ->
        vm.setToggle(Toggle.AUTO_PLAY_BT, on)
        if (on) {
            if (!hasPerm && btPermission != null) launcher.launch(btPermission)
            // Arka planda başlatabilmek için pil optimizasyonundan muafiyet
            val pm = context.getSystemService(android.os.PowerManager::class.java)
            if (!pm.isIgnoringBatteryOptimizations(context.packageName)) {
                runCatching {
                    context.startActivity(android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        android.net.Uri.parse("package:${context.packageName}")))
                }
            }
        }
    }
    if (!s.on(Toggle.AUTO_PLAY_BT)) return
    if (!hasPerm) {
        TextButton(onClick = { btPermission?.let(launcher::launch) }) { Text("Bluetooth iznini ver") }
        return
    }
    val devices = remember(hasPerm) {
        runCatching {
            context.getSystemService(android.bluetooth.BluetoothManager::class.java).adapter?.bondedDevices
                ?.map { (it.name ?: it.address) to it.address }?.sortedBy { it.first }
        }.getOrNull().orEmpty()
    }
    Text(if (s.btDevices.isEmpty()) "Seçim yok: tüm Bluetooth ses cihazlarında çalar" else "Sadece seçili cihazlarda çalar",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    devices.forEach { (name, addr) ->
        Row(Modifier.fillMaxWidth().clickable {
            vm.setBtDevices(if (addr in s.btDevices) s.btDevices - addr else s.btDevices + addr)
        }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Checkbox(checked = addr in s.btDevices, onCheckedChange = null)
            Text(name, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** Ticketmaster anahtarı: takip edilen sanatçıların Almanya/Türkiye konserlerini bildir. */
@Composable
private fun ConcertSection(s: AppSettings, vm: SettingsViewModel) {
    var open by rememberSaveable { mutableStateOf(false) }
    var key by rememberSaveable(s.ticketmasterKey) { mutableStateOf(s.ticketmasterKey) }
    val result by vm.concertResult.collectAsStateWithLifecycle()
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    LinkRow("Konser bildirimi",
        if (s.ticketmasterKey.isNotBlank()) "Açık: Almanya ve Türkiye konserleri bildirilir" else "Kapalı (ücretsiz anahtar gerekir)") { open = !open }
    if (!open) return
    Text("1) developer.ticketmaster.com'da ücretsiz hesap aç.\n2) \"My Apps\" bölümündeki Consumer Key'i kopyala, buraya yapıştır.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    TextButton(onClick = { uri.openUri("https://developer-acct.ticketmaster.com/user/register") }) { Text("Kayıt sayfasını aç") }
    androidx.compose.material3.OutlinedTextField(key, { key = it }, label = { Text("Consumer Key") }, singleLine = true,
        modifier = Modifier.fillMaxWidth())
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { vm.saveConcertKey(key) }, enabled = key.isNotBlank()) { Text("Kaydet ve test et") }
        if (s.ticketmasterKey.isNotBlank()) TextButton(onClick = { key = ""; vm.saveConcertKey("") }) { Text("Kapat") }
    }
    result?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
}

/** Çökme olunca hata kaydını Telegram botuna gönder. */
@Composable
private fun TelegramSection(s: AppSettings, vm: SettingsViewModel) {
    var open by rememberSaveable { mutableStateOf(false) }
    var token by rememberSaveable(s.telegramToken) { mutableStateOf(s.telegramToken) }
    var chat by rememberSaveable(s.telegramChatId) { mutableStateOf(s.telegramChatId) }
    val result by vm.telegramResult.collectAsStateWithLifecycle()
    LinkRow("Telegram hata bildirimi",
        if (s.telegramToken.isNotBlank()) "Açık: çökmeler Telegram'a gelir" else "Kapalı") { open = !open }
    if (!open) return
    Text("1) Telegram'da @BotFather'a /newbot yaz, verdiği token'ı yapıştır.\n2) Botuna bir mesaj at, sonra @userinfobot'tan kendi ID'ni al.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    androidx.compose.material3.OutlinedTextField(token, { token = it }, label = { Text("Bot token") }, singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
    androidx.compose.material3.OutlinedTextField(chat, { chat = it }, label = { Text("Chat ID") }, singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { vm.saveTelegram(token, chat) }, enabled = token.isNotBlank() && chat.isNotBlank()) { Text("Kaydet ve test et") }
        if (s.telegramToken.isNotBlank()) TextButton(onClick = { token = ""; chat = ""; vm.saveTelegram("", "") }) { Text("Kapat") }
    }
    result?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
}

/** "Çalıyor ekranında hız": açarken konum izni ister. */
@Composable
private fun SpeedToggleRow(on: Boolean, onChange: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val fine = android.Manifest.permission.ACCESS_FINE_LOCATION
    val coarse = android.Manifest.permission.ACCESS_COARSE_LOCATION
    val bg = android.Manifest.permission.ACCESS_BACKGROUND_LOCATION
    val needsBg = android.os.Build.VERSION.SDK_INT >= 29
    fun has(p: String) = androidx.core.content.ContextCompat.checkSelfPermission(ctx, p) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED
    var tick by remember { mutableStateOf(0) }
    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val fgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        tick++
        if (res.values.any { it }) {
            onChange(true)
            if (needsBg && !has(bg)) runCatching { bgLauncher.launch(bg) }
        }
    }
    SwitchRow(Toggle.AUTO_SPEED.title, Toggle.AUTO_SPEED.subtitle, on) { want ->
        when {
            !want -> onChange(false)
            has(fine) || has(coarse) -> {
                onChange(true)
                if (needsBg && !has(bg)) runCatching { bgLauncher.launch(bg) }
            }
            else -> fgLauncher.launch(arrayOf(fine, coarse))
        }
    }
    if (on) {
        // tick: izin penceresinden dönünce yeniden kontrol için
        val ok = tick >= 0 && (has(fine) || has(coarse)) && (!needsBg || has(bg))
        Text(
            if (ok) "✓ Konum izni tamam" else "Telefon kilitliyken de çalışması için konum iznini \"Her zaman izin ver\" yap (Ayarlar → Uygulamalar → Novay Sound → İzinler → Konum)",
            style = MaterialTheme.typography.bodySmall,
            color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(bottom = 6.dp)
        )
    }
}
