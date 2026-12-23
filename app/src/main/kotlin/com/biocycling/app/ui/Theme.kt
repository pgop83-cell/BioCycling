@file:OptIn(ExperimentalTextApi::class)

package com.biocycling.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biocycling.app.R
import com.biocycling.core.Status

/** Colores de la app y de los dibujos. */
object Ink {
    val navy = Color(0xFF17263F)
    val slate = Color(0xFF53627A)
    val sky = Color(0xFFDDF0FB)
    val skyDeep = Color(0xFFB9DFF5)
    val paper = Color(0xFFF6FAFD)
    val white = Color.White
    val blue = Color(0xFF1463C9)
    val yellow = Color(0xFFFFC933)
    val orange = Color(0xFFF2603C)
    val grass = Color(0xFF9BD07A)
    val skin = Color(0xFFF3BE94)
    val skinShade = Color(0xFFDDA27A)
    val hair = Color(0xFF6B3F25)
    val ok = Color(0xFF1E8E4A)
    val okSoft = Color(0xFFD9F3E1)
    val watch = Color(0xFFB26A00)
    val watchFill = Color(0xFFF6A821)
    val watchSoft = Color(0xFFFFEFCB)
    val bad = Color(0xFFC92A2A)
    val badSoft = Color(0xFFFFE0DC)
    val line = Color(0xFFD3DFEA)
}

val Status.color: Color
    get() = when (this) {
        Status.OK -> Ink.ok
        Status.WATCH -> Ink.watch
        Status.ADJUST -> Ink.bad
        Status.UNKNOWN -> Ink.blue
    }

val Status.soft: Color
    get() = when (this) {
        Status.OK -> Ink.okSoft
        Status.WATCH -> Ink.watchSoft
        Status.ADJUST -> Ink.badSoft
        Status.UNKNOWN -> Ink.sky
    }

val Status.word: String
    get() = when (this) {
        Status.OK -> "Bien"
        Status.WATCH -> "Vigilar"
        Status.ADJUST -> "Ajustar"
        Status.UNKNOWN -> "Por medir"
    }

private fun fredoka(w: Int) = Font(R.font.fredoka, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
private fun nunito(w: Int) = Font(R.font.nunito, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

val Display = FontFamily(fredoka(500), fredoka(600))
val Body = FontFamily(nunito(500), nunito(700), nunito(800))

private val type = Typography(
    displaySmall = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 40.sp, lineHeight = 44.sp),
    headlineMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.SemiBold, fontSize = 27.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 21.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Display, fontWeight = FontWeight.Medium, fontSize = 18.sp, lineHeight = 23.sp),
    titleSmall = TextStyle(fontFamily = Body, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 17.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = Body, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = Body, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 17.sp),
    labelSmall = TextStyle(fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 16.sp),
)

private val colors = lightColorScheme(
    primary = Ink.blue, onPrimary = Ink.white, primaryContainer = Ink.sky, onPrimaryContainer = Ink.navy,
    secondary = Ink.orange, onSecondary = Ink.white, secondaryContainer = Ink.sky, onSecondaryContainer = Ink.navy,
    background = Ink.paper, onBackground = Ink.navy, surface = Ink.paper, onSurface = Ink.navy,
    surfaceVariant = Ink.sky, onSurfaceVariant = Ink.slate, surfaceContainer = Ink.white, surfaceContainerLow = Ink.white,
    surfaceContainerHigh = Ink.white, surfaceContainerHighest = Ink.white, outline = Ink.slate, outlineVariant = Ink.line, error = Ink.bad,
)

@Composable
fun BioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = colors, typography = type,
        shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp)),
        content = content,
    )
}
