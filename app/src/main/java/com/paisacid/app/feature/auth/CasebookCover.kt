package com.paisacid.app.feature.auth

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import com.paisacid.app.core.design.*

/** A blue-hour waterfront sketched in layers from the moon to the near shoreline. */
@Composable
internal fun NightWatch(modifier: Modifier) {
    Box(modifier.clipToBounds(), contentAlignment = Alignment.BottomCenter) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val shore = .79f * h
            drawRect(Brush.verticalGradient(
                0f to Cover, .36f to Color(0xFF102249), .68f to Color(0xFF354FA3),
                .79f to Color(0xFF6687D8), .80f to Color(0xFF172A53), 1f to Cover
            ))
            repeat(37) { i ->
                val x = (i * 41 % 103) / 103f
                val y = (i * 47 % 73) / 73f
                drawCircle(Frost.copy(.3f + .1f * (i % 5)), (.4f + (i % 3) * .25f).dp.toPx(),
                    Offset(x * w, (.06f + y * .52f) * h))
            }
            val moon = Offset(w * .78f, h * .215f)
            val r = size.minDimension * .076f
            drawCircle(Color(0xFFD6E7FF), r, moon)
            drawCircle(Color(0xFFB8CFF0), r * .21f, moon + Offset(-.38f, -.27f) * r)
            drawCircle(Color(0xFFC0D7FF), r * .11f, moon + Offset(.16f, .48f) * r)
            drawCircle(Color(0xFFB8CFF0), r * .13f, moon + Offset(.47f, .28f) * r)

            buildings(27, shore, Color(0xFF2A407B), .13f, .24f)
            buildings(17, shore, Color(0xFF131E3D), .12f, .38f)
            val tower = w * .11f
            val road = h * .69f
            val top = h * .41f
            val steel = Color(0xFF0A132B)
            repeat(10) { i ->
                val anchor = Offset(tower, top + i * h * .009f)
                val span = w * (.23f - .021f * i)
                for (side in listOf(-1, 1)) {
                    drawLine(Steel, anchor, Offset(tower + span * side, road), .55.dp.toPx())
                }
            }
            drawLine(steel, Offset(tower, top - h * .015f), Offset(tower, shore), w * .018f)
            drawLine(steel, Offset(0f, road), Offset(w * .45f, road), h * .017f)
            repeat(7) { i ->
                val x = .058f * w * i
                drawLine(steel, Offset(x, road), Offset(x, shore), w * .009f)
            }
            repeat(56) { i ->
                val x = w * ((i * 29) % 91) / 91f
                val y = shore + h * (.015f + (i * 7 % 19) * .007f)
                drawLine(Periwinkle.copy(.1f + i % 4 * .055f),
                    Offset(x, y), Offset(x + w * (.015f + i % 5 * .012f), y), .7.dp.toPx())
            }
        }
        Detective(Modifier.fillMaxHeight(.74f))
    }
}

private fun DrawScope.buildings(count: Int, baseline: Float, color: Color, min: Float, spread: Float) {
    val step = size.width / count
    repeat(count) { i ->
        val tower = ((i * 31 + count) % 17) / 17f
        val height = size.height * (min + spread * tower)
        val left = step * i
        val top = baseline - height
        val width = step * .92f
        drawRect(color, Offset(left, top), Size(width, height))
        if (i % 3 == 0) {
            drawRect(color, Offset(left + width * .24f, top - 6.dp.toPx()), Size(width * .6f, 7.dp.toPx()))
            val tip = Offset(left + width * .43f, top - 14.dp.toPx())
            drawLine(color, tip, tip + Offset(0f, 12.dp.toPx()), 1.dp.toPx())
            drawCircle(Coral.copy(.74f), .85.dp.toPx(), tip)
        }
        repeat((height / 7.dp.toPx()).toInt()) { row ->
            repeat(3) { col ->
                if ((row * 7 + col * 11 + i * 3) % 13 < 4) {
                    drawRect(Periwinkle.copy(.32f + row % 4 * .08f),
                        Offset(left + (.14f + col * .27f) * width, top + (row * 7 + 3).dp.toPx()),
                        Size(width * .13f, 2.5.dp.toPx()))
                }
            }
        }
    }
}
