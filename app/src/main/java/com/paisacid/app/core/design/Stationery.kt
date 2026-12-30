package com.paisacid.app.core.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.paisacid.app.domain.money
import java.math.BigDecimal
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

fun YearMonth.caption() = format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))

@Composable
fun Wordmark(modifier: Modifier = Modifier) {
    val type = MaterialTheme.typography
    val dark = MaterialTheme.colorScheme.background == Cover
    val stamp = if (dark) Gold else Wax
    Row(modifier.clearAndSetSemantics { contentDescription = "Paisa CID" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("PAISA", style = type.headlineMedium, fontWeight = FontWeight.Black, letterSpacing = (-1).sp)
        Text("CID", Modifier.rotate(-7f).border(1.dp, stamp).padding(2.dp)
            .background(stamp).padding(horizontal = 5.dp),
            color = if (dark) Ink else Cream, style = type.titleLarge, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
    }
}

@Composable
fun MoneyLine(
    paise: Long, modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleLarge,
    color: Color = LocalContentColor.current, count: Boolean = false
) {
    val motion = LocalMotion.current && count
    val progress = remember { Animatable(if (motion) 0f else 1f) }
    var start by remember { mutableLongStateOf(if (motion) 0 else paise) }
    LaunchedEffect(paise, motion) {
        if (motion) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(480))
        }
        start = paise
    }
    val amount = if (!motion || progress.value >= 1f) paise else {
        // Animate a dimensionless fraction. Never send scaled amounts back to the ledger.
        (BigDecimal.valueOf(paise) - BigDecimal.valueOf(start))
            .multiply(BigDecimal.valueOf(progress.value.toDouble())).toLong() + start
    }
    BasicText(
        money(amount), modifier.clearAndSetSemantics { contentDescription = money(paise) },
        style = style.copy(color = color, fontFeatureSettings = "tnum"),
        autoSize = TextAutoSize.StepBased(12.sp, style.fontSize, 1.sp), maxLines = 1
    )
}

@Composable
fun Meter(spent: Long, limit: Long, modifier: Modifier = Modifier) {
    val progress = (spent.toDouble() / limit).coerceIn(0.0, 1.0).toFloat()
    val colors = MaterialTheme.colorScheme
    val color = when {
        spent >= limit -> colors.secondary
        spent >= limit - limit / 5 -> if (colors.background == Cover) Gold else Color(0xFF96620F)
        else -> colors.primary
    }
    Box(modifier.fillMaxWidth().height(12.dp).semantics {
        progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
        contentDescription = "${money(spent)} spent of ${money(limit)}"
    }.background(colors.surfaceVariant).border(1.dp, colors.outline)) {
        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(color).crosshatch())
        Box(Modifier.fillMaxWidth(.8f).fillMaxHeight()) {
            Box(Modifier.align(Alignment.CenterEnd).width(2.dp).fillMaxHeight().background(colors.onSurface))
        }
    }
}

@Composable
fun CaseTitle(section: String, title: String) {
    Column {
        Kicker(section, color = MaterialTheme.colorScheme.secondary)
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
    }
}
