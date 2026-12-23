package com.novay.sound.ui.theme

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.palette.graphics.Palette
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---- Marka renkleri (logo gradyanı) ----
val BrandOrange = Color(0xFFFFB000)
val BrandPink = Color(0xFFFF3D77)
val BrandViolet = Color(0xFF8E2DE2)
val BrandGradient = Brush.linearGradient(listOf(BrandOrange, BrandPink, BrandViolet))

/** Ayarlardan seçilebilen vurgu renkleri (koyu tema, açık tema). */
data class AccentChoice(val label: String, val dark: Color, val light: Color)
val ACCENTS = listOf(
    AccentChoice("Pembe", Color(0xFFFF6A8A), Color(0xFFD81B60)),
    AccentChoice("Turuncu", Color(0xFFFFB04A), Color(0xFFB85300)),
    AccentChoice("Mor", Color(0xFFC59BFF), Color(0xFF7A2BC4)),
    AccentChoice("Mavi", Color(0xFF7DB8FF), Color(0xFF1660B8)),
    AccentChoice("Yeşil", Color(0xFF6FDC9E), Color(0xFF12743F))
)

fun defaultAccent(dark: Boolean, choice: Int = 0): Color =
    (ACCENTS.getOrNull(choice) ?: ACCENTS[0]).let { if (dark) it.dark else it.light }

/** Vurgu rengini temaya göre okunur hale getir. */
fun adaptAccent(c: Color, dark: Boolean): Color = when {
    dark && c.luminance() < 0.18f -> lerp(c, Color.White, 0.35f)
    !dark && c.luminance() > 0.40f -> lerp(c, Color.Black, 0.40f)
    else -> c
}

private fun darkScheme(accent: Color, pureBlack: Boolean): ColorScheme {
    val bg = if (pureBlack) Color.Black else Color(0xFF130E18)
    val tint = { a: Float -> accent.copy(alpha = a).compositeOver(bg) }
    val onAccent = if (accent.luminance() > 0.5f) Color.Black else Color.White
    return darkColorScheme(
        primary = accent, onPrimary = onAccent,
        primaryContainer = tint(0.30f), onPrimaryContainer = Color.White,
        secondary = accent, onSecondary = onAccent,
        secondaryContainer = tint(0.22f), onSecondaryContainer = Color.White,
        tertiary = BrandViolet,
        background = bg, onBackground = Color.White,
        surface = bg, onSurface = Color.White,
        surfaceVariant = Color(0xFF241C2B), onSurfaceVariant = Color(0xFFBFB6C6),
        surfaceContainerLowest = bg,
        surfaceContainerLow = if (pureBlack) Color(0xFF0C090F) else Color(0xFF19131F),
        surfaceContainer = if (pureBlack) Color(0xFF130F17) else Color(0xFF1E1725),
        surfaceContainerHigh = if (pureBlack) Color(0xFF1B1521) else Color(0xFF261E2E),
        surfaceContainerHighest = if (pureBlack) Color(0xFF282030) else Color(0xFF32283B),
        outline = Color(0xFF5A4E64), outlineVariant = Color(0xFF2E2536)
    )
}

private fun lightScheme(accent: Color): ColorScheme {
    val bg = Color(0xFFFBF7FA)
    val tint = { a: Float -> accent.copy(alpha = a).compositeOver(Color.White) }
    return lightColorScheme(
        primary = accent, onPrimary = Color.White,
        primaryContainer = tint(0.18f), onPrimaryContainer = Color(0xFF101114),
        secondary = accent, onSecondary = Color.White,
        secondaryContainer = tint(0.16f), onSecondaryContainer = Color(0xFF101114),
        tertiary = BrandViolet,
        background = bg, onBackground = Color(0xFF111318),
        surface = bg, onSurface = Color(0xFF111318),
        surfaceVariant = Color(0xFFEDE5EC), onSurfaceVariant = Color(0xFF665C69),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF6F0F5),
        surfaceContainer = Color(0xFFF1EAF0),
        surfaceContainerHigh = Color.White,
        surfaceContainerHighest = Color(0xFFE8DFE7),
        outline = Color(0xFFB9ADBA), outlineVariant = Color(0xFFE6DCE5)
    )
}

private val Poppins = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(com.novay.sound.R.font.poppins_bold, FontWeight.Bold)
)

/** Uygulamanın yazı tipi (OFL lisanslı). Logo yazısı Poppins olarak kalır. */
val DmSans = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(com.novay.sound.R.font.dm_sans_regular, FontWeight.Normal),
    androidx.compose.ui.text.font.Font(com.novay.sound.R.font.dm_sans_medium, FontWeight.Medium),
    androidx.compose.ui.text.font.Font(com.novay.sound.R.font.dm_sans_semibold, FontWeight.SemiBold),
    androidx.compose.ui.text.font.Font(com.novay.sound.R.font.dm_sans_bold, FontWeight.Bold)
)

private val NovayTypography = Typography().run {
    fun androidx.compose.ui.text.TextStyle.dm(weight: FontWeight, spacing: Float = 0f) =
        copy(fontFamily = DmSans, fontWeight = weight, letterSpacing = spacing.sp)
    copy(
        displayLarge = displayLarge.dm(FontWeight.Bold, -1f), displayMedium = displayMedium.dm(FontWeight.Bold, -0.8f),
        displaySmall = displaySmall.dm(FontWeight.Bold, -0.6f),
        headlineLarge = headlineLarge.dm(FontWeight.Bold, -0.6f), headlineMedium = headlineMedium.dm(FontWeight.Bold, -0.6f),
        headlineSmall = headlineSmall.dm(FontWeight.Bold, -0.4f),
        titleLarge = titleLarge.dm(FontWeight.Bold, -0.3f), titleMedium = titleMedium.dm(FontWeight.SemiBold),
        titleSmall = titleSmall.dm(FontWeight.SemiBold),
        bodyLarge = bodyLarge.dm(FontWeight.Normal), bodyMedium = bodyMedium.dm(FontWeight.Normal), bodySmall = bodySmall.dm(FontWeight.Normal),
        labelLarge = labelLarge.dm(FontWeight.SemiBold), labelMedium = labelMedium.dm(FontWeight.Medium), labelSmall = labelSmall.dm(FontWeight.Medium)
    )
}

@Composable
fun NovayTheme(
    darkTheme: Boolean,
    pureBlack: Boolean = true,
    accent: Color = defaultAccent(darkTheme),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) darkScheme(accent, pureBlack) else lightScheme(accent),
        typography = NovayTypography,
        content = content
    )
}

/** Logo yazısı: "Novay" ana metin renginde, "Sound" marka pembesinde (Poppins Bold, boşluksuz). */
@Composable
fun BrandTitle(modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier, fontSize: androidx.compose.ui.unit.TextUnit = 24.sp) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val main = if (dark) Color.White else Color(0xFF111318)
    val accent = if (dark) Color(0xFFFF6A8A) else Color(0xFFD81B60)
    androidx.compose.material3.Text(
        text = androidx.compose.ui.text.buildAnnotatedString {
            pushStyle(androidx.compose.ui.text.SpanStyle(color = main)); append("Novay"); pop()
            pushStyle(androidx.compose.ui.text.SpanStyle(color = accent)); append("Sound"); pop()
        },
        fontFamily = Poppins,
        fontWeight = FontWeight.Bold,
        fontSize = fontSize,
        maxLines = 1,
        softWrap = false,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/** Kapak görselinden vurgu rengi (temaya uyarlanmış, yumuşak geçişli). */
@Composable
fun rememberArtworkAccent(url: String?, enabled: Boolean, dark: Boolean, choice: Int = 0): State<Color> {
    val context = LocalContext.current
    var raw by remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(url, enabled) {
        raw = if (enabled && url != null) extractColor(context, url) else null
    }
    val target = raw?.let { adaptAccent(it, dark) } ?: defaultAccent(dark, choice)
    return animateColorAsState(target, tween(700), label = "accent")
}

private suspend fun extractColor(context: Context, url: String): Color? =
    withContext(Dispatchers.Default) {
        runCatching {
            val request = ImageRequest.Builder(context).data(url).size(128).allowHardware(false).build()
            val bitmap = (context.imageLoader.execute(request) as? SuccessResult)
                ?.image?.toBitmap() ?: return@runCatching null
            val p = Palette.from(bitmap).generate()
            (p.vibrantSwatch ?: p.lightVibrantSwatch ?: p.dominantSwatch ?: p.mutedSwatch)?.rgb?.let { Color(it) }
        }.getOrNull()
    }
