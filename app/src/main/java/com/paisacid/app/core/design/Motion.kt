package com.paisacid.app.core.design

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.paisacid.app.Feedback
import com.paisacid.app.core.model.Kind
import kotlinx.coroutines.delay
import kotlin.math.sin

@Composable
fun Splash(onDone: () -> Unit) {
    val motion = LocalMotion.current
    val progress = remember { Animatable(0f) }
    LaunchedEffect(motion) {
        if (motion) {
            progress.animateTo(1f, tween(1150, easing = LinearEasing))
            delay(150)
        }
        onDone()
    }
    Box(Modifier.fillMaxSize().clickable(onClickLabel = "Skip intro", onClick = onDone)) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Detective(Modifier.width(212.dp))
            Wordmark(Modifier.padding(10.dp).graphicsLayer { scaleX = 1.35f; scaleY = 1.35f })
            Text("Paisa gaya kahan? Hum pata lagayenge.", Modifier.padding(18.dp),
                fontStyle = FontStyle.Italic, textAlign = TextAlign.Center)
            val ink = MaterialTheme.colorScheme.onSurface
            Canvas(Modifier.size(112.dp, 90.dp)) {
                val t = progress.value
                val r = 18.dp.toPx()
                val focus = center + Offset((1 - t) * r * sin((t * 8 - 1).toDouble()).toFloat() * 1.8f,
                    (1 - t) * .6f * r)
                coin(center, r * (1 + .19f * t))
                drawLine(ink, focus + Offset(r, r), focus + Offset(2 * r, 2 * r), 9.dp.toPx(), StrokeCap.Round)
                drawCircle(Color.White.copy(.15f), r * 1.42f, focus)
                drawCircle(ink, r * 1.42f, focus, style = Stroke(4.dp.toPx()))
            }
        }
        TextButton(onClick = onDone, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)) { Text("Skip") }
    }
}

@Composable
fun Reaction(event: Feedback) {
    val motion = LocalMotion.current
    val progress = remember(event) { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(event) { if (motion) progress.animateTo(1f, tween(850, easing = LinearEasing)) }
    val celebrate = event == Feedback.Celebrate
    val expense = (event as? Feedback.Receipt)?.kind == Kind.EXPENSE
    val text = when {
        expense -> "EK AUR PAISE GYE 😭"
        celebrate -> "WITHIN BUDGET!"
        else -> "KHAZANA BADH GAYA!"
    }
    val stamp = if (expense) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxSize().background(Ink.copy(alpha = .35f))
        .semantics { liveRegion = LiveRegionMode.Polite }) {
        Paper(Modifier.align(Alignment.Center).padding(horizontal = 20.dp)
            .widthIn(max = 320.dp).fillMaxWidth()
            .graphicsLayer {
                val p = FastOutSlowInEasing.transform((progress.value / .33f).coerceIn(0f, 1f))
                translationY = (1f - p) * size.height
                rotationZ = -2f
                alpha = p
            }, receipt = true) {
            Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Kicker(if (celebrate) "Limit saved" else if (expense) "Expense filed" else "Income filed")
                Detective(Modifier.size(135.dp), if (expense) Mood.SAD else Mood.HAPPY)
                Perforation()
                Text(text, Modifier.padding(vertical = 12.dp).graphicsLayer {
                    val t = ((progress.value - .32f) / .28f).coerceIn(0f, 1f)
                    scaleX = 1f + (1f - t) * .6f - sin(t * Math.PI).toFloat() * .23f
                    scaleY = scaleX
                    rotationZ = -5f
                    alpha = (t * 4).coerceAtMost(1f)
                }.border(2.dp, stamp).padding(9.dp), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black, color = stamp, textAlign = TextAlign.Center)
            }
        }
        if (motion) Canvas(Modifier.fillMaxSize()) {
            val t = progress.value
            if (expense) {
                val pos = Offset(size.width * .76f, (t * t * 1.5f - .1f) * size.height)
                rotate(520f * t, pos) { coin(pos, 21.dp.toPx()) }
            } else {
                repeat(34) { i ->
                    val x = ((i * 53) % 101) / 101f
                    val y = t * t * 1.5f - (i % 5) * .115f
                    val pos = Offset((x + .05f * sin(12 * t + i)) * size.width, y * size.height)
                    rotate(i * 51f + t * 330f, pos) {
                        drawLine(listOf(Periwinkle, Coral, Frost, Mint)[i % 4], pos, pos + Offset(0f, 10.dp.toPx()), 5.dp.toPx())
                    }
                }
            }
        }
    }
}
