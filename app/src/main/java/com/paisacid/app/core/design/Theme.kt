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

val Ink = Color(0xFF24231D)
val Cream = Color(0xFFFFF7E3)
val Gold = Color(0xFFF7C35A)
val Olive = Color(0xFF354A32)
val Wax = Color(0xFF8F2934)
val Cover = Color(0xFF101E1B)
val Brass = Color(0xFFDBB371)

private val day = lightColorScheme(
    primary = Olive, onPrimary = Cream, primaryContainer = Color(0xFFDEE3C9), onPrimaryContainer = Olive,
    secondary = Wax, onSecondary = Cream, secondaryContainer = Color(0xFFFADDD0), onSecondaryContainer = Wax,
    tertiary = Gold, onTertiary = Ink, background = Color(0xFFF4EBD7), onBackground = Ink,
    surface = Color(0xFFFFFAEF), onSurface = Ink,
    surfaceVariant = Color(0xFFEDE1CA), onSurfaceVariant = Color(0xFF595449),
    outline = Color(0xFF7C7362), outlineVariant = Color(0xFFC9BFA9),
    surfaceContainer = Color(0xFFF3EBD8), surfaceContainerLow = Cream,
    surfaceContainerHigh = Color(0xFFF9F1DF), surfaceContainerHighest = Color(0xFFEDE3CF),
    inverseSurface = Ink, inverseOnSurface = Cream, inversePrimary = Gold
)
private val night = darkColorScheme(
    primary = Color(0xFFC0DCA6), onPrimary = Ink, primaryContainer = Color(0xFF354E3C), onPrimaryContainer = Cream,
    secondary = Color(0xFFFF9F8B), onSecondary = Ink,
    secondaryContainer = Color(0xFF5E2C2B), onSecondaryContainer = Cream,
    tertiary = Gold, onTertiary = Ink, background = Cover, onBackground = Cream,
    surface = Color(0xFF1E332D), onSurface = Cream,
    surfaceVariant = Color(0xFF314841), onSurfaceVariant = Color(0xFFD2D7C4),
    outline = Color(0xFFA1AC98), outlineVariant = Color(0xFF516658),
    surfaceContainer = Color(0xFF20362F), surfaceContainerLow = Color(0xFF172A26),
    surfaceContainerHigh = Color(0xFF263E37), surfaceContainerHighest = Color(0xFF34493F),
    inverseSurface = Cream, inverseOnSurface = Ink, inversePrimary = Wax
)

private fun style(size: Int, line: Int, family: FontFamily, weight: FontWeight = FontWeight.Bold) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontFamily = family, fontWeight = weight)
private val type = Typography(
    displayLarge = style(50, 56, FontFamily.Serif),
    displayMedium = style(42, 49, FontFamily.Serif),
    displaySmall = style(35, 42, FontFamily.Serif),
    headlineLarge = style(30, 37, FontFamily.Serif),
    headlineMedium = style(26, 32, FontFamily.Serif),
    headlineSmall = style(22, 28, FontFamily.Serif),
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
    Text(text.uppercase(Locale.ROOT), modifier, color, style = type.labelSmall, letterSpacing = 1.sp)
}

fun Modifier.grain() = drawWithCache {
    val random = Random(130)
    val count = ((size.width * size.height) / 170).toInt().coerceIn(0, 10000)
    val specks = List(count) { Offset(random.nextFloat() * size.width, random.nextFloat() * size.height) }
    val highlights = specks.take(2300)
    onDrawWithContent {
        drawContent()
        drawPoints(specks, PointMode.Points, Ink.copy(alpha = 0.075f), 0.65.dp.toPx(), StrokeCap.Round)
        drawPoints(highlights, PointMode.Points, Cream.copy(alpha = .07f), .55.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
fun Paper(
    modifier: Modifier = Modifier, receipt: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val paper = MaterialTheme.colorScheme.surface
    val dark = MaterialTheme.colorScheme.background == Cover
    val ink = if (dark) Brass.copy(alpha = .58f) else Ink.copy(alpha = .84f)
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
            translate(2.5.dp.toPx(), 3.dp.toPx()) { drawPath(shape, if (dark) Color(0xFF060F0C) else Ink.copy(alpha = .84f)) }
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
