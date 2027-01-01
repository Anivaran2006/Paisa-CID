package com.paisacid.app.core.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.random.Random

val Ink = Color(0xFF070B17)
val Frost = Color(0xFFF1F4FF)
val Periwinkle = Color(0xFF9CB2FF)
val Midnight = Color(0xFF10172A)
val Cobalt = Color(0xFF334CC5)
val Cover = Color(0xFF06080E)
val Steel = Color(0xFF8499C6)
val Mint = Color(0xFF68E4C0)
val Coral = Color(0xFFFF829E)

private val day = lightColorScheme(
    primary = Cobalt, onPrimary = Color.White, primaryContainer = Color(0xFFDCE4FF), onPrimaryContainer = Midnight,
    secondary = Color(0xFFB12452), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDDE6), onSecondaryContainer = Color(0xFF690B2C),
    tertiary = Periwinkle, onTertiary = Ink, background = Color(0xFFF0F3FC), onBackground = Ink,
    surface = Color(0xFFFCFCFF), onSurface = Ink,
    surfaceVariant = Color(0xFFE4EAF9), onSurfaceVariant = Color(0xFF45526B),
    outline = Color(0xFF6C7894), outlineVariant = Color(0xFFC4CEE1),
    surfaceContainer = Color(0xFFE8EDFB), surfaceContainerLow = Frost,
    surfaceContainerHigh = Color(0xFFE3E9F7), surfaceContainerHighest = Color(0xFFD8E0F3),
    inverseSurface = Midnight, inverseOnSurface = Frost, inversePrimary = Periwinkle
)
private val night = darkColorScheme(
    primary = Periwinkle, onPrimary = Ink, primaryContainer = Color(0xFF1F305F), onPrimaryContainer = Frost,
    secondary = Coral, onSecondary = Ink,
    secondaryContainer = Color(0xFF462037), onSecondaryContainer = Color(0xFFFFDFEC),
    tertiary = Mint, onTertiary = Ink, background = Cover, onBackground = Frost,
    surface = Color(0xFF101520), onSurface = Frost,
    surfaceVariant = Color(0xFF1B2233), onSurfaceVariant = Color(0xFFAFBAD4),
    outline = Color(0xFF7989AF), outlineVariant = Color(0xFF2B354E),
    surfaceContainer = Color(0xFF111725), surfaceContainerLow = Color(0xFF0C101B),
    surfaceContainerHigh = Color(0xFF171F32), surfaceContainerHighest = Color(0xFF232B40),
    surfaceTint = Periwinkle, inverseSurface = Frost, inverseOnSurface = Ink, inversePrimary = Cobalt
)

private fun style(size: Int, line: Int, family: FontFamily, weight: FontWeight = FontWeight.Bold) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontFamily = family, fontWeight = weight,
        letterSpacing = if (size >= 22) (-.025f * size).sp else 0.sp)
private val type = Typography(
    displayLarge = style(50, 56, FontFamily.SansSerif, FontWeight.ExtraBold),
    displayMedium = style(42, 49, FontFamily.SansSerif, FontWeight.ExtraBold),
    displaySmall = style(35, 42, FontFamily.SansSerif, FontWeight.ExtraBold),
    headlineLarge = style(30, 37, FontFamily.SansSerif, FontWeight.ExtraBold),
    headlineMedium = style(26, 32, FontFamily.SansSerif, FontWeight.ExtraBold),
    headlineSmall = style(22, 28, FontFamily.SansSerif, FontWeight.ExtraBold),
    titleLarge = style(20, 26, FontFamily.SansSerif),
    titleMedium = style(16, 22, FontFamily.SansSerif),
    titleSmall = style(14, 20, FontFamily.SansSerif),
    labelLarge = style(14, 18, FontFamily.Monospace),
    labelMedium = style(12, 16, FontFamily.Monospace),
    labelSmall = style(11, 15, FontFamily.Monospace)
)

val LocalMotion = staticCompositionLocalOf { true }

@Composable
fun CasebookTheme(dark: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) night else day,
        typography = type,
        shapes = Shapes(extraSmall = RoundedCornerShape(3.dp), small = RoundedCornerShape(5.dp),
            medium = RoundedCornerShape(8.dp), large = RoundedCornerShape(12.dp),
            extraLarge = RoundedCornerShape(16.dp)),
        content = content
    )
}

@Composable
fun Kicker(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    Text(text.uppercase(Locale.ROOT), modifier, color, style = type.labelSmall, letterSpacing = 1.1.sp)
}

fun Modifier.grain() = drawWithCache {
    val random = Random(130)
    val count = ((size.width * size.height) / 170).toInt().coerceIn(0, 10000)
    val specks = List(count) { Offset(random.nextFloat() * size.width, random.nextFloat() * size.height) }
    val highlights = specks.take(2300)
    onDrawWithContent {
        drawContent()
        drawPoints(specks, PointMode.Points, Ink.copy(alpha = 0.045f), 0.65.dp.toPx(), StrokeCap.Round)
        drawPoints(highlights, PointMode.Points, Frost.copy(alpha = .035f), .55.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
fun Paper(
    modifier: Modifier = Modifier, receipt: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val paper = MaterialTheme.colorScheme.surface
    val dark = MaterialTheme.colorScheme.background == Cover
    val ink = MaterialTheme.colorScheme.outlineVariant
    Column(modifier.padding(end = 3.dp, bottom = 4.dp).drawWithCache {
        val w = size.width
        val h = size.height
        val teeth = if (receipt) (w / 12.dp.toPx()).roundToInt().coerceAtLeast(1) else 1
        val edge = if (receipt) 4.dp.toPx() else 0f
        val shape = Path().apply {
            moveTo(0f, 0f)
            lineTo(w, 0f)
            lineTo(w, h - edge)
            for (i in teeth downTo 1) {
                lineTo(w * (i - .5f) / teeth, h)
                lineTo(w * (i - 1f) / teeth, h - edge)
            }
            close()
        }
        onDrawBehind {
            translate(2.5.dp.toPx(), 3.dp.toPx()) { drawPath(shape, if (dark) Color(0xFF020306) else Ink.copy(alpha = .1f)) }
            drawPath(shape, paper)
            drawPath(shape, ink, style = Stroke(1.dp.toPx()))
        }
    }.padding(bottom = if (receipt) 5.dp else 0.dp), content = content)
}

@Composable
fun Perforation(modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.outline
    androidx.compose.foundation.Canvas(modifier.fillMaxWidth().height(1.dp)) {
        drawLine(ink, Offset.Zero, Offset(size.width, 0f), .8.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
    }
}
