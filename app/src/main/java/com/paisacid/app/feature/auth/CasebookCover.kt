package com.paisacid.app.feature.auth

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.paisacid.app.core.design.*

private val leather = Color(0xFF132D26)
private val brass = Color(0xFFE1B85E)

@Composable
internal fun CasebookCover(busy: Boolean, onGuest: () -> Unit) {
    val type = MaterialTheme.typography
    BoxWithConstraints(
        Modifier.fillMaxSize().background(leather).crosshatch(),
        contentAlignment = Alignment.Center
    ) {
        val illustrationWidth = minOf(330.dp, maxWidth - 52.dp, maxHeight * .49f).coerceAtLeast(160.dp)
        Column(
            Modifier.widthIn(max = 510.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(12.dp).binding().padding(start = 31.dp, end = 23.dp, top = 26.dp, bottom = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                HorizontalDivider(Modifier.weight(1f), color = brass.copy(.65f))
                Kicker("Private ledger", Modifier.padding(horizontal = 12.dp), brass)
                HorizontalDivider(Modifier.weight(1f), color = brass.copy(.65f))
            }
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth().clearAndSetSemantics { heading(); contentDescription = "Paisa CID" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                BasicText("PAISA", Modifier.weight(1.77f, fill = false),
                    style = type.displayLarge.copy(
                        color = Gold, fontWeight = FontWeight.Black, letterSpacing = (-1.5).sp,
                        lineHeight = 64.sp, shadow = Shadow(Color.Black, Offset(4f, 7f), 1f)
                    ), maxLines = 1,
                    autoSize = TextAutoSize.StepBased(18.sp, 58.sp, 1.sp)
                )
                Spacer(Modifier.width(10.dp))
                BasicText("CID",
                    Modifier.weight(1f, fill = false).rotate(-7f).background(Wax)
                        .border(2.dp, Cream).padding(4.dp).border(1.dp, Cream)
                        .padding(horizontal = 5.dp),
                    style = type.displayMedium.copy(color = Cream, fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.Black, lineHeight = 45.sp, letterSpacing = 1.sp),
                    maxLines = 1, autoSize = TextAutoSize.StepBased(16.sp, 40.sp, 1.sp))
            }
            Box(Modifier.width(illustrationWidth).aspectRatio(1.16f), contentAlignment = Alignment.Center) {
                AgencySeal(Modifier.matchParentSize())
                Detective(Modifier.fillMaxHeight(.89f))
            }
            Text("Paisa gaya kahan?", color = Cream, style = type.headlineMedium, textAlign = TextAlign.Center)
            Text("Hum pata lagayenge.", color = Gold, style = type.headlineSmall,
                fontStyle = FontStyle.Italic, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            Button(onClick = onGuest, enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("auth_submit"),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                shape = RoundedCornerShape(4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)) {
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Ink)
                else Icon(Icons.Outlined.FolderOpen, null)
                Text("Open local casebook", Modifier.weight(1f).padding(horizontal = 6.dp),
                    style = type.titleMedium, textAlign = TextAlign.Center)
                Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(20.dp))
            }
            Spacer(Modifier.height(14.dp))
            Text("Offline only. Entries stay on this device and are deleted if you uninstall the app.",
                color = Cream.copy(.83f), style = type.bodySmall, textAlign = TextAlign.Center)
        }
    }
}

private fun Modifier.binding() = drawWithCache {
    val inset = 8.dp.toPx()
    val spine = inset * 1.2f
    val w = size.width
    val h = size.height
    val stroke = 1.dp.toPx()
    onDrawBehind {
        drawRect(Color.Black.copy(.23f), size = Size(spine, h))
        drawRect(brass.copy(.8f), Offset(spine, 0f), Size(w - spine, h), style = Stroke(stroke))
        drawRect(brass.copy(.48f), Offset(spine + inset * .55f, inset * .55f),
            Size(w - spine - inset * 1.1f, h - inset * 1.1f), style = Stroke(stroke * .5f))
        for (x in listOf(spine, w)) {
            for (y in listOf(0f, h)) {
                val dx = if (x == w) -inset else inset
                val dy = if (y == h) -inset else inset
                drawPath(Path().apply {
                    moveTo(x, y); lineTo(x + 3.5f * dx, y)
                    quadraticTo(x + .2f * dx, y + .2f * dy, x, y + 3.5f * dy)
                    close()
                }, brass)
                drawCircle(brass, stroke * 1.6f, Offset(x + dx * 1.2f, y + dy * 1.2f))
            }
        }
        for (y in listOf(.16f, .195f, .805f, .84f)) {
            val end = Offset(spine + inset * .88f, y * h)
            drawCircle(Ink, inset * .5f, end)
            drawCircle(brass, inset * .5f, end, style = Stroke(stroke))
            drawLine(brass, Offset(0f, y * h), end, stroke * 3f, StrokeCap.Round)
        }
    }
}

/** A watch dial above a hand-drawn skyline, with the investigator at its centre. */
@Composable
internal fun AgencySeal(modifier: Modifier) {
    Canvas(modifier) {
        val r = size.minDimension * .46f
        drawCircle(brass.copy(.08f), r)
        drawCircle(brass.copy(.68f), r, style = Stroke(.8.dp.toPx()))
        drawCircle(brass.copy(.6f), r * .87f, style = Stroke(.8.dp.toPx()))
        repeat(72) { mark ->
            rotate(mark * 5f) {
                val major = mark % 6 == 0
                drawLine(brass.copy(if (major) .8f else .35f), center - Offset(0f, r * .98f),
                    center - Offset(0f, r * if (major) .9f else .95f), if (major) 2.dp.toPx() else .7.dp.toPx())
            }
        }
        val step = size.width / 15
        val heights = listOf(2f, 4f, 3f, 5f, 2f, 3f, 2f, 1f, 2f, 3f, 2f, 4f, 5f, 2f, 3f)
        val baseline = size.height * .83f
        heights.forEachIndexed { i, floors ->
            val x = i * step
            val y = baseline - floors * .59f * step
            val roof = Color(0xFF345349)
            drawRect(roof, Offset(x, y), Size(step, baseline - y))
            if (i == 1 || i == 12) {
                drawCircle(roof, step * .46f, Offset(x + step / 2, y))
                drawLine(brass, Offset(x + step / 2, y), Offset(x + step / 2, y - step * .8f), 1.dp.toPx())
            }
            repeat(floors.toInt()) { floor ->
                repeat(2) { col ->
                    if ((i + floor + col) % 3 != 0) {
                        drawRect(brass.copy(.8f), Offset(x + step * (.19f + .38f * col),
                            y + step * (.12f + floor * .59f)), Size(step * .2f, step * .28f))
                    }
                }
            }
        }
        drawLine(brass, Offset(0f, baseline), Offset(size.width, baseline), .75.dp.toPx())
        listOf(Offset(.09f, .35f), Offset(.18f, .19f), Offset(.84f, .21f), Offset(.93f, .39f)).forEachIndexed { index, star ->
            val p = Offset(size.width * star.x, size.height * star.y)
            val len = r * if (index % 2 == 0) .054f else .087f
            drawPath(Path().apply {
                moveTo(p.x, p.y - len)
                lineTo(p.x + len * .2f, p.y - len * .2f); lineTo(p.x + len * .7f, p.y)
                lineTo(p.x + len * .2f, p.y + len * .2f); lineTo(p.x, p.y + len)
                lineTo(p.x - len * .2f, p.y + len * .2f); lineTo(p.x - len * .7f, p.y)
                lineTo(p.x - len * .2f, p.y - len * .2f); close()
            }, Gold)
        }
    }
}
