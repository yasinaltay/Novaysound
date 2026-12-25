package com.novay.sound.ui.theme

import android.content.Context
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
import androidx.compose.runtime.rememberUpdatedState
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
    val bg = if (pureBlack) Color.Black else Color(0xFF121212)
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
        surfaceVariant = Color(0xFF2A2A2A), onSurfaceVariant = Color(0xFFAEAEAE),
        surfaceContainerLowest = bg,
        surfaceContainerLow = if (pureBlack) Color(0xFF101010) else Color(0xFF191919),
        surfaceContainer = if (pureBlack) Color(0xFF1D1D1D) else Color(0xFF212121),
        surfaceContainerHigh = if (pureBlack) Color(0xFF242424) else Color(0xFF2A2A2A),
        surfaceContainerHighest = if (pureBlack) Color(0xFF323232) else Color(0xFF383838),
        outline = Color(0xFF555555), outlineVariant = Color(0xFF333333)
    )
}

private fun lightScheme(accent: Color): ColorScheme {
    val bg = Color(0xFFFFFFFF)
    val tint = { a: Float -> accent.copy(alpha = a).compositeOver(Color.White) }
    return lightColorScheme(
        primary = accent, onPrimary = Color.White,
        primaryContainer = tint(0.18f), onPrimaryContainer = Color(0xFF101114),
        secondary = accent, onSecondary = Color.White,
        secondaryContainer = tint(0.16f), onSecondaryContainer = Color(0xFF101114),
        tertiary = BrandViolet,
        background = bg, onBackground = Color(0xFF111318),
        surface = bg, onSurface = Color(0xFF111318),
        surfaceVariant = Color(0xFFEDEDED), onSurfaceVariant = Color(0xFF606060),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF7F7F7),
        surfaceContainer = Color(0xFFF2F2F2),
        surfaceContainerHigh = Color(0xFFF0F0F0),
        surfaceContainerHighest = Color(0xFFE5E5E5),
        outline = Color(0xFFB5B5B5), outlineVariant = Color(0xFFE2E2E2)
    )
}

private val Poppins = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(com.novay.sound.R.font.poppins_bold, FontWeight.Bold)
)

/** Uygulamanın yazı tipi (OFL lisanslı). Logo yazısı Poppins olarak kalır. */
val Roboto = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(com.novay.sound.R.font.roboto_regular, FontWeight.Normal),
    androidx.compose.ui.text.font.Font(com.novay.sound.R.font.roboto_medium, FontWeight.Medium),
    androidx.compose.ui.text.font.Font(com.novay.sound.R.font.roboto_semibold, FontWeight.SemiBold),
    androidx.compose.ui.text.font.Font(com.novay.sound.R.font.roboto_bold, FontWeight.Bold)
)

private val NovayTypography = Typography().run {
    fun androidx.compose.ui.text.TextStyle.rb(weight: FontWeight, spacing: Float = 0f) =
        copy(fontFamily = Roboto, fontWeight = weight, letterSpacing = spacing.sp)
    copy(
        displayLarge = displayLarge.rb(FontWeight.Bold, -1f), displayMedium = displayMedium.rb(FontWeight.Bold, -0.8f),
        displaySmall = displaySmall.rb(FontWeight.Bold, -0.6f),
        headlineLarge = headlineLarge.rb(FontWeight.Bold, -0.6f), headlineMedium = headlineMedium.rb(FontWeight.Bold, -0.6f),
        headlineSmall = headlineSmall.rb(FontWeight.Bold, -0.4f),
        titleLarge = titleLarge.rb(FontWeight.Bold, -0.3f), titleMedium = titleMedium.rb(FontWeight.SemiBold),
        titleSmall = titleSmall.rb(FontWeight.SemiBold),
        bodyLarge = bodyLarge.rb(FontWeight.Normal), bodyMedium = bodyMedium.rb(FontWeight.Normal), bodySmall = bodySmall.rb(FontWeight.Normal),
        labelLarge = labelLarge.rb(FontWeight.SemiBold), labelMedium = labelMedium.rb(FontWeight.Medium), labelSmall = labelSmall.rb(FontWeight.Medium)
    )
}

@Composable
fun NovayTheme(
    darkTheme: Boolean,
    pureBlack: Boolean = true,
    accent: Color = defaultAccent(darkTheme),
    content: @Composable () -> Unit
) {
    // Renk şeması değişince bütün ekran yenilenir: yalnız gerçekten değiştiğinde yeniden kur
    val scheme = remember(darkTheme, pureBlack, accent) { if (darkTheme) darkScheme(accent, pureBlack) else lightScheme(accent) }
    MaterialTheme(
        colorScheme = scheme,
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

/** Kapak görselinden vurgu rengi (temaya uyarlanmış). */
@Composable
fun rememberArtworkAccent(url: String?, enabled: Boolean, dark: Boolean, choice: Int = 0): State<Color> {
    val context = LocalContext.current
    var raw by remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(url, enabled) {
        raw = if (enabled && url != null) extractColor(context, url) else null
    }
    val target = raw?.let { adaptAccent(it, dark) } ?: defaultAccent(dark, choice)
    // Geçiş animasyonu yok: her karede bütün uygulamayı yeniden boyatıyordu
    return rememberUpdatedState(target)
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
