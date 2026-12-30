package com.novay.sound.voice

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.sin

/** Komut beklenirken sesle hareket eden dalga, sonra kısaca ne anlaşıldığı. Dokunmayı engellemez. */
@Composable
fun WakeLight(enabled: Boolean, modifier: Modifier = Modifier) {
    val state by WakeService.state.collectAsStateWithLifecycle()
    val demo by WakeService.demo.collectAsStateWithLifecycle()
    val note by WakeService.note.collectAsStateWithLifecycle()
    val text = if (state == WakeService.State.AWAKE) WakeService.LISTENING_TEXT else demo ?: note
    // Kaybolurken yazı boşalmasın
    var shown by remember { mutableStateOf("") }
    if (text != null && text != shown) shown = text
    AnimatedVisibility(enabled && text != null, modifier, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut() + scaleOut(targetScale = 0.9f)) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary, shadowElevation = 8.dp) {
            Column(Modifier.padding(horizontal = 28.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (shown == WakeService.LISTENING_TEXT) Wave(demo != null, MaterialTheme.colorScheme.onPrimary)
                Text(shown, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Wave(demo: Boolean, color: Color) {
    val level by WakeService.level.collectAsStateWithLifecycle()
    // Kulak gibi logaritmik: kısık konuşma da görünür
    val target = if (demo) 0.6f else (ln(1f + level) / ln(8_000f)).coerceIn(0f, 1f)
    val height = animateFloatAsState(target, tween(120), label = "ses")
    val phase = rememberInfiniteTransition(label = "dalga").animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "dalga")
    // Değerler yalnız çizimde okunur: her karede yeniden kurulmaz
    Canvas(Modifier.padding(bottom = 6.dp).width(132.dp).height(32.dp)) {
        val bars = 11
        val step = size.width / bars
        for (i in 0 until bars) {
            val middle = 1f - kotlin.math.abs(i - bars / 2) / (bars / 2 + 1f)
            val h = size.height * (0.14f + 0.86f * height.value * middle * (0.55f + 0.45f * sin(phase.value + i * 0.9f)))
            val x = step * (i + 0.5f)
            drawLine(color, Offset(x, (size.height - h) / 2), Offset(x, (size.height + h) / 2), strokeWidth = step * 0.42f, cap = StrokeCap.Round)
        }
    }
}
