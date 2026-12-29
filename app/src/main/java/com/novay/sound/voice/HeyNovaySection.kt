package com.novay.sound.voice

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import okhttp3.OkHttpClient

/** Mikrofona ses geliyor mu, ne duyuluyor? Sorun olursa nerede olduğu buradan görülür. */
@Composable
private fun TryArea() {
    androidx.compose.runtime.DisposableEffect(Unit) {
        WakeService.monitoring = true
        onDispose { WakeService.monitoring = false }
    }
    val level by WakeService.level.collectAsStateWithLifecycle()
    val heard by WakeService.heard.collectAsStateWithLifecycle()
    val command by WakeService.lastCommand.collectAsStateWithLifecycle()
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text("Dene: konuş, duyduğum burada yazar", style = MaterialTheme.typography.bodyMedium)
        // Kulak gibi logaritmik: kısık konuşma da çubukta görünür
        LinearProgressIndicator(
            progress = { (kotlin.math.ln(1f + level) / kotlin.math.ln(8_000f)).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
        )
        Text(
            "Mikrofon: " + (if (level == 0) "ses gelmiyor" else level.toString()) + "\nDuyduğum: " + heard.ifEmpty { "…" } + "\nSon komut: " + command.ifEmpty { "…" },
            style = MaterialTheme.typography.bodySmall
        )
    }
}

/** Ayarlar: "Hey Novay" aç/kapat, mikrofon izni ve ses modelini indirme. */
@Composable
fun HeyNovaySection(on: Boolean, onBattery: Boolean, client: OkHttpClient, onBatteryChange: (Boolean) -> Unit, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    val progress by VoiceModel.progress.collectAsStateWithLifecycle()
    val state by WakeService.state.collectAsStateWithLifecycle()
    var check by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val allowed = remember(check, on) { WakeService.hasPermission(context) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        check++
        if (ok) onChange(true)
        // Kalıcı reddedildiyse Android bir daha sormaz: izin sayfasını aç
        else if ((context as? Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == false) {
            runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) }
        }
    }
    LifecycleResumeEffect(Unit) { check++; onPauseOrDispose { } }

    LaunchedEffect(on, onBattery, allowed, attempt) {
        if (!on || !allowed) return@LaunchedEffect
        error = null
        runCatching { VoiceModel.install(context.applicationContext, client) }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; error = it.message ?: "İndirilemedi" }
            .onSuccess { WakeService.startIfAllowed(context, true, onBattery) }
    }

    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.layout.Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text("Hey Müzik / Hey Novay (deneysel)", style = MaterialTheme.typography.bodyLarge)
            Text("Dokunmadan konuş: \"Hey Müzik, Tarkan'dan Kuzu Kuzu çal\"", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = on, onCheckedChange = { want ->
            if (!want) onChange(false) else if (WakeService.hasPermission(context)) onChange(true) else launcher.launch(Manifest.permission.RECORD_AUDIO)
        })
    }
    if (on) {
        val note = when {
            !allowed -> "Mikrofon izni gerekli"
            error != null -> error!!
            progress != null -> "Ses modeli iniyor: %${(progress!! * 100).toInt()} (bir kez, 35 MB)"
            state == WakeService.State.STARTING -> "Hazırlanıyor…"
            state != WakeService.State.OFF -> "✓ Şu an dinliyor"
            onBattery -> "Hazır"
            else -> "Hazır. Telefonu şarja takınca ya da Araç modunu açınca dinler"
        }
        Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        progress?.let { p -> LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) }
        if (!allowed) TextButton(onClick = { launcher.launch(Manifest.permission.RECORD_AUDIO) }) { Text("İzin ver") }
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.layout.Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Şarjda değilken de dinle", style = MaterialTheme.typography.bodyLarge)
                Text("Pil daha hızlı biter", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = onBattery, onCheckedChange = onBatteryChange)
        }
        if (state != WakeService.State.OFF && state != WakeService.State.STARTING) TryArea()
        if (error != null) TextButton(onClick = { attempt++ }) { Text("Tekrar dene") }
    }
    Text(
        "\"Hey Müzik\" daha iyi anlaşılıyor. Komutlar: … çal, … aç, sonraki şarkı, önceki şarkı, dur, devam et, sesi aç, sesi kıs, bunu beğendim.\n" +
            (if (onBattery) "Uygulamayı bir kez açman yeter, sonra ekran kapansa da dinler. Durdurmak için bildirimdeki Durdur'a bas. "
            else "Yalnız telefon şarjdayken ya da Araç modu ekranı açıkken dinler. Şarjdayken uygulamayı bir kez açman yeter, sonra ekran kapansa da dinler. ") +
            "Ses telefonda işlenir, kaydedilmez ve gönderilmez.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp)
    )
}
