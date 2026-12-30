package com.paisacid.app.core.design

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.util.Locale

@Composable
fun FileStamp(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.secondary) {
    Text(text.uppercase(Locale.ROOT),
        modifier.border(1.5.dp, color).padding(3.dp)
            .border(.6.dp, color.copy(alpha = .65f)).padding(horizontal = 7.dp, vertical = 3.dp),
        style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.Black,
        letterSpacing = 1.sp)
}

fun Modifier.crosshatch() = drawWithCache {
    val lines = Path()
    var x = -size.height
    while (x < size.width) {
        lines.moveTo(x, size.height)
        lines.lineTo(x + size.height, 0f)
        x += 5.dp.toPx()
    }
    onDrawBehind {
        clipRect { drawPath(lines, Color.Black.copy(alpha = .12f), style = Stroke(.8.dp.toPx())) }
    }
}

/** A dark woven cover or faint quadrille paper under the loose leaves. */
fun Modifier.bookTexture(dark: Boolean) = drawWithCache {
    val grid = Path()
    val cell = 22.dp.toPx()
    var x = 0f
    while (x < size.width) {
        grid.moveTo(x, 0f)
        grid.lineTo(x, size.height)
        x += cell
    }
    var y = 0f
    while (y < size.height) {
        grid.moveTo(0f, y)
        grid.lineTo(size.width, y)
        y += cell
    }
    onDrawBehind {
        drawPath(grid, if (dark) Cream.copy(.033f) else Ink.copy(.04f), style = Stroke(.6.dp.toPx()))
    }
}

/** Two inset tooling lines with a pressed brass diamond in each corner. */
fun Modifier.tooling(color: Color = Brass) = drawWithCache {
    val inset = 5.dp.toPx()
    val corner = 12.dp.toPx()
    val diamond = Path().apply {
        moveTo(0f, -inset * .6f)
        lineTo(inset * .6f, 0f)
        lineTo(0f, inset * .6f)
        lineTo(-inset * .6f, 0f)
        close()
    }
    onDrawWithContent {
        drawContent()
        drawRect(color.copy(alpha = .65f), style = Stroke(1.4.dp.toPx()))
        drawRect(color.copy(alpha = .45f), Offset(inset, inset),
            Size((size.width - 2 * inset).coerceAtLeast(0f), (size.height - 2 * inset).coerceAtLeast(0f)),
            style = Stroke(.6.dp.toPx()))
        repeat(4) { i ->
            val left = if (i % 2 == 0) inset else size.width - inset
            val top = if (i < 2) inset else size.height - inset
            translate(left, top) {
                drawPath(diamond, color)
                drawLine(color, Offset.Zero, Offset(if (i % 2 == 0) corner else -corner, 0f), 1.4.dp.toPx())
                drawLine(color, Offset.Zero, Offset(0f, if (i < 2) corner else -corner), 1.4.dp.toPx())
            }
        }
    }
}

@Composable
fun CoinSeal(modifier: Modifier = Modifier) {
    Canvas(modifier.aspectRatio(1f)) {
        val r = size.minDimension * .46f
        drawCircle(Wax, r, center)
        drawCircle(Brass, r, center, style = Stroke(1.dp.toPx()))
        repeat(24) {
            rotate(it * 15f) {
                drawLine(Cream, center + Offset(0f, r * .84f), center + Offset(0f, r * .95f), .7.dp.toPx())
            }
        }
        coin(center, r * .77f)
    }
}
