package com.novay.sound.ui.tv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novay.sound.BuildConfig
import com.novay.sound.data.settings.AudioQuality
import com.novay.sound.data.settings.Toggle
import com.novay.sound.ui.MainViewModel
import com.novay.sound.ui.UpdateUi
import com.novay.sound.ui.settings.SettingsViewModel

private val Pink = Color(0xFFFF3D77)

/** TV'de kumandayla kullanılan ayarlar. */
@Composable
fun TvSettings(vm: MainViewModel, svm: SettingsViewModel = hiltViewModel()) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val update by vm.update.collectAsStateWithLifecycle()
    val sleep by vm.sleepTimer.state.collectAsStateWithLifecycle()

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 40.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item { Text("Ayarlar", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold) }

        // ---- Güncelleme ----
        item { Header("Güncelleme") }
        item {
            val (title, sub, action) = when (val u = update) {
                // Triple<String, String, () -> Unit>
                is UpdateUi.Available -> Triple("Güncellemeyi indir", "Yeni sürüm: ${u.info.version}", { vm.downloadUpdate(); Unit })
                is UpdateUi.Downloading -> Triple("İndiriliyor… %${(u.progress * 100).toInt()}", "Lütfen bekle", { Unit })
                is UpdateUi.Ready -> Triple("Güncellemeyi kur", "${u.info.version} indirildi", { vm.installUpdate(); Unit })
                UpdateUi.None -> Triple("Güncellemeleri denetle", "Yüklü sürüm: ${BuildConfig.VERSION_NAME}", { vm.checkUpdate(manual = true); Unit })
            }
            ActionRow(title, sub, highlight = update !is UpdateUi.None, onClick = action)
        }
        item {
            SwitchRow("Açılışta güncelleme denetle", "Uygulama açılınca yeni sürüm var mı bak", s.autoUpdateCheck) { svm.setAutoUpdate(it) }
        }

        // ---- Uyku zamanlayıcısı ----
        item { Header("Uyku zamanlayıcısı") }
        item {
            val remaining = sleep.endAt?.let { ((it - System.currentTimeMillis()) / 60_000).coerceAtLeast(0) }
            Text(
                when {
                    sleep.endOfSong -> "Şarkı bitince duracak"
                    remaining != null -> "Yaklaşık $remaining dakika sonra duracak"
                    else -> "Kapalı"
                },
                color = Color.White.copy(alpha = 0.7f), fontSize = 15.sp, modifier = Modifier.padding(bottom = 6.dp)
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(listOf(15, 30, 45, 60, 90)) { m -> Chip("$m dk", false) { vm.sleepTimer.start(m) } }
                item { Chip("Şarkı bitince", sleep.endOfSong) { vm.sleepTimer.endOfSong() } }
                item { Chip("Kapat", !sleep.active) { vm.sleepTimer.cancel() } }
            }
        }

        // ---- Ses ----
        item { Header("Ses") }
        item {
            Text("Ses kalitesi", color = Color.White, fontSize = 18.sp, modifier = Modifier.padding(bottom = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AudioQuality.entries.forEach { q -> Chip(q.label, s.audioQuality == q) { svm.setQuality(q) } }
            }
        }
        item { SwitchRow("Müzik olmayan kısımları atla", "Klipteki konuşma, giriş ve reklam bölümleri (SponsorBlock)", s.sponsorBlock) { svm.setSponsorBlock(it) } }
        toggle(Toggle.SKIP_SILENCE, s.on(Toggle.SKIP_SILENCE), vm)
        item {
            Text("Geçiş efekti (crossfade)", color = Color.White, fontSize = 18.sp, modifier = Modifier.padding(top = 6.dp, bottom = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(0, 3, 6, 10).forEach { sec -> Chip(if (sec == 0) "Kapalı" else "$sec sn", s.crossfadeSec == sec) { svm.setCrossfade(sec) } }
            }
        }

        // ---- Çalma ----
        item { Header("Çalma") }
        listOf(Toggle.AUTO_RADIO, Toggle.CLEAN_TITLES, Toggle.DEDUPE).forEach { toggle(it, s.on(it), vm) }

        // ---- Ana sayfa ----
        item { Header("Ana sayfa") }
        listOf(Toggle.SHOW_QUICK, Toggle.SHOW_TRENDING, Toggle.SHOW_MOODS).forEach { toggle(it, s.on(it), vm) }

        // ---- Gizlilik ----
        item { Header("Gizlilik") }
        listOf(Toggle.RECORD_STATS, Toggle.SEARCH_HISTORY).forEach { toggle(it, s.on(it), vm) }
        item { ActionRow("Önbelleği temizle", "Geçici şarkı dosyalarını sil, yer aç", onClick = { svm.clearCache(); vm.msg("Önbellek temizlendi") }) }

        item {
            Spacer(Modifier.height(16.dp))
            Text("Novay Sound ${BuildConfig.VERSION_NAME} · TV modu", color = Color.White.copy(alpha = 0.4f), fontSize = 14.sp)
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.toggle(t: Toggle, on: Boolean, vm: MainViewModel) {
    item(key = t.key) { SwitchRow(t.title, t.subtitle, on) { vm.setToggle(t, it) } }
}

@Composable
private fun Header(text: String) {
    Text(text, color = Pink, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
}

@Composable
private fun FocusRow(onClick: () -> Unit, content: @Composable (Boolean) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.02f else 1f, label = "rowFocus")
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier.widthIn(max = 820.dp).fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(if (focused) Modifier.border(2.dp, Color.White, shape) else Modifier)
            .clip(shape)
            .background(if (focused) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp)
    ) { content(focused) }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    FocusRow(onClick = { onChange(!checked) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 18.sp)
                Text(subtitle, color = Color.White.copy(alpha = 0.55f), fontSize = 14.sp)
            }
            Spacer(Modifier.width(16.dp))
            // Basit anahtar görünümü
            Box(
                Modifier.size(width = 52.dp, height = 30.dp).clip(RoundedCornerShape(50))
                    .background(if (checked) Pink else Color.White.copy(alpha = 0.25f)),
                contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
            ) {
                Box(Modifier.padding(4.dp).size(22.dp).clip(CircleShape).background(Color.White))
            }
        }
    }
}

@Composable
private fun ActionRow(title: String, subtitle: String, highlight: Boolean = false, onClick: () -> Unit) {
    FocusRow(onClick = onClick) {
        Column {
            Text(title, color = if (highlight) Pink else Color.White, fontSize = 18.sp, fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal)
            Text(subtitle, color = Color.White.copy(alpha = 0.55f), fontSize = 14.sp)
        }
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    Text(
        label,
        color = if (focused) Color.Black else Color.White,
        fontSize = 16.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        modifier = Modifier
            .clip(shape)
            .background(when { focused -> Color.White; selected -> Pink; else -> Color.White.copy(alpha = 0.12f) })
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp)
    )
}
