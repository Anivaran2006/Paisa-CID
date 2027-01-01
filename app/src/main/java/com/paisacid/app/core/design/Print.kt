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

/** A subtle drafting grid under the screen content. */
fun Modifier.bookTexture(dark: Boolean) = drawWithCache {
    val grid = Path()
    val cell = 28.dp.toPx()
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
        drawPath(grid, if (dark) Frost.copy(.018f) else Ink.copy(.025f), style = Stroke(.6.dp.toPx()))
    }
}
